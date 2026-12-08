package com.koob.domaine.modele.scenario;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Organisation des stocks envisagée : chaque site source voit son stock et sa demande portés par un site
 * d'accueil (existant ou nouveau, ex. une plateforme « HUB »). Les sites non cités restent tels quels.
 */
public record Reseau(Map<String, String> regroupements) {

    public Reseau {
        Map<String, String> propres = new LinkedHashMap<>();
        if (regroupements != null) {
            regroupements.forEach((source, accueil) -> {
                if (source == null || source.isBlank() || accueil == null || accueil.isBlank()) {
                    return;
                }
                if (!source.strip().equals(accueil.strip())) {
                    propres.put(source.strip(), accueil.strip());
                }
            });
        }
        for (String accueil : propres.values()) {
            if (propres.containsKey(accueil)) {
                throw new IllegalArgumentException("Le site d'accueil " + accueil
                        + " est lui-même regroupé ailleurs : indiquez directement le site final");
            }
        }
        regroupements = Map.copyOf(propres);
    }

    public String siteFinal(String site) {
        return regroupements.getOrDefault(site, site);
    }

    public boolean estVide() {
        return regroupements.isEmpty();
    }
}
