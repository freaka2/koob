package com.koob.domaine.modele.reseau;

import java.util.List;

/**
 * Effet d'une centralisation du stock des références multi-sites (« risk pooling »), calculé sur les demandes
 * réelles de chaque site : les variations qui se compensent entre sites n'ont plus à être couvertes deux fois.
 * Ne tient compte ni du transport supplémentaire ni du délai de livraison aux sites : à mettre en regard.
 *
 * @param gainStockMoyenValeur baisse du stock moyen (sécurité + cycle), en euros
 * @param gainPossessionAn     coût de possession annuel évité
 */
public record Mutualisation(int nbArticles, double securiteDecentraliseeValeur, double securiteCentraliseeValeur,
                            double cycleDecentraliseValeur, double cycleCentraliseValeur, double gainStockMoyenValeur,
                            double gainPossessionAn, List<ArticleMutualise> articles) {

    public Mutualisation {
        articles = List.copyOf(articles);
    }
}
