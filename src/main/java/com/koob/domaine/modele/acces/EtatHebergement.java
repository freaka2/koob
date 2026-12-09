package com.koob.domaine.modele.acces;

/**
 * Ce que la page d'accueil doit savoir avant toute authentification.
 *
 * @param contact où demander un code d'essai (adresse e-mail ou adresse https) ; nul s'il n'est pas configuré
 */
public record EtatHebergement(boolean actif, boolean demoLibre, boolean adminActif, String contact) {
}
