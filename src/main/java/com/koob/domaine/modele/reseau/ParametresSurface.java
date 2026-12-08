package com.koob.domaine.modele.reseau;

/**
 * Hypothèses de conversion du stock en emplacements et en surface au sol.
 *
 * @param base                   stock maximal (emplacements dédiés, à chaque référence sa place) ou stock moyen
 *                               (emplacements banalisés, partagés entre références)
 * @param volumePaletteLitres    volume d'une palette chargée, pour les articles connus par leur seul volume
 * @param tauxRemplissage        part utile de ce volume (calage, vides)
 * @param surfaceParPositionSol  m² au sol par position palette, allées comprises
 * @param niveauxMagasin         niveaux de rack en magasin : positions par position au sol
 * @param niveauxBordDeLigne     niveaux en bord de ligne (étagères dynamiques, racks bas)
 * @param coutM2An               coût annuel d'un m² (loyer ou amortissement, énergie, entretien)
 */
public record ParametresSurface(BaseDimensionnement base, double volumePaletteLitres, double tauxRemplissage,
                                double surfaceParPositionSol, int niveauxMagasin, int niveauxBordDeLigne,
                                double coutM2An) {

    public enum BaseDimensionnement {
        STOCK_MAX,
        STOCK_MOYEN
    }

    public ParametresSurface {
        base = base == null ? BaseDimensionnement.STOCK_MAX : base;
        if (volumePaletteLitres <= 0 || tauxRemplissage <= 0 || tauxRemplissage > 1 || surfaceParPositionSol <= 0) {
            throw new IllegalArgumentException("Volume de palette, taux de remplissage (0 à 100 %) et surface par position doivent être positifs");
        }
        if (niveauxMagasin < 1 || niveauxBordDeLigne < 1) {
            throw new IllegalArgumentException("Il faut au moins un niveau de stockage");
        }
        if (coutM2An < 0) {
            throw new IllegalArgumentException("Le coût du m² ne peut pas être négatif");
        }
    }

    /** Palette 1 000 l remplie à 80 %, 2,5 m² au sol par position allées comprises, 4 niveaux en magasin, 60 €/m²/an. */
    public static ParametresSurface parDefaut() {
        return new ParametresSurface(BaseDimensionnement.STOCK_MAX, 1000, 0.8, 2.5, 4, 1, 60);
    }
}
