package com.koob.infra.json;

import com.koob.domaine.modele.historique.PhotoArticles;
import com.koob.domaine.modele.historique.PointHistorique;
import com.koob.domaine.port.sortant.DepotHistorique;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Historique des imports, un fichier JSON par extraction. */
public final class DepotHistoriqueJson implements DepotHistorique {

    private final DepotFichiersJson<PointHistorique> fichiers;
    private final DepotFichiersJson<PhotoArticles> photos;

    public DepotHistoriqueJson(JsonMapper json, Path repertoire) {
        this(json, repertoire, Chiffrement.AUCUN);
    }

    public DepotHistoriqueJson(JsonMapper json, Path repertoire, Chiffrement chiffrement) {
        this.fichiers = new DepotFichiersJson<>(json, repertoire, PointHistorique.class, PointHistorique::id,
                "point d'historique", chiffrement);
        this.photos = new DepotFichiersJson<>(json, repertoire.resolve("articles"), PhotoArticles.class,
                PhotoArticles::id, "état des articles", chiffrement);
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
        photos.supprimer(id);
    }

    @Override
    public void enregistrerArticles(PhotoArticles photo) {
        photos.enregistrer(photo);
    }

    @Override
    public Optional<PhotoArticles> articles(String id) {
        return photos.obtenir(id);
    }
}
