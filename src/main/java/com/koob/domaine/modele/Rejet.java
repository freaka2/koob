package com.koob.domaine.modele;

/** Ligne d'extraction écartée à l'import, avec la raison. */
public record Rejet(String fichier, long ligne, String motif) {
}
