package com.koob.domaine.modele.cube;

/** Axes d'analyse du cube des mouvements. */
public enum Dimension {
    ARTICLE,
    FAMILLE,
    SITE,
    MAGASIN,
    TYPE_MOUVEMENT,
    ANNEE,
    /** Mois au format AAAA-MM. */
    MOIS,
    /** Classe ABC de l'article, selon l'analyse et ses paramètres. */
    CLASSE_ABC,
    /** Classe XYZ de l'article, selon l'analyse et ses paramètres. */
    CLASSE_XYZ,
    /** Segment de la matrice (classe ABC suivie de la classe XYZ). */
    SEGMENT,
    /** Situation du stock en fin de période : RUPTURE, SURSTOCK ou NORMAL. */
    ETAT_STOCK;

    /** Vrai pour les axes calculés par l'analyse, absents des données importées. */
    public boolean issueDeLAnalyse() {
        return this == CLASSE_ABC || this == CLASSE_XYZ || this == SEGMENT || this == ETAT_STOCK;
    }
}
