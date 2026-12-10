package com.koob.domaine.modele.commande;

/**
 * Quantité choisie par l'approvisionneur pour une ligne, à la place de la proposition ; 0 retire la ligne.
 */
public record AjustementProposition(String code, String site, double quantite) {
}
