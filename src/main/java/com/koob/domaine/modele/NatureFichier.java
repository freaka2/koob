package com.koob.domaine.modele;

/** Rôle d'un fichier dans une extraction. */
public enum NatureFichier {
    /** Données articles : désignation, unité, famille, prix (SAP : MARA / MARC / MBEW). */
    ARTICLES,
    /** Mouvements de stock (SAP : MB51 / MSEG). */
    MOUVEMENTS,
    /** Réceptions de commandes d'achat, facultatives (SAP : EKKO / EKPO / EKET / EKBE). */
    RECEPTIONS,
    /** Commandes d'achat ouvertes, facultatives (SAP : ME2M / EKPO / EKET). */
    COMMANDES_OUVERTES,
    /** Référentiel de l'organisation : affectations des articles, postes de travail. */
    ORGANISATION
}
