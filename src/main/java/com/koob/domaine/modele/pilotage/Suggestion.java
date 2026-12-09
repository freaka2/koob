package com.koob.domaine.modele.pilotage;

import java.time.LocalDate;

/**
 * Suggestion de commande pour un article, à la date des données.
 *
 * @param joursAvantCommande jours ouvrés avant d'atteindre le point de commande au rythme moyen ; nul sans consommation
 * @param dateCommande       date à laquelle passer la commande (date des données si c'est déjà le cas) ; nulle si hors horizon
 * @param quantite           quantité à commander : lots entiers, arrondis au conditionnement ; 0 si rien à commander
 * @param quantiteAReporter  stock au-delà du maximum cible, que les commandes en cours ne devraient pas grossir
 * @param tauxALHeure        ponctualité du fournisseur sur les réceptions chargées ; nulle si inconnue
 * @param enCommande         quantité déjà commandée et pas encore livrée (0 si inconnue)
 * @param prochaineLivraison date de la prochaine échéance ouverte ; nulle s'il n'y en a pas ou si elles sont inconnues
 */
public record Suggestion(String code, String site, String designation, String famille, String unite,
                         String segment, String approvisionneur, String fournisseur, Action action, String motif,
                         double stock, double stockSecurite, double pointCommande, double stockMax,
                         double consommationJour, Double couvertureJours, Double joursAvantCommande,
                         LocalDate dateCommande, double quantite, double valeur, double quantiteAReporter,
                         double valeurAReporter, Double tauxALHeure, double delaiJours,
                         double enCommande, LocalDate prochaineLivraison) {
}
