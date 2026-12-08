package com.koob.domaine.service;

import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.scenario.EvaluationScenario;
import com.koob.domaine.modele.scenario.Scenario;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.GererScenarios;
import com.koob.domaine.port.sortant.DepotScenarios;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/** Enregistre les scénarios et les évalue sur les données actuellement chargées. */
public final class ServiceScenarios implements GererScenarios {

    private final DepotScenarios depot;
    private final AnalyserStocks analyse;
    private final Clock horloge;

    public ServiceScenarios(DepotScenarios depot, AnalyserStocks analyse, Clock horloge) {
        this.depot = depot;
        this.analyse = analyse;
        this.horloge = horloge;
    }

    @Override
    public List<Scenario> lister() {
        return depot.lister().stream()
                .sorted(Comparator.comparing(Scenario::modifieLe, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Override
    public Scenario obtenir(String id) {
        return depot.obtenir(Identifiants.exiger(id, "scénario"))
                .orElseThrow(() -> new IllegalArgumentException("Scénario introuvable : " + id));
    }

    @Override
    public Scenario enregistrer(Scenario scenario) {
        Instant maintenant = horloge.instant();
        String id = scenario.id() != null ? scenario.id() : Identifiants.nouveau(scenario.libelle(), maintenant);
        Instant creation = depot.obtenir(id).map(Scenario::creeLe).orElse(maintenant);
        Scenario enregistre = scenario.enregistre(id, creation, maintenant);
        depot.enregistrer(enregistre);
        return enregistre;
    }

    @Override
    public void supprimer(String id) {
        depot.supprimer(Identifiants.exiger(id, "scénario"));
    }

    @Override
    public EvaluationScenario evaluer(Scenario scenario) {
        return new EvaluationScenario(scenario.id(), scenario.libelle(), analyse.analyser(scenario.parametres()).synthese());
    }

    @Override
    public List<EvaluationScenario> comparer(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("Choisissez au moins un scénario à comparer");
        }
        return ids.stream().map(this::obtenir).map(this::evaluer).toList();
    }
}
