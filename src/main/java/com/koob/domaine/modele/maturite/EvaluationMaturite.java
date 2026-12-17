package com.koob.domaine.modele.maturite;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;

/**
 * Une auto-évaluation remplie, telle qu'elle est conservée.
 *
 * @param entreprise entreprise ou site évalué ; deux évaluations du même nom se comparent
 * @param reponses   code de l'affirmation → note de 0 à {@value ReferentielMaturite#NOTE_MAX}
 */
public record EvaluationMaturite(String id, String entreprise, String repondant, LocalDate date,
                                 Map<String, Integer> reponses, String commentaire, Instant creeLe,
                                 Instant modifieLe) {

    public static final int LONGUEUR_NOM_MAX = 120;
    public static final int LONGUEUR_COMMENTAIRE_MAX = 2000;

    public EvaluationMaturite {
        entreprise = nettoyer(entreprise);
        repondant = nettoyer(repondant);
        commentaire = nettoyer(commentaire);
        if (entreprise.length() > LONGUEUR_NOM_MAX || repondant.length() > LONGUEUR_NOM_MAX) {
            throw new IllegalArgumentException("Nom trop long (" + LONGUEUR_NOM_MAX + " caractères au plus)");
        }
        if (commentaire.length() > LONGUEUR_COMMENTAIRE_MAX) {
            throw new IllegalArgumentException("Commentaire trop long (" + LONGUEUR_COMMENTAIRE_MAX
                    + " caractères au plus)");
        }
        if (date == null) {
            throw new IllegalArgumentException("Date d'évaluation obligatoire");
        }
        reponses = Map.copyOf(new TreeMap<>(reponses == null ? Map.of() : reponses));
    }

    private static String nettoyer(String texte) {
        return texte == null ? "" : texte.strip();
    }

    /** Nom de l'entreprise ramené à une forme comparable : casse et espaces ignorés. */
    public String cleEntreprise() {
        return entreprise.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ");
    }
}
