package com.koob.domaine.modele.scenario;

import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.analyse.ParametresAnalyse;

import java.time.Instant;

/**
 * Jeu d'hypothèses enregistré, rejouable et comparable à d'autres : segmentation, politiques,
 * coûts et période de l'analyse.
 *
 * @param id identifiant technique ; nul à la création, il est alors attribué à l'enregistrement
 */
public record Scenario(String id, String libelle, String description, ParametresAnalyse parametres,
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
    }

    public Scenario enregistre(String nouvelId, Instant creation, Instant modification) {
        return new Scenario(nouvelId, libelle, description, parametres, creation, modification);
    }
}
