package com.koob.domaine.modele.suivi;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;

/**
 * Compte rendu d'une revue mensuelle menée par le consultant : ce qui s'est passé, ce qu'il en pense, ce qu'il
 * recommande pour le mois suivant, et la date de la prochaine revue.
 *
 * @param mois            mois revu, « aaaa-mm »
 * @param faits           faits marquants du mois
 * @param commentaire     lecture du consultant
 * @param recommandations priorités du mois suivant, dans l'ordre
 * @param prochaineRevue  date de la prochaine revue ; nulle si elle n'est pas fixée
 */
public record CompteRendu(String mois, String faits, String commentaire, List<String> recommandations,
                          LocalDate prochaineRevue, Instant creeLe, Instant modifieLe) {

    public static final int LONGUEUR_TEXTE_MAX = 3000;
    public static final int LONGUEUR_RECOMMANDATION_MAX = 300;
    /** Au-delà de cinq priorités, il n'y en a plus. */
    public static final int NB_RECOMMANDATIONS_MAX = 5;
    private static final DateTimeFormatter MOIS = DateTimeFormatter.ofPattern("uuuu-MM").withResolverStyle(ResolverStyle.STRICT);

    public CompteRendu {
        mois = mois(mois).toString();
        faits = Textes.borne(faits, LONGUEUR_TEXTE_MAX, "Faits marquants");
        commentaire = Textes.borne(commentaire, LONGUEUR_TEXTE_MAX, "Commentaire");
        List<String> r = new ArrayList<>();
        if (recommandations != null) {
            for (String texte : recommandations) {
                String t = Textes.borne(texte, LONGUEUR_RECOMMANDATION_MAX, "Recommandation");
                if (!t.isEmpty()) {
                    r.add(t);
                }
            }
        }
        if (r.size() > NB_RECOMMANDATIONS_MAX) {
            throw new IllegalArgumentException("Cinq recommandations au plus");
        }
        recommandations = List.copyOf(r);
    }

    /**
     * Mois lu au format « aaaa-mm », entre 2000 et 2100.
     *
     * @throws IllegalArgumentException pour tout autre texte
     */
    public static YearMonth mois(String texte) {
        if (texte == null || texte.length() != 7) {
            throw new IllegalArgumentException("Mois attendu au format aaaa-mm");
        }
        try {
            YearMonth m = YearMonth.parse(texte, MOIS);
            if (m.getYear() < 2000 || m.getYear() > 2100) {
                throw new IllegalArgumentException("Mois hors des années 2000 à 2100");
            }
            return m;
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Mois attendu au format aaaa-mm", e);
        }
    }
}
