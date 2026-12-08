package com.koob.infra.json;

import com.koob.domaine.modele.scenario.Scenario;
import com.koob.domaine.port.sortant.DepotScenarios;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Scénarios, un fichier JSON chacun. */
public final class DepotScenariosJson implements DepotScenarios {

    private final DepotFichiersJson<Scenario> fichiers;

    public DepotScenariosJson(JsonMapper json, Path repertoire) {
        this(json, repertoire, Chiffrement.AUCUN);
    }

    public DepotScenariosJson(JsonMapper json, Path repertoire, Chiffrement chiffrement) {
        this.fichiers = new DepotFichiersJson<>(json, repertoire, Scenario.class, Scenario::id, "scénario", chiffrement);
    }

    @Override
    public List<Scenario> lister() {
        return fichiers.lister();
    }

    @Override
    public Optional<Scenario> obtenir(String id) {
        return fichiers.obtenir(id);
    }

    @Override
    public void enregistrer(Scenario scenario) {
        fichiers.enregistrer(scenario);
    }

    @Override
    public void supprimer(String id) {
        fichiers.supprimer(id);
    }
}
