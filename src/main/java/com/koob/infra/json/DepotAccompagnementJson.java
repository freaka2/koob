package com.koob.infra.json;

import java.nio.file.Path;
import java.util.Optional;

import com.koob.domaine.modele.suivi.Accompagnement;
import com.koob.domaine.port.sortant.DepotAccompagnement;
import tools.jackson.databind.json.JsonMapper;

/** L'accompagnement de l'espace, en un seul fichier JSON (engagement et comptes rendus). */
public final class DepotAccompagnementJson implements DepotAccompagnement {

    private final DepotFichiersJson<Accompagnement> fichiers;

    public DepotAccompagnementJson(JsonMapper json, Path repertoire) {
        this(json, repertoire, Chiffrement.AUCUN);
    }

    public DepotAccompagnementJson(JsonMapper json, Path repertoire, Chiffrement chiffrement) {
        this.fichiers = new DepotFichiersJson<>(json, repertoire, Accompagnement.class, Accompagnement::id,
                "accompagnement", chiffrement);
    }

    @Override
    public Optional<Accompagnement> lire() {
        return fichiers.obtenir(Accompagnement.ID);
    }

    @Override
    public void enregistrer(Accompagnement accompagnement) {
        fichiers.enregistrer(accompagnement);
    }

    @Override
    public void supprimer() {
        fichiers.supprimer(Accompagnement.ID);
    }
}
