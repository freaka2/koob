package com.koob.domaine.modele.scenario;

import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.reseau.ParametresSurface;

import java.time.Instant;

/**
 * Jeu d'hypothèses enregistré, rejouable et comparable à d'autres : segmentation, politiques,
 * coûts et période de l'analyse ; pour le schéma directeur, volumes projetés, organisation des sites,
 * hypothèses de surface et coûts chiffrés par l'utilisateur.
 *
 * @param id         identifiant technique ; nul à la création, il est alors attribué à l'enregistrement
 * @param projection volumes à l'horizon ; aucune = volumes observés
 * @param reseau     regroupements de sites ; aucun = réseau actuel
 */
public record Scenario(String id, String libelle, String description, ParametresAnalyse parametres,
                       Projection projection, Reseau reseau, ParametresSurface surfaces, CoutsScenario couts,
                       Instant creeLe, Instant modifieLe) {

    public Scenario {
        if (id != null) {
            Identifiants.exiger(id, "scénario");
        }
        if (libelle == null || libelle.isBlank()) {
            throw new IllegalArgumentException("Le scénario doit avoir un libellé");
        }
        libelle = libelle.strip();
        description = description == null || description.isBlank() ? null : description.strip();
        parametres = parametres == null ? ParametresAnalyse.parDefaut() : parametres;
        projection = projection == null ? new Projection(0, null) : projection;
        reseau = reseau == null ? new Reseau(null) : reseau;
        surfaces = surfaces == null ? ParametresSurface.parDefaut() : surfaces;
        couts = couts == null ? CoutsScenario.AUCUN : couts;
    }

    /** Scénario de réglages seuls : volumes et réseau actuels. */
    public Scenario(String id, String libelle, String description, ParametresAnalyse parametres) {
        this(id, libelle, description, parametres, null, null, null, null, null, null);
    }

    public Scenario enregistre(String nouvelId, Instant creation, Instant modification) {
        return new Scenario(nouvelId, libelle, description, parametres, projection, reseau, surfaces, couts,
                creation, modification);
    }
}
