package com.koob.domaine.modele.echelonnement;

import java.time.LocalDate;

/**
 * Le stock projeté sur la fenêtre affichée, avec un échelonnement donné.
 *
 * @param stockMoyen        quantité moyenne en stock, fin de jour ouvré
 * @param valeurStockMoyen  sa valeur
 * @param pic               stock le plus haut atteint
 * @param joursSousSecurite jours ouvrés finis sous le stock de sécurité
 * @param joursRupture      jours ouvrés finis à zéro ou moins
 * @param premiereRupture   premier jour de rupture ; nul s'il n'y en a pas
 */
public record IndicateursProjection(double stockMoyen, double valeurStockMoyen, double pic, int joursSousSecurite,
                                    int joursRupture, LocalDate premiereRupture) {
}
