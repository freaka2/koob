package com.koob.domaine.modele;

/**
 * Texte écrit dans un fichier CSV destiné à Excel. Une cellule qui commence par =, +, -, @ (ou une tabulation)
 * serait exécutée comme une formule à l'ouverture : un libellé piégé dans une extraction pourrait ainsi lancer une
 * commande sur le poste de celui qui ouvre l'export (injection de formule CSV). On la préfixe d'une apostrophe,
 * sauf s'il s'agit d'un nombre négatif.
 */
public final class CelluleCsv {

    private CelluleCsv() {
    }

    public static String neutraliser(String texte) {
        if (texte == null || texte.isEmpty()) {
            return texte;
        }
        char c = texte.charAt(0);
        boolean nombreNegatif = c == '-' && texte.matches("-\\d[\\d\\s.,]*");
        if ((c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r') && !nombreNegatif) {
            return "'" + texte;
        }
        return texte;
    }
}
