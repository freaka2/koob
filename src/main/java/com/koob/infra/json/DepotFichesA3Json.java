package com.koob.infra.json;

import com.koob.domaine.modele.probleme.FicheA3;
import com.koob.domaine.port.sortant.DepotFichesA3;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Fiches de résolution de problème (A3), un fichier JSON par fiche. */
public final class DepotFichesA3Json implements DepotFichesA3 {

    private final DepotFichiersJson<FicheA3> fichiers;

    public DepotFichesA3Json(JsonMapper json, Path repertoire) {
        this(json, repertoire, Chiffrement.AUCUN);
    }

    public DepotFichesA3Json(JsonMapper json, Path repertoire, Chiffrement chiffrement) {
        this.fichiers = new DepotFichiersJson<>(json, repertoire, FicheA3.class, FicheA3::id,
                "fiche A3", chiffrement);
    }

    @Override
    public List<FicheA3> lister() {
        return fichiers.lister();
    }

    @Override
    public Optional<FicheA3> obtenir(String id) {
        return fichiers.obtenir(id);
    }

    @Override
    public void enregistrer(FicheA3 fiche) {
        fichiers.enregistrer(fiche);
    }

    @Override
    public void supprimer(String id) {
        fichiers.supprimer(id);
    }
}
