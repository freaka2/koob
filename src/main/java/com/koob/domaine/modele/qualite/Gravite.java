package com.koob.domaine.modele.qualite;

/** Gravité d'une anomalie de données, de la plus à la moins grave. */
public enum Gravite {
    /** Fausse les chiffres de l'analyse : à corriger avant de les présenter. */
    CRITIQUE,
    /** koob contourne le manque par une hypothèse : les chiffres sont approximatifs. */
    IMPORTANTE,
    /** N'empêche pas l'analyse, mais en limite la portée. */
    INFORMATION
}
