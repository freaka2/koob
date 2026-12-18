package com.koob.domaine.modele.suivi;

import java.time.LocalDate;
import java.util.List;

/** Compte rendu saisi à l'écran, pour un mois donné dans l'adresse. */
public record SaisieCompteRendu(String faits, String commentaire, List<String> recommandations,
                                LocalDate prochaineRevue) {
}
