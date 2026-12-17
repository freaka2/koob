package com.koob.domaine.modele.plan;

/** Avancement d'une action du plan. */
public enum StatutAction {
    A_FAIRE,
    EN_COURS,
    FAITE,
    ABANDONNEE;

    /** Vrai tant que l'action reste à mener : elle compte dans les actions ouvertes et peut être en retard. */
    public boolean ouverte() {
        return this == A_FAIRE || this == EN_COURS;
    }
}
