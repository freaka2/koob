package com.koob.infra.json;

import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.port.sortant.DepotActions;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Actions du plan, un fichier JSON par action. */
public final class DepotActionsJson implements DepotActions {

    private final DepotFichiersJson<ActionPlan> fichiers;

    public DepotActionsJson(JsonMapper json, Path repertoire) {
        this(json, repertoire, Chiffrement.AUCUN);
    }

    public DepotActionsJson(JsonMapper json, Path repertoire, Chiffrement chiffrement) {
        this.fichiers = new DepotFichiersJson<>(json, repertoire, ActionPlan.class, ActionPlan::id, "action",
                chiffrement);
    }

    @Override
    public List<ActionPlan> lister() {
        return fichiers.lister();
    }

    @Override
    public Optional<ActionPlan> obtenir(String id) {
        return fichiers.obtenir(id);
    }

    @Override
    public void enregistrer(ActionPlan action) {
        fichiers.enregistrer(action);
    }

    @Override
    public void supprimer(String id) {
        fichiers.supprimer(id);
    }
}
