package com.koob.domaine.modele.decision;

import java.util.Set;

/** Cycle de vie d'une décision : proposée, validée en instance, appliquée dans l'ERP, ou abandonnée. */
public enum StatutDecision {
    PROPOSEE,
    VALIDEE,
    APPLIQUEE,
    ABANDONNEE;

    /** Statuts atteignables depuis celui-ci. Une décision appliquée est close : on en propose une nouvelle. */
    public Set<StatutDecision> suivants() {
        return switch (this) {
            case PROPOSEE -> Set.of(VALIDEE, ABANDONNEE);
            case VALIDEE -> Set.of(APPLIQUEE, PROPOSEE, ABANDONNEE);
            case APPLIQUEE -> Set.of();
            case ABANDONNEE -> Set.of(PROPOSEE);
        };
    }
}
