package com.koob.domaine.modele.reseau;

/**
 * Photographie d'un site pour le diagnostic du schéma directeur. Valeurs en euros.
 *
 * @param nbArticlesPartages références également gérées sur un autre site : candidates à la mutualisation
 * @param couvertureJours    stock moyen / consommation journalière, en jours ouvrés ; nulle sans consommation
 * @param partTransferts     part des mouvements du site qui sont des transferts (entre magasins ou entre sites)
 */
public record IndicateursSite(String site, int nbArticles, int nbArticlesPartages, double valeurStock,
                              double valeurStockMoyen, double valeurStockMoyenCible, double valeurConsommationAnnuelle,
                              Double couvertureJours, double surstockValeur, double dormantValeur, double gainAnnuel,
                              long nbMouvements, double partTransferts) {
}
