package com.koob.domaine.modele.scenario;

import com.koob.domaine.modele.analyse.ResultatAnalyse.Synthese;

/** Ce que donne un scénario sur les données actuelles, pour le comparer aux autres. */
public record EvaluationScenario(String id, String libelle, Synthese synthese) {
}
