package com.koob.domaine.modele.pilotage;

import java.time.LocalDate;
import java.util.List;

/**
 * Plan d'approvisionnement à la date des données : suggestions par article et synthèse par portefeuille.
 *
 * @param dateDonnees  dernier jour des mouvements, pris comme « aujourd'hui »
 * @param horizonJours jours ouvrés regardés devant pour grouper les commandes par fournisseur
 * @param suggestions  de la plus urgente à la plus tranquille
 * @param commandesOuvertesConnues vrai si des commandes d'achat ouvertes sont chargées : elles comptent dans la position
 */
public record PlanAppro(LocalDate dateDonnees, int horizonJours, List<Suggestion> suggestions,
                        List<Portefeuille> portefeuilles, boolean organisationChargee,
                        boolean commandesOuvertesConnues) {
}
