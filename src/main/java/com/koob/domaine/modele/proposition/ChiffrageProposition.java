package com.koob.domaine.modele.proposition;

import java.util.List;

/**
 * Coût de l'accompagnement proposé face aux gains que koob chiffre sur les données du client.
 *
 * @param gainAnnuelPotentiel   gain annuel de l'analyse (coûts de possession et de passation évités)
 * @param tresoreriePotentielle trésorerie libérée de l'analyse : baisse du stock moyen, une fois
 * @param gainAnnuelRetenu      gain annuel potentiel × taux de réalisation
 * @param tresorerieRetenue     trésorerie potentielle × taux de réalisation
 * @param moisRetour            premier mois où les gains cumulés couvrent les coûts cumulés ; nul s'ils ne les
 *                              couvrent pas en {@value com.koob.domaine.modele.proposition.ChiffrageProposition#MOIS_RECHERCHE_MAX} mois
 * @param multipleHorizon       gains cumulés / coûts cumulés à l'horizon ; nul sans coût
 * @param couvertureTresorerie  trésorerie retenue / coût total ; nul sans coût
 * @param cumul                 gains et coûts cumulés, mois par mois, de 0 à l'horizon
 */
public record ChiffrageProposition(List<LigneChiffree> lignes, double coutTotal, double gainAnnuelPotentiel,
                                   double tresoreriePotentielle, HypothesesRetour hypotheses, double gainAnnuelRetenu,
                                   double tresorerieRetenue, Integer moisRetour, double gainsHorizon,
                                   double coutsHorizon, double gainNetHorizon, Double multipleHorizon,
                                   Double couvertureTresorerie, List<PointCumul> cumul) {

    public static final int MOIS_RECHERCHE_MAX = 120;

    public ChiffrageProposition {
        lignes = List.copyOf(lignes);
        cumul = List.copyOf(cumul);
    }

    public record LigneChiffree(String libelle, double jours, double tarifJour, double forfaitMensuel, int mois,
                                double cout) {
    }

    public record PointCumul(int mois, double gains, double couts) {
    }
}
