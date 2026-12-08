package com.koob.domaine.modele.scenario;

import com.koob.domaine.modele.analyse.ResultatAnalyse.Synthese;
import com.koob.domaine.modele.reseau.Dimensionnement;

/**
 * Ce que donne un scénario sur les données actuelles, pour le comparer aux autres.
 *
 * @param synthese          analyse du réseau du scénario (stock cible à l'horizon, coûts de gestion du stock)
 * @param tauxServiceMoyen  taux de service visé, pondéré par la valeur consommée
 * @param coutSurfaceAn     surface cible × coût du m²
 * @param coutAnnuelTotal   possession + passation + surface + transport + autres coûts annuels
 */
public record EvaluationScenario(String id, String libelle, int nbSites, double facteurVolume, Synthese synthese,
                                 Dimensionnement surfaces, double tauxServiceMoyen, double coutSurfaceAn,
                                 double transportAnnuel, double autresCoutsAnnuels, double coutAnnuelTotal,
                                 double investissement) {
}
