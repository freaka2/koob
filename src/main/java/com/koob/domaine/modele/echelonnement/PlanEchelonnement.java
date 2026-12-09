package com.koob.domaine.modele.echelonnement;

import java.time.LocalDate;
import java.util.List;

/**
 * Les articles qui ont des commandes ouvertes, du rééchelonnement le plus payant au moins payant.
 *
 * @param commandesChargees faux tant qu'aucun fichier de commandes ouvertes n'a été importé
 */
public record PlanEchelonnement(LocalDate au, boolean commandesChargees, OptionsEchelonnement options,
                                List<Synthese> articles, int nbEcheances, int nbModifiees, double valeurOuverte,
                                double valeurAnnulee, double valeurReduite, double tresorerieLiberee) {

    public PlanEchelonnement {
        articles = List.copyOf(articles);
    }

    /** {@code nbDecalees} et {@code nbAvancees} comptent tout changement de date, même sur une échéance réduite. */
    public record Synthese(String code, String site, String designation, String famille, String segment,
                           String fournisseur, int nbEcheances, int nbModifiees, int nbAnnulees, int nbDecalees,
                           int nbAvancees, int nbReduites, double valeurOuverte, double valeurAnnulee,
                           double valeurReduite, double tresorerieLiberee, int joursSousSecuriteAvant,
                           int joursSousSecuriteApres, double surstockValeur, String conseil,
                           List<LigneEchelonnement> lignes) {

        public Synthese {
            lignes = List.copyOf(lignes);
        }
    }
}
