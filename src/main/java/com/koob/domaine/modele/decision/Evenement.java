package com.koob.domaine.modele.decision;

import java.time.Instant;

/** Trace d'un changement de statut : qui, quand, pourquoi. */
public record Evenement(Instant date, StatutDecision statut, String auteur, String commentaire) {
}
