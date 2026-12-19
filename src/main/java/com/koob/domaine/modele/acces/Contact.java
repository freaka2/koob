package com.koob.domaine.modele.acces;

import java.util.regex.Pattern;

/** Adresse où joindre l'éditeur d'une version hébergée : e-mail ou page https. Validée en liste blanche. */
public final class Contact {

    private static final Pattern EMAIL = Pattern.compile("[^\\s@<>\"'?&#/]+@[^\\s@<>\"'?&#/]+\\.[^\\s@<>\"'?&#/.]+");
    private static final Pattern URL = Pattern.compile("https://[^\\s<>\"'`]+");

    private Contact() {
    }

    public static boolean email(String valeur) {
        return valeur != null && EMAIL.matcher(valeur).matches();
    }

    public static boolean url(String valeur) {
        return valeur != null && URL.matcher(valeur).matches();
    }

    public static boolean valide(String valeur) {
        return email(valeur) || url(valeur);
    }
}
