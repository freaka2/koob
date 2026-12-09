package com.koob.domaine.modele.echelonnement;

/** Ce que l'assistant propose pour une échéance de commande ouverte, de la plus neutre à la plus forte. */
public enum ActionEcheance {
    /** Trop proche (ou en retard) pour être renégociée : elle arrivera comme prévu. */
    FIGEE,
    /** Bien placée : rien à changer. */
    GARDER,
    /** Arrive trop tard : le stock passerait sous la sécurité avant. */
    AVANCER,
    /** Arrive trop tôt : le stock est encore au-dessus du besoin. */
    DECALER,
    /** Quantité au-delà de ce que le stock maximum cible peut absorber à son arrivée. */
    REDUIRE,
    /** Aucun besoin sur l'horizon : la commande ne fait que gonfler le stock. */
    ANNULER
}
