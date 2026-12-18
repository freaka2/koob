package com.koob.domaine.modele.suivi;

import java.time.LocalDate;
import java.util.Map;

/** Engagement saisi à l'écran ; la durée vaut six mois si elle n'est pas donnée. */
public record SaisieEngagement(String client, String consultant, LocalDate debut, Integer dureeMois, Releve reference,
                               Map<IndicateurSuivi, Double> cibles) {
}
