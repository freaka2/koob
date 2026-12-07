package com.koob.domaine.modele;

final class Validations {

    private Validations() {
    }

    static void exigerTexte(String valeur, String libelle) {
        if (valeur == null || valeur.isBlank()) {
            throw new IllegalArgumentException("Le champ « " + libelle + " » est obligatoire");
        }
    }
}
