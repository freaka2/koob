package com.koob.domaine.modele.echelonnement;

import java.time.LocalDate;
import java.util.List;

/**
 * Proposition de nouvel échelonnement des commandes ouvertes d'un article, avec le stock projeté avant et après.
 *
 * @param au                 date de départ de la projection (fin de la période analysée)
 * @param consommationJour   consommation moyenne par jour ouvré, celle de l'analyse
 * @param valeurAnnulee      valeur des échéances annulées
 * @param valeurReduite      valeur retirée des échéances réduites
 * @param avant              stock projeté avec l'échelonnement actuel, sur la période que le proposé couvre
 *                           (jusqu'à {@code besoinNonCouvert}, à défaut toute la courbe)
 * @param tresorerieLiberee  baisse de la valeur du stock moyen sur cette même période
 * @param besoinNonCouvert   jour où le stock repasse sous la sécurité une fois toutes les échéances livrées :
 *                           une nouvelle commande devra être arrivée ; nul au-delà de l'horizon
 * @param conseil            lecture en une phrase
 */
public record Echelonnement(String code, String site, String designation, String unite, String fournisseur,
                            double prix, LocalDate au, double stockActuel, double consommationJour,
                            double stockSecurite, double stockMax, Double tailleLot, OptionsEchelonnement options,
                            List<LigneEchelonnement> lignes, List<Point> courbe, IndicateursProjection avant,
                            IndicateursProjection apres, double valeurAnnulee, double valeurReduite,
                            double tresorerieLiberee, int nbModifiees, LocalDate besoinNonCouvert, String conseil) {

    public Echelonnement {
        lignes = List.copyOf(lignes);
        courbe = List.copyOf(courbe);
    }

    /** Stock en fin de jour ouvré, avec l'échelonnement actuel et avec le proposé. */
    public record Point(LocalDate date, double avant, double apres) {
    }
}
