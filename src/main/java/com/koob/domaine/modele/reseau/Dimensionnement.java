package com.koob.domaine.modele.reseau;

import java.util.List;

/**
 * Emplacements et surfaces nécessaires, aujourd'hui et avec les paramètres cibles.
 * L'existant est compté en magasin : l'extraction ne dit pas quels magasins sont des bords de ligne.
 *
 * @param gainSurfaceAn économie annuelle sur la surface libérée (négative si la cible demande plus de place)
 */
public record Dimensionnement(ParametresSurface parametres, List<SurfaceSite> sites, SurfaceSite total,
                              double gainSurfaceAn) {

    public Dimensionnement {
        sites = List.copyOf(sites);
    }

    /**
     * @param nbNonDimensionnes       références sans quantité par palette ni volume : à compléter dans l'ERP
     * @param valeurNonDimensionnee   leur stock à date, en euros, pour juger de l'importance du trou
     */
    public record SurfaceSite(String site, int nbArticles, double positionsActuelles, double surfaceActuelle,
                              double positionsMagasinCible, double surfaceMagasinCible,
                              double positionsBordDeLigneCible, double surfaceBordDeLigneCible,
                              int nbNonDimensionnes, double valeurNonDimensionnee) {

        public double surfaceCible() {
            return surfaceMagasinCible + surfaceBordDeLigneCible;
        }
    }
}
