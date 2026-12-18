package com.koob.domaine.modele.probleme;

/**
 * Où en est la résolution d'un problème dans la roue de Deming : préparer (Plan), faire (Do), vérifier (Check),
 * généraliser (Act), puis close.
 */
public enum PhasePdca {
    /** Comprendre le problème et choisir les contre-mesures : aucune contre-mesure n'est encore engagée. */
    PLAN,
    /** Des contre-mesures sont en cours dans le plan d'actions. */
    DO,
    /** Les contre-mesures sont closes : reste à mesurer si le problème a disparu. */
    CHECK,
    /** Le problème a disparu : reste à généraliser la solution (standard, autres sites, autres articles). */
    ACT,
    /** Solution vérifiée et généralisée. */
    CLOS
}
