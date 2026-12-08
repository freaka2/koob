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
import tools.jackson.core.type.TypeReference;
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
import java.util.List;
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
                Instantane i = lire(cube, new TypeReference<Instantane>() { });
                memoire.remplacer(i.articles(), i.mouvements());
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
