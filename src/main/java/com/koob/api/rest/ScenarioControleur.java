package com.koob.api.rest;

import com.koob.domaine.modele.scenario.EvaluationScenario;
import com.koob.domaine.modele.scenario.Scenario;
import com.koob.domaine.port.entrant.GererScenarios;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/scenarios")
public class ScenarioControleur {

    private final GererScenarios scenarios;

    public ScenarioControleur(GererScenarios scenarios) {
        this.scenarios = scenarios;
    }

    @GetMapping
    public List<Scenario> lister() {
        return scenarios.lister();
    }

    @GetMapping("/{id}")
    public Scenario obtenir(@PathVariable String id) {
        return scenarios.obtenir(id);
    }

    /** Nouveau scénario : l'identifiant est attribué d'après le libellé. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Scenario creer(@RequestBody Scenario scenario) {
        if (scenario.id() != null) {
            throw new IllegalArgumentException("Un nouveau scénario ne doit pas avoir d'identifiant : utilisez PUT pour le modifier");
        }
        return scenarios.enregistrer(scenario);
    }

    @PutMapping("/{id}")
    public Scenario enregistrer(@PathVariable String id, @RequestBody Scenario scenario) {
        if (!id.equals(scenario.id())) {
            throw new IllegalArgumentException("L'identifiant de l'URL (" + id + ") diffère de celui du scénario (" + scenario.id() + ")");
        }
        return scenarios.enregistrer(scenario);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable String id) {
        scenarios.supprimer(id);
    }

    /** Calcule un scénario sans l'enregistrer (essai en cours d'édition). */
    @PostMapping("/evaluation")
    public EvaluationScenario evaluer(@RequestBody Scenario scenario) {
        return scenarios.evaluer(scenario);
    }

    /** Évalue les scénarios demandés ; le premier sert de référence. */
    @GetMapping("/comparaison")
    public List<EvaluationScenario> comparer(@RequestParam List<String> ids) {
        return scenarios.comparer(ids);
    }
}
