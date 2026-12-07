package com.koob.domaine.modele;

import java.util.List;

/**
 * Bilan d'un import.
 *
 * @param rejets échantillon des lignes rejetées (au plus {@link #MAX_REJETS_DETAILLES}) ; le total est {@code nbRejets}
 */
public record ResumeImport(int nbArticles, int nbMouvements, int nbRejets, List<Rejet> rejets) {

    public static final int MAX_REJETS_DETAILLES = 100;

    public ResumeImport {
        rejets = List.copyOf(rejets);
    }

    public static ResumeImport de(int nbArticles, int nbMouvements, List<Rejet> tousLesRejets) {
        var echantillon = tousLesRejets.subList(0, Math.min(MAX_REJETS_DETAILLES, tousLesRejets.size()));
        return new ResumeImport(nbArticles, nbMouvements, tousLesRejets.size(), echantillon);
    }
}
