package com.koob.domaine.modele.mapping;

/**
 * D'où vient la valeur d'un champ interne : une colonne du fichier source, ou une valeur fixe
 * (ex. un site unique quand l'extraction n'a pas de colonne site).
 */
public record SourceChamp(String colonne, String valeurFixe) {

    public SourceChamp {
        colonne = vide(colonne) ? null : colonne.strip();
        valeurFixe = vide(valeurFixe) ? null : valeurFixe.strip();
        if ((colonne == null) == (valeurFixe == null)) {
            throw new IllegalArgumentException("Un champ se mappe soit sur une colonne, soit sur une valeur fixe");
        }
    }

    public static SourceChamp colonne(String nom) {
        return new SourceChamp(nom, null);
    }

    public static SourceChamp fixe(String valeur) {
        return new SourceChamp(null, valeur);
    }

    public boolean estFixe() {
        return valeurFixe != null;
    }

    private static boolean vide(String texte) {
        return texte == null || texte.isBlank();
    }
}
