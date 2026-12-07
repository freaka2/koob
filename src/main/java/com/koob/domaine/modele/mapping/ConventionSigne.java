package com.koob.domaine.modele.mapping;

/** Comment déterminer le signe des quantités (positif = entrée en stock, négatif = sortie). */
public enum ConventionSigne {
    /** La quantité porte déjà son signe (ex. liste SAP MB51). */
    SIGNEE,
    /** Quantité en valeur absolue ; réception = entrée, consommation et vente = sortie, autres types inchangés. */
    SELON_TYPE,
    /** Quantité en valeur absolue ; une colonne « sens » indique l'entrée (ex. SAP SHKZG : S = entrée, H = sortie). */
    SELON_SENS
}
