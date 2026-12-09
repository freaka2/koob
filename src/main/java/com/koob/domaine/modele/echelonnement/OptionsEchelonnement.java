package com.koob.domaine.modele.echelonnement;

/**
 * Règles du rééchelonnement.
 *
 * @param joursFiges    jours ouvrés après la date d'analyse pendant lesquels une livraison ne se renégocie plus
 * @param toleranceJours écart de date (jours ouvrés) en deçà duquel on ne dérange pas le fournisseur
 * @param reduire       autoriser la réduction des quantités
 * @param annuler       autoriser l'annulation des échéances sans besoin sur l'horizon (sinon : report en fin d'horizon)
 * @param horizonJours  jours ouvrés projetés
 */
public record OptionsEchelonnement(int joursFiges, int toleranceJours, boolean reduire, boolean annuler,
                                   int horizonJours) {

    public static final OptionsEchelonnement DEFAUT = new OptionsEchelonnement(5, 2, true, true, 260);

    public OptionsEchelonnement {
        joursFiges = Math.clamp(joursFiges, 0, 120);
        toleranceJours = Math.clamp(toleranceJours, 0, 40);
        horizonJours = Math.clamp(horizonJours, 20, 520);
    }
}
