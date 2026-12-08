package com.koob.domaine.modele;

import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

/** Identifiants techniques lisibles, sûrs comme noms de fichier : minuscules, chiffres et tirets. */
public final class Identifiants {

    private static final Pattern VALIDE = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");
    private static final int LONGUEUR_LIBELLE = 40;

    private Identifiants() {
    }

    public static boolean valide(String id) {
        return id != null && VALIDE.matcher(id).matches();
    }

    public static String exiger(String id, String nature) {
        if (!valide(id)) {
            throw new IllegalArgumentException("Identifiant de " + nature + " invalide : « " + id
                    + " » (minuscules, chiffres et tirets, 64 caractères au plus)");
        }
        return id;
    }

    /** « Revue MRP — janvier » créé à l'instant t → « revue-mrp-janvier-lq3x9k2a ». */
    public static String nouveau(String libelle, Instant instant) {
        String base = Normalizer.normalize(libelle == null ? "" : libelle, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (base.length() > LONGUEUR_LIBELLE) {
            base = base.substring(0, LONGUEUR_LIBELLE).replaceAll("-+$", "");
        }
        String suffixe = Long.toString(instant.toEpochMilli(), 36);
        return base.isEmpty() ? suffixe : base + "-" + suffixe;
    }
}
