package com.koob.domaine.modele;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Fichier source lu en lignes et colonnes, avant tout mapping. */
public record Tableau(String nom, List<String> entetes, List<Ligne> lignes) {

    public Tableau {
        entetes = entetes.stream().map(String::strip).toList();
        lignes = List.copyOf(lignes);
    }

    /** Ligne de données, avec son numéro dans le fichier d'origine (1 = première ligne). */
    public record Ligne(long numero, List<String> champs) {

        public Ligne {
            champs = List.copyOf(champs);
        }

        public String valeur(int colonne) {
            if (colonne < 0 || colonne >= champs.size()) {
                return "";
            }
            return champs.get(colonne).strip();
        }
    }

    /** Index de la colonne portant ce nom (casse, accents et ponctuation ignorés), ou -1. */
    public int colonne(String nom) {
        String cherche = normaliser(nom);
        for (int i = 0; i < entetes.size(); i++) {
            if (normaliser(entetes.get(i)).equals(cherche)) {
                return i;
            }
        }
        return -1;
    }

    /** « Qté en unité de base » → « qteenunitedebase ». */
    public static String normaliser(String texte) {
        String sansAccents = Normalizer.normalize(texte, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sansAccents.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
