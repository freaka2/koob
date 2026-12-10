package com.koob.domaine.modele.arbitrage;

import java.util.List;

/**
 * Ce que coûte en stock chaque point de taux de service, classe ABC par classe, puis pour l'ensemble.
 *
 * @param taux              taux de service essayés, du plus bas au plus haut
 * @param classes           une courbe par classe ABC (même ordre que les paramètres)
 * @param ensemble          même taux pour tous les articles
 * @param tauxPossession    taux de possession annuel utilisé pour le coût
 */
public record ArbitrageService(List<Double> taux, List<CourbeArbitrage> classes, CourbeArbitrage ensemble,
                               double tauxPossession) {

    /**
     * Courbe d'une classe : son taux de service actuel et, pour chaque taux essayé, le stock qu'il demande.
     *
     * @param nbArticles             articles consommés de la classe
     * @param valeurConsommation     consommation annuelle de la classe, en euros
     * @param tauxActuel             taux de service visé aujourd'hui, moyenne pondérée par la valeur consommée
     * @param valeurSecuriteActuelle valeur du stock de sécurité cible avec les réglages actuels (arrondis et plancher
     *                               empirique compris)
     * @param remplissageActuel      taux de remplissage β attendu avec les réglages actuels ; nul sans article
     * @param points                 un point par taux essayé
     */
    public record CourbeArbitrage(String classe, int nbArticles, double valeurConsommation, Double tauxActuel,
                                  double valeurSecuriteActuelle, Double remplissageActuel,
                                  List<PointArbitrage> points) {
    }

    /**
     * Un taux de service appliqué à tous les articles de la courbe.
     *
     * @param valeurSecurite       Σ z × σ_délai × prix
     * @param valeurStockMoyen     Σ (sécurité + lot / 2) × prix
     * @param coutPossessionAn     valeur du stock moyen × taux de possession
     * @param tauxRemplissage      β attendu, pondéré par la valeur consommée ; nul sans article
     * @param coutMarginalPoint    stock de sécurité ajouté par point de taux de service depuis le taux précédent,
     *                             en euros ; nul pour le premier point
     */
    public record PointArbitrage(double taux, double z, double valeurSecurite, double valeurStockMoyen,
                                 double coutPossessionAn, Double tauxRemplissage, Double coutMarginalPoint) {
    }
}
