package com.koob.domaine.modele.acces;

/** Ce que la page d'accueil doit savoir avant toute authentification. */
public record EtatHebergement(boolean actif, boolean demoLibre, boolean adminActif) {
}
