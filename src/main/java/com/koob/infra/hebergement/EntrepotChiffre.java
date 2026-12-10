package com.koob.infra.hebergement;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.appro.ReceptionAchat;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.PageMouvements;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.domaine.modele.cube.ResultatRequete;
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
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/**
 * Cube d'un espace hébergé : une base DuckDB sur disque, chiffrée par DuckDB lui-même (AES-256-GCM, avec une clé
 * dérivée de celle de l'espace) ; seul un cache plafonné est gardé en mémoire, si bien que le volume de données
 * n'est plus limité par elle. Les espaces créés avant ce format conservaient un instantané JSON chiffré : il est
 * versé dans la base à la première ouverture, puis supprimé.
 */
final class EntrepotChiffre implements StockageCube {

    static final String FICHIER_BASE = "cube.duckdb";
    static final String REPERTOIRE_TEMPORAIRE = "tmp";
    /** Anciens instantanés (JSON compressé puis chiffré), relus une dernière fois pour migration. */
    static final String ANCIEN_CUBE = "cube.bin";
    static final String ANCIENNES_RECEPTIONS = "receptions.bin";

    private final EntrepotCubeDuckDb base;
    private final Chiffrement chiffrement;
    private final JsonMapper json;

    EntrepotChiffre(Path repertoire, byte[] cleBase, Chiffrement chiffrement, JsonMapper json, int memoireMaxMo) {
        this.chiffrement = chiffrement;
        this.json = json;
        Path temporaires = repertoire.resolve(REPERTOIRE_TEMPORAIRE);
        supprimer(temporaires);
        this.base = EntrepotCubeDuckDb.chiffre(repertoire.resolve(FICHIER_BASE), cleBase, temporaires, memoireMaxMo);
        try {
            migrer(repertoire);
        } catch (RuntimeException e) {
            base.close();
            throw e;
        }
    }

    private void migrer(Path repertoire) {
        Path cube = repertoire.resolve(ANCIEN_CUBE);
        Path receptions = repertoire.resolve(ANCIENNES_RECEPTIONS);
        if (Files.exists(cube)) {
            recharger(cube);
        }
        if (Files.exists(receptions)) {
            base.remplacer(lire(receptions, new TypeReference<List<ReceptionAchat>>() { }));
        }
        try {
            Files.deleteIfExists(cube);
            Files.deleteIfExists(receptions);
        } catch (IOException e) {
            throw new UncheckedIOException("Migration des données de l'espace impossible", e);
        }
    }

    @Override
    public void remplacer(List<Article> articles, Iterable<MouvementStock> mouvements) {
        base.remplacer(articles, mouvements);
    }

    @Override
    public void remplacer(List<ReceptionAchat> receptions) {
        base.remplacer(receptions);
    }

    @Override
    public ResultatCube interroger(RequeteCube requete) {
        return base.interroger(requete);
    }

    @Override
    public PageMouvements mouvements(RequeteCube requete, int debut, int limite) {
        return base.mouvements(requete, debut, limite);
    }

    @Override
    public ResultatRequete requeteLibre(String sql, int limite) {
        return base.requeteLibre(sql, limite);
    }

    @Override
    public EtatEntrepot etat() {
        return base.etat();
    }

    @Override
    public String version() {
        return base.version();
    }

    @Override
    public List<Article> articles() {
        return base.articles();
    }

    @Override
    public void parcourirFluxJournaliers(Consumer<FluxJournalier> consommateur) {
        base.parcourirFluxJournaliers(consommateur);
    }

    @Override
    public Map<CleArticle, String> magasinsDeConsommation() {
        return base.magasinsDeConsommation();
    }

    @Override
    public List<ReceptionAchat> toutes() {
        return base.toutes();
    }

    @Override
    public void remplacerCommandesOuvertes(List<CommandeOuverte> commandes) {
        base.remplacerCommandesOuvertes(commandes);
    }

    @Override
    public List<CommandeOuverte> commandesOuvertes() {
        return base.commandesOuvertes();
    }

    @Override
    public void close() {
        base.close();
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
     * Verse un ancien instantané dans la base sans le matérialiser : les articles d'abord (peu nombreux), puis les
     * mouvements un par un.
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
                    base.remplacer(articles, () -> new Iterator<>() {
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

    private static void supprimer(Path dossier) {
        if (!Files.exists(dossier)) {
            return;
        }
        try (Stream<Path> chemins = Files.walk(dossier)) {
            for (Path p : chemins.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Nettoyage des fichiers temporaires de l'espace impossible", e);
        }
    }
}
