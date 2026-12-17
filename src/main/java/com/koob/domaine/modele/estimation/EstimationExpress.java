package com.koob.domaine.modele.estimation;

import java.util.List;

/**
 * Ordre de grandeur du potentiel, à partir de ratios prudents affichés comme tels : une accroche, pas un diagnostic.
 *
 * @param saisie                 chiffres saisis, valeurs par défaut comprises
 * @param consommationAnnuelle   chiffre d'affaires × part des achats, en euros
 * @param couvertureJours        valeur du stock / consommation journalière
 * @param couvertureReference    couverture jugée suffisante : délai × facteur + marge
 * @param rotation               consommation annuelle / valeur du stock
 * @param excedent               stock au-delà de la couverture de référence, en euros
 * @param tresorerieBasse        bas de la fourchette de trésorerie récupérable
 * @param tresorerieHaute        haut de la fourchette
 * @param gainAnnuelBas          trésorerie basse × taux de possession
 * @param gainAnnuelHaut         trésorerie haute × taux de possession
 * @param referencesEnjeu        nombre de références qui portent en général l'essentiel de la valeur (20 %)
 * @param constats               ce que disent les chiffres, dans l'ordre où les présenter
 * @param ratios                 les ratios utilisés, pour les afficher
 */
public record EstimationExpress(SaisieEstimation saisie, double consommationAnnuelle, double couvertureJours,
                                double couvertureReference, double rotation, double excedent,
                                double tresorerieBasse, double tresorerieHaute, double gainAnnuelBas,
                                double gainAnnuelHaut, int referencesEnjeu, List<Constat> constats, Ratios ratios) {

    public EstimationExpress {
        constats = List.copyOf(constats);
    }

    public enum Constat {
        /** La couverture dépasse la référence : il y a du stock à récupérer. */
        COUVERTURE_ELEVEE,
        /** La couverture est déjà proche de la référence : le levier est plutôt le service. */
        COUVERTURE_SERREE,
        /** Beaucoup de stock et pourtant des ruptures : le stock n'est pas sur les bonnes références. */
        STOCK_MAL_REPARTI,
        /** Peu de stock et des ruptures : il manque des paramètres de réapprovisionnement. */
        SERVICE_A_SECURISER,
        /** Plus d'un mois de délai fournisseur : le délai pèse sur le stock de sécurité. */
        DELAI_LONG
    }

    /**
     * @param facteurDelai     la couverture de référence vaut ce nombre de délais fournisseur…
     * @param margeJours       … plus cette marge
     * @param partBasse        part de l'excédent retenue en bas de fourchette
     * @param partHaute        part de l'excédent retenue en haut de fourchette
     * @param plafondStock     la fourchette ne dépasse jamais cette part du stock
     * @param partReferences   part des références qui portent l'essentiel de la valeur (Pareto)
     * @param seuilService     taux de service sous lequel on parle de ruptures
     */
    public record Ratios(double facteurDelai, int margeJours, double partBasse, double partHaute, double plafondStock,
                         double partReferences, double seuilService) {
    }
}
