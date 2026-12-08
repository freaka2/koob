package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.FluxJournalier;

import java.util.List;
import java.util.Map;

/**
 * Transformation des données chargées avant l'analyse : c'est ainsi qu'un scénario de schéma directeur
 * analyse un réseau qui n'existe pas encore (volumes projetés, sites regroupés) avec les mêmes calculs.
 */
interface VueDonnees {

    VueDonnees IDENTITE = Donnees::new;

    Donnees appliquer(List<Article> articles, Map<CleArticle, List<FluxJournalier>> flux);

    /** Magasin principal de consommation de chaque article, une fois la transformation faite. */
    default Map<CleArticle, String> magasins(Map<CleArticle, String> magasins) {
        return magasins;
    }

    /** @param flux flux journaliers de chaque article, triés par date */
    record Donnees(List<Article> articles, Map<CleArticle, List<FluxJournalier>> flux) {
    }
}
