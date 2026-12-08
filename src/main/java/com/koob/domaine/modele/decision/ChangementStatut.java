package com.koob.domaine.modele.decision;

import java.time.LocalDate;

/** @param dateApplication date de chargement dans l'ERP ; aujourd'hui si absente lors du passage à « appliquée » */
public record ChangementStatut(StatutDecision statut, String auteur, String commentaire, LocalDate dateApplication) {
}
