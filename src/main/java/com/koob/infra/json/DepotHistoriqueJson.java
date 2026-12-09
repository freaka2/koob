package com.koob.infra.json;

import com.koob.domaine.modele.historique.PointHistorique;
import com.koob.domaine.port.sortant.DepotHistorique;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;

/** Historique des imports, un fichier JSON par extraction. */
public final class DepotHistoriqueJson implements DepotHistorique {

    private final DepotFichiersJson<PointHistorique> fichiers;

    public DepotHistoriqueJson(JsonMapper json, Path repertoire) {
        this(json, repertoire, Chiffrement.AUCUN);
    }

    public DepotHistoriqueJson(JsonMapper json, Path repertoire, Chiffrement chiffrement) {
        this.fichiers = new DepotFichiersJson<>(json, repertoire, PointHistorique.class, PointHistorique::id,
                "point d'historique", chiffrement);
    }

    @Override
    public List<PointHistorique> lister() {
        return fichiers.lister();
    }

    @Override
    public void enregistrer(PointHistorique point) {
        fichiers.enregistrer(point);
    }

    @Override
    public void supprimer(String id) {
        fichiers.supprimer(id);
    }
}
