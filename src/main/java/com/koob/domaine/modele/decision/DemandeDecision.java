package com.koob.domaine.modele.decision;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.ParametresAnalyse;

import java.util.List;

/**
 * Proposition d'une décision à partir d'une analyse.
 *
 * @param scenarioId  scénario dont on reprend les réglages ; à défaut, {@code parametres}, ou les réglages par défaut
 * @param perimetre   articles retenus ; vide = toutes les références à modifier
 */
public record DemandeDecision(String titre, ProcessusDecisionnel processus, String auteur, String hypotheses,
                              String scenarioId, ParametresAnalyse parametres, Perimetre perimetre) {

    /**
     * @param articles         liste explicite ; si elle est renseignée, les autres filtres sont ignorés
     * @param dormantsSeulement uniquement les articles sans consommation qui ont du stock (revue d'obsolescence)
     * @param limite           nombre maximal de références, les plus rentables d'abord
     */
    public record Perimetre(List<CleArticle> articles, String segment, String famille, String site,
                            boolean dormantsSeulement, Integer limite) {

        public Perimetre {
            articles = articles == null ? List.of() : List.copyOf(articles);
            segment = vide(segment);
            famille = vide(famille);
            site = vide(site);
            if (limite != null && limite <= 0) {
                throw new IllegalArgumentException("La limite doit être positive");
            }
        }

        public static Perimetre tout() {
            return new Perimetre(List.of(), null, null, null, false, null);
        }

        private static String vide(String s) {
            return s == null || s.isBlank() ? null : s.strip();
        }
    }
}
