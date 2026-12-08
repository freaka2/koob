package com.koob.domaine.modele.decision;

/** Instance de l'entreprise où une décision est prise, et ce que koob y apporte. */
public enum ProcessusDecisionnel {
    /** Mensuelle : liste priorisée des paramètres MRP à changer, export vers l'ERP. */
    REVUE_PARAMETRAGE("Revue du paramétrage MRP"),
    /** Mensuelle : trajectoire de stock cible par famille et par site pour le PIC. */
    SOP("S&OP / PIC"),
    /** Annuelle : objectif de BFR, arbitrage taux de service ↔ valeur de stock. */
    BUDGET_BFR("Budget / BFR"),
    /** Trimestrielle ou à la clôture : stock dormant, dépréciation, écoulement. */
    OBSOLESCENCE("Revue d'obsolescence"),
    /** Négociation fournisseur : délais, minimums de commande. */
    ACHATS("Achats"),
    /** Schéma directeur logistique et industriel. */
    SDLI("Schéma directeur (SDLI)"),
    AUTRE("Autre");

    private final String libelle;

    ProcessusDecisionnel(String libelle) {
        this.libelle = libelle;
    }

    public String libelle() {
        return libelle;
    }
}
