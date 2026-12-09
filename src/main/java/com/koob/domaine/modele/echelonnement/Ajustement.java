package com.koob.domaine.modele.echelonnement;

import java.time.LocalDate;

/** Correction d'une proposition par l'utilisateur : nouvelle date et quantité de l'échéance {@code id}. */
public record Ajustement(int id, LocalDate date, double quantite) {
}
