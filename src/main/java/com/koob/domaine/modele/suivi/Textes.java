package com.koob.domaine.modele.suivi;

/** Textes saisis : espaces de tête et de fin retirés, nul devient vide, longueur bornée. */
final class Textes {

    private Textes() {
    }

    static String borne(String valeur, int longueurMax, String nom) {
        String t = valeur == null ? "" : valeur.strip();
        if (t.length() > longueurMax) {
            throw new IllegalArgumentException(nom + " trop long (" + longueurMax + " caractères au plus)");
        }
        return t;
    }
}
