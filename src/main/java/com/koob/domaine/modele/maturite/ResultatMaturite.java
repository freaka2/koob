package com.koob.domaine.modele.maturite;

import java.time.LocalDate;
import java.util.List;

/**
 * Lecture d'une auto-évaluation : score par axe et global, niveau, priorités, et l'évolution depuis l'évaluation
 * précédente de la même entreprise.
 *
 * @param scoreGlobal moyenne des scores des axes renseignés (0 à 100) ; nul sans aucune réponse
 * @param niveau      niveau atteint par le score global ; nul sans aucune réponse
 * @param priorites   codes des axes sous {@value ReferentielMaturite#SEUIL_PRIORITE}, du plus faible au moins
 *                    faible, {@value ReferentielMaturite#NB_PRIORITES_MAX} au plus
 * @param precedente  évaluation précédente de la même entreprise ; nulle s'il n'y en a pas
 */
public record ResultatMaturite(EvaluationMaturite evaluation, int nbReponses, int nbQuestions, Double scoreGlobal,
                               NiveauMaturite niveau, List<ScoreAxe> axes, List<String> priorites,
                               Precedente precedente) {

    public ResultatMaturite {
        axes = List.copyOf(axes);
        priorites = List.copyOf(priorites);
    }

    /**
     * @param score          moyenne des notes de l'axe ramenée sur 100 ; nul si aucune affirmation n'a de réponse
     * @param scorePrecedent score de l'axe à l'évaluation précédente ; nul s'il n'y en a pas
     */
    public record ScoreAxe(String code, String libelle, Double score, int nbReponses, Double scorePrecedent) {
    }

    public record Precedente(String id, LocalDate date, Double scoreGlobal) {
    }
}
