package com.koob.domaine.modele;

import java.util.List;

/** Contenu d'une extraction ERP une fois ramené au modèle commun. */
public record Extraction(List<Article> articles, List<MouvementStock> mouvements, List<Rejet> rejets) {

    public Extraction {
        articles = List.copyOf(articles);
        mouvements = List.copyOf(mouvements);
        rejets = List.copyOf(rejets);
    }
}
