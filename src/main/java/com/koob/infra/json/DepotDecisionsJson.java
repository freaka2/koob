package com.koob.infra.json;

import com.koob.domaine.modele.decision.Decision;
import com.koob.domaine.port.sortant.DepotDecisions;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Journal des décisions, un fichier JSON par décision. */
public final class DepotDecisionsJson implements DepotDecisions {

    private final DepotFichiersJson<Decision> fichiers;

    public DepotDecisionsJson(JsonMapper json, Path repertoire) {
        this(json, repertoire, Chiffrement.AUCUN);
    }

    public DepotDecisionsJson(JsonMapper json, Path repertoire, Chiffrement chiffrement) {
        this.fichiers = new DepotFichiersJson<>(json, repertoire, Decision.class, Decision::id, "décision", chiffrement);
    }

    @Override
    public List<Decision> lister() {
        return fichiers.lister();
    }

    @Override
    public Optional<Decision> obtenir(String id) {
        return fichiers.obtenir(id);
    }

    @Override
    public void enregistrer(Decision decision) {
        fichiers.enregistrer(decision);
    }

    @Override
    public void supprimer(String id) {
        fichiers.supprimer(id);
    }
}
