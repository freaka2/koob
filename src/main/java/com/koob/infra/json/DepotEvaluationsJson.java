package com.koob.infra.json;

import com.koob.domaine.modele.maturite.EvaluationMaturite;
import com.koob.domaine.port.sortant.DepotEvaluations;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Auto-évaluations de maturité, un fichier JSON par évaluation. */
public final class DepotEvaluationsJson implements DepotEvaluations {

    private final DepotFichiersJson<EvaluationMaturite> fichiers;

    public DepotEvaluationsJson(JsonMapper json, Path repertoire) {
        this(json, repertoire, Chiffrement.AUCUN);
    }

    public DepotEvaluationsJson(JsonMapper json, Path repertoire, Chiffrement chiffrement) {
        this.fichiers = new DepotFichiersJson<>(json, repertoire, EvaluationMaturite.class, EvaluationMaturite::id,
                "évaluation", chiffrement);
    }

    @Override
    public List<EvaluationMaturite> lister() {
        return fichiers.lister();
    }

    @Override
    public Optional<EvaluationMaturite> obtenir(String id) {
        return fichiers.obtenir(id);
    }

    @Override
    public void enregistrer(EvaluationMaturite evaluation) {
        fichiers.enregistrer(evaluation);
    }

    @Override
    public void supprimer(String id) {
        fichiers.supprimer(id);
    }
}
