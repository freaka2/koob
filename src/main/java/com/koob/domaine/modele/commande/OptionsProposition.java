package com.koob.domaine.modele.commande;

/**
 * Réglages de la proposition de commandes.
 *
 * @param horizonJours      jours ouvrés regardés devant : un article qui atteindra son point de commande dans
 *                          l'horizon est proposé aussi, pour grouper les envois par fournisseur ; 0 = seulement ceux
 *                          qui l'ont déjà atteint
 * @param arrondirPalette   arrondit à la palette complète supérieure quand l'écart est faible
 * @param tolerancePalette  ajout toléré pour compléter la palette, en part de la quantité (0,10 = 10 %)
 * @param commandesOuvertes compte les commandes d'achat ouvertes chargées dans la position de stock
 */
public record OptionsProposition(int horizonJours, boolean arrondirPalette, double tolerancePalette,
                                 boolean commandesOuvertes) {

    public static final double TOLERANCE_PALETTE_DEFAUT = 0.10;
    public static final int HORIZON_MAX = 60;

    public OptionsProposition {
        horizonJours = Math.clamp(horizonJours, 0, HORIZON_MAX);
        if (Double.isNaN(tolerancePalette) || tolerancePalette < 0) {
            tolerancePalette = 0;
        }
        tolerancePalette = Math.min(tolerancePalette, 1);
    }

    public static OptionsProposition parDefaut() {
        return new OptionsProposition(0, true, TOLERANCE_PALETTE_DEFAUT, true);
    }
}
