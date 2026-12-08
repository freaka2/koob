package com.koob.infra.hebergement;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.appro.ReceptionAchat;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.infra.duckdb.EntrepotCubeDuckDb;
import com.koob.infra.duckdb.StockageCube;
import com.koob.infra.json.Chiffrement;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Cube d'un espace hébergé : interrogé dans une base DuckDB en mémoire, conservé sur disque uniquement chiffré
 * (JSON compressé puis AES-256-GCM). Chaque remplacement réécrit l'instantané chiffré ; à l'ouverture, il est
 * déchiffré et rechargé en mémoire.
 */
final class EntrepotChiffre implements StockageCube {

    static final String FICHIER_CUBE = "cube.bin";
    static final String FICHIER_RECEPTIONS = "receptions.bin";

    record Instantane(List<Article> articles, List<MouvementStock> mouvements) {
    }

    private final EntrepotCubeDuckDb memoire;
    private final Path repertoire;
    private final Chiffrement chiffrement;
    private final JsonMapper json;

    EntrepotChiffre(Path repertoire, Chiffrement chiffrement, JsonMapper json, int memoireMaxMo) {
        this.repertoire = repertoire;
        this.chiffrement = chiffrement;
        this.json = json;
        this.memoire = EntrepotCubeDuckDb.enMemoire(memoireMaxMo);
        try {
            Path cube = repertoire.resolve(FICHIER_CUBE);
            if (Files.exists(cube)) {
                recharger(cube);
            }
            Path receptions = repertoire.resolve(FICHIER_RECEPTIONS);
            if (Files.exists(receptions)) {
                memoire.remplacer(lire(receptions, new TypeReference<List<ReceptionAchat>>() { }));
            }
        } catch (RuntimeException e) {
            memoire.close();
            throw e;
        }
    }

    @Override
    public synchronized void remplacer(List<Article> articles, List<MouvementStock> mouvements) {
        memoire.remplacer(articles, mouvements);
        ecrire(repertoire.resolve(FICHIER_CUBE), new Instantane(articles, mouvements));
    }

    @Override
    public synchronized void remplacer(List<ReceptionAchat> receptions) {
        memoire.remplacer(receptions);
        ecrire(repertoire.resolve(FICHIER_RECEPTIONS), receptions);
    }

    @Override
    public ResultatCube interroger(RequeteCube requete) {
        return memoire.interroger(requete);
    }

    @Override
    public EtatEntrepot etat() {
        return memoire.etat();
    }

    @Override
    public List<Article> articles() {
        return memoire.articles();
    }

    @Override
    public void parcourirFluxJournaliers(Consumer<FluxJournalier> consommateur) {
        memoire.parcourirFluxJournaliers(consommateur);
    }

    @Override
    public Map<CleArticle, String> magasinsDeConsommation() {
        return memoire.magasinsDeConsommation();
    }

    @Override
    public List<ReceptionAchat> toutes() {
        return memoire.toutes();
    }

    @Override
    public void close() {
        memoire.close();
    }

    private <T> T lire(Path fichier, TypeReference<T> type) {
        try (InputStream flux = new GZIPInputStream(new ByteArrayInputStream(
                chiffrement.dechiffrer(Files.readAllBytes(fichier))))) {
            return json.readValue(flux, type);
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture des données de l'espace impossible", e);
        }
    }

    /**
     * Recharge l'instantané du cube sans le matérialiser : les articles d'abord (peu nombreux), puis les mouvements
     * un par un, écrits directement dans la base en mémoire. Des millions de mouvements tiennent ainsi dans un tas
     * Java modeste.
     */
    private void recharger(Path cube) {
        try (InputStream flux = new GZIPInputStream(new ByteArrayInputStream(
                chiffrement.dechiffrer(Files.readAllBytes(cube))), 64 * 1024);
             JsonParser analyseur = json.createParser(flux)) {
            attendre(analyseur.nextToken(), JsonToken.START_OBJECT);
            List<Article> articles = null;
            ObjectReader lecteurMouvement = json.readerFor(MouvementStock.class)
                    .without(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
            while (analyseur.nextToken() == JsonToken.PROPERTY_NAME) {
                String nom = analyseur.currentName();
                analyseur.nextToken();
                if ("articles".equals(nom)) {
                    articles = json.readerFor(new TypeReference<List<Article>>() { })
                            .without(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(analyseur);
                } else if ("mouvements".equals(nom) && articles != null) {
                    attendre(analyseur.currentToken(), JsonToken.START_ARRAY);
                    memoire.charger(articles, () -> new Iterator<>() {
                        private JsonToken jeton = analyseur.nextToken();

                        @Override
                        public boolean hasNext() {
                            return jeton == JsonToken.START_OBJECT;
                        }

                        @Override
                        public MouvementStock next() {
                            if (!hasNext()) {
                                throw new NoSuchElementException();
                            }
                            MouvementStock m = lecteurMouvement.readValue(analyseur);
                            jeton = analyseur.nextToken();
                            return m;
                        }
                    });
                    return;
                } else {
                    analyseur.skipChildren();
                }
            }
            throw new IllegalStateException("Instantané du cube incomplet");
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture des données de l'espace impossible", e);
        }
    }

    private static void attendre(JsonToken lu, JsonToken attendu) {
        if (lu != attendu) {
            throw new IllegalStateException("Instantané du cube illisible : " + attendu + " attendu, " + lu + " lu");
        }
    }

    private void ecrire(Path fichier, Object contenu) {
        try {
            ByteArrayOutputStream tampon = new ByteArrayOutputStream();
            try (OutputStream gzip = new GZIPOutputStream(tampon)) {
                json.writeValue(gzip, contenu);
            }
            Path temporaire = fichier.resolveSibling(fichier.getFileName() + ".tmp");
            Files.write(temporaire, chiffrement.chiffrer(tampon.toByteArray()));
            Files.move(temporaire, fichier, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Enregistrement des données de l'espace impossible", e);
        }
    }
}
