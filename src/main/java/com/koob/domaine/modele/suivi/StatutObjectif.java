package com.koob.domaine.modele.suivi;

/** Où en est un objectif par rapport à la trajectoire prévue. */
public enum StatutObjectif {
    /** La cible est atteinte ou dépassée. */
    ATTEINT,
    /** L'avancement suit, à dix points près, ce que la durée écoulée laisse attendre. */
    DANS_LA_TRAJECTOIRE,
    /** L'avancement a plus de dix points de retard sur la trajectoire. */
    EN_RETARD,
    /** Référence, valeur actuelle ou cible inconnue, ou cible qui n'améliore pas la référence. */
    NON_MESURABLE
}
