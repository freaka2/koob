package com.koob.domaine.modele.commande;

import java.time.LocalDate;
import java.util.List;

/**
 * Commandes à passer à la date des données, regroupées par fournisseur.
 *
 * @param commandesOuvertesConnues vrai si des commandes d'achat ouvertes sont chargées et comptées
 * @param lignes                   urgentes d'abord, puis par fournisseur et par date
 */
public record PropositionCommandes(LocalDate dateDonnees, OptionsProposition options, boolean commandesOuvertesConnues,
                                   List<LigneProposition> lignes, List<TotalFournisseur> fournisseurs,
                                   int nbUrgentes, double valeurTotale) {

    /** Ce qu'on enverrait à un fournisseur. */
    public record TotalFournisseur(String fournisseur, int nbLignes, int nbUrgentes, double valeur, Double palettes) {
    }
}
