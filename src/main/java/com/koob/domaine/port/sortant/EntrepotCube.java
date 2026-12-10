package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.PageMouvements;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatRequete;
import com.koob.domaine.modele.cube.ResultatCube;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Stockage analytique des articles et mouvements, interrogeable comme un cube. */
public interface EntrepotCube {

    /**
     * Remplace tout le contenu, de façon atomique. Les mouvements sont parcourus une seule fois, pendant l'appel :
     * ils peuvent être lus au fil d'un fichier, sans être tous gardés en mémoire. Si leur parcours échoue, le contenu
     * précédent reste en place.
     */
    void remplacer(List<Article> articles, Iterable<MouvementStock> mouvements);

    ResultatCube interroger(RequeteCube requete);

    /**
     * Mouvements qui satisfont les types, dates, filtres et exclusions de la requête (ses axes sont ignorés),
     * du plus récent au plus ancien.
     */
    PageMouvements mouvements(RequeteCube requete, int debut, int limite);

    /**
     * Requête SQL libre, en lecture seule, sur les tables publiées (articles, mouvements, réceptions, commandes
     * ouvertes) : une seule instruction SELECT, sans accès aux fichiers ni aux réglages. Refusée par
     * {@link IllegalArgumentException} sinon.
     */
    default ResultatRequete requeteLibre(String sql, int limite) {
        throw new UnsupportedOperationException("Requêtes SQL indisponibles sur cet entrepôt");
    }

    EtatEntrepot etat();

    List<Article> articles();

    /** Flux journaliers de tous les articles, triés par article (code, site) puis par date. */
    void parcourirFluxJournaliers(Consumer<FluxJournalier> consommateur);

    /** Magasin d'où sort l'essentiel de la consommation de chaque article. */
    Map<CleArticle, String> magasinsDeConsommation();
}
