package com.koob.domaine.modele.proposition;

/**
 * Prudence du calcul de retour sur investissement.
 *
 * @param tauxRealisation    part du gain chiffré par koob que l'on s'engage à obtenir (0 à 1)
 * @param delaiDemarrageMois mois sans gain, le temps de mettre en place
 * @param horizonMois        durée sur laquelle on compare gains et coûts cumulés
 */
public record HypothesesRetour(double tauxRealisation, int delaiDemarrageMois, int horizonMois) {

    /** La moitié du gain, après trois mois, comparée sur trois ans. */
    public static final HypothesesRetour PAR_DEFAUT = new HypothesesRetour(0.5, 3, 36);
    static final int DELAI_MAX = 24;
    static final int HORIZON_MAX = 60;

    public HypothesesRetour {
        if (!(tauxRealisation >= 0 && tauxRealisation <= 1)) {
            throw new IllegalArgumentException("Taux de réalisation hors bornes : " + tauxRealisation + " (0 à 1)");
        }
        if (delaiDemarrageMois < 0 || delaiDemarrageMois > DELAI_MAX) {
            throw new IllegalArgumentException("Délai de démarrage hors bornes : " + delaiDemarrageMois
                    + " mois (0 à " + DELAI_MAX + ")");
        }
        if (horizonMois < 1 || horizonMois > HORIZON_MAX) {
            throw new IllegalArgumentException("Horizon hors bornes : " + horizonMois + " mois (1 à " + HORIZON_MAX + ")");
        }
    }
}
