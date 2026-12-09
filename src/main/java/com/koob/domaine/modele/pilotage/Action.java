package com.koob.domaine.modele.pilotage;

/** Ce que koob suggère à l'approvisionneur pour un article, du plus urgent au plus tranquille. */
public enum Action {
    /** Stock sous le stock de sécurité : commander et relancer, la rupture est proche. */
    URGENT("Commander et relancer"),
    /** Stock sous la sécurité mais assez déjà en commande : faire avancer la livraison, ne pas recommander. */
    RELANCER("Faire avancer la livraison"),
    /** Point de commande atteint : commander maintenant. */
    COMMANDER("Commander"),
    /** Point de commande atteint dans l'horizon : à grouper avec les autres commandes du fournisseur. */
    PLANIFIER("Planifier"),
    /** Stock au-delà du maximum : décaler ou annuler les commandes en cours. */
    REPORTER("Reporter / annuler"),
    /** Plus aucune consommation : ne plus commander, écouler ou déprécier. */
    DORMANT("Ne plus commander"),
    /** Rien à faire avant l'horizon. */
    RAS("Rien à faire");

    private final String libelle;

    Action(String libelle) {
        this.libelle = libelle;
    }

    public String libelle() {
        return libelle;
    }
}
