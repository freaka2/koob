package com.koob.domaine.modele.maturite;

import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ce que le répondant saisit : pour qui, par qui, quand, et la note donnée à chaque affirmation.
 *
 * @param date     jour de l'évaluation ; aujourd'hui si nul
 * @param reponses code de l'affirmation → note de 0 à {@value ReferentielMaturite#NOTE_MAX} ; une affirmation sans
 *                 réponse est laissée de côté
 */
public record SaisieEvaluation(String entreprise, String repondant, LocalDate date, Map<String, Integer> reponses,
                               String commentaire) {

    /** Copie des réponses (une note nulle y reste permise), que l'appelant ne peut plus modifier. */
    public SaisieEvaluation {
        reponses = reponses == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(reponses));
    }
}
