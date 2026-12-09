package com.koob.domaine.modele.qualite;

/**
 * Article touché par une anomalie.
 *
 * @param detail      la valeur en cause, en clair (ex. « délai de 540 j »)
 * @param valeurStock valeur du stock final de l'article (0 s'il est inconnu ou négatif)
 */
public record ArticleConcerne(String code, String site, String designation, String detail, double valeurStock) {
}
