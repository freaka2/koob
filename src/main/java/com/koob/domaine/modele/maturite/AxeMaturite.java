package com.koob.domaine.modele.maturite;

import java.util.List;

/**
 * Un axe de l'auto-évaluation : quelques affirmations, et le levier à actionner quand l'axe est faible.
 *
 * @param levier ce qu'il faut mettre en place pour progresser sur l'axe
 */
public record AxeMaturite(String code, String libelle, String description, String levier,
                          List<QuestionMaturite> questions) {

    public AxeMaturite {
        questions = List.copyOf(questions);
    }
}
