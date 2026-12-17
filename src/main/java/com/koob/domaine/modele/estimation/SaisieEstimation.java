package com.koob.domaine.modele.estimation;

/**
 * Les quelques chiffres qu'un dirigeant connaît de tête, sans extraction de son ERP.
 *
 * @param chiffreAffaires      chiffre d'affaires annuel, en euros
 * @param valeurStock          valeur du stock au bilan, en euros
 * @param nbReferences         nombre de références en stock
 * @param tauxServiceRessenti  part des commandes clients servies complètes et à l'heure, telle qu'il la ressent
 *                             (0 à 1) ; nulle si inconnue
 * @param delaiFournisseurJours délai moyen d'approvisionnement, en jours calendaires
 * @param partAchats           achats consommés rapportés au chiffre d'affaires (0,05 à 0,95) ;
 *                             {@link #PART_ACHATS_DEFAUT} si nulle
 * @param tauxPossession       coût annuel de possession du stock, en fraction de sa valeur (0 à 1) ;
 *                             {@link #TAUX_POSSESSION_DEFAUT} si nul
 */
public record SaisieEstimation(double chiffreAffaires, double valeurStock, int nbReferences,
                               Double tauxServiceRessenti, int delaiFournisseurJours, Double partAchats,
                               Double tauxPossession) {

    /** Industrie manufacturière : un peu plus de la moitié du chiffre d'affaires part en achats consommés. */
    public static final double PART_ACHATS_DEFAUT = 0.55;
    /** Comme les réglages par défaut de l'analyse. */
    public static final double TAUX_POSSESSION_DEFAUT = 0.20;
    static final double MONTANT_MAX = 1e11;
    static final int NB_REFERENCES_MAX = 10_000_000;
    static final int DELAI_MAX = 365;

    public SaisieEstimation {
        positif(chiffreAffaires, "Chiffre d'affaires");
        positif(valeurStock, "Valeur du stock");
        if (nbReferences < 1 || nbReferences > NB_REFERENCES_MAX) {
            throw new IllegalArgumentException("Nombre de références hors bornes : " + nbReferences
                    + " (1 à " + NB_REFERENCES_MAX + ")");
        }
        if (delaiFournisseurJours < 1 || delaiFournisseurJours > DELAI_MAX) {
            throw new IllegalArgumentException("Délai fournisseur hors bornes : " + delaiFournisseurJours
                    + " jours (1 à " + DELAI_MAX + ")");
        }
        if (tauxServiceRessenti != null) {
            borne(tauxServiceRessenti, 0, 1, "Taux de service");
        }
        partAchats = partAchats == null ? PART_ACHATS_DEFAUT : borne(partAchats, 0.05, 0.95, "Part des achats");
        tauxPossession = tauxPossession == null ? TAUX_POSSESSION_DEFAUT
                : borne(tauxPossession, 0, 1, "Taux de possession");
    }

    private static void positif(double v, String nom) {
        if (!(v > 0 && v <= MONTANT_MAX)) {
            throw new IllegalArgumentException(nom + " hors bornes : " + v + " (plus de 0, au plus 100 milliards)");
        }
    }

    private static double borne(double v, double min, double max, String nom) {
        if (!(v >= min && v <= max)) {
            throw new IllegalArgumentException(nom + " hors bornes : " + v + " (" + min + " à " + max + ")");
        }
        return v;
    }
}
