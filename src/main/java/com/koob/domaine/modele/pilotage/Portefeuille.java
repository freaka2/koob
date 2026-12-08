package com.koob.domaine.modele.pilotage;

/**
 * Synthèse du portefeuille d'un approvisionneur, pour le manager.
 *
 * @param tauxServiceObserve service obtenu sur la période, pondéré par la valeur consommée ; nul si non mesurable
 * @param charge             suggestions qui demandent une action (urgent, commander, planifier, reporter)
 */
public record Portefeuille(String approvisionneur, int nbArticles, double valeurStock, double surstockValeur,
                           double dormantValeur, int nbUrgent, int nbCommander, int nbPlanifier, int nbReporter,
                           int nbDormant, double valeurACommander, double gainAnnuel, Double tauxServiceObserve,
                           double tauxServiceVise, int nbArticlesEnRupture, int charge) {
}
