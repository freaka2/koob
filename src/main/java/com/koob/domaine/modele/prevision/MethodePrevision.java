package com.koob.domaine.modele.prevision;

/** Méthodes de prévision de la consommation mensuelle, de la plus simple à la plus riche. */
public enum MethodePrevision {
    /** Moyenne de tout l'historique disponible : la référence à battre. */
    MOYENNE,
    /** Moyenne des trois derniers mois. */
    MOYENNE_MOBILE,
    /** Lissage exponentiel simple : les mois récents pèsent plus, sans oublier les anciens. */
    LISSAGE,
    /** Lissage exponentiel de la série désaisonnalisée, puis saisonnalité remise ; deux ans d'historique au moins. */
    LISSAGE_SAISONNIER
}
