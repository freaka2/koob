package com.koob.domaine.modele.historique;

import java.util.List;

/**
 * État de chaque article lors d'un import, conservé avec le point d'historique de même identifiant pour comparer
 * deux analyses article par article.
 */
public record PhotoArticles(String id, List<EtatArticle> articles) {

    public PhotoArticles {
        articles = articles == null ? List.of() : List.copyOf(articles);
    }

    /**
     * Un article tel que l'analyse par défaut l'a vu.
     *
     * @param consommationAnnuelle consommation ramenée à l'année, en unités
     * @param valeurConsommation   consommation annuelle en euros
     * @param valeurStock          stock final en euros
     * @param dormant              stock sans aucune consommation sur la période
     */
    public record EtatArticle(String code, String site, String designation, String famille, String classeAbc,
                              String classeXyz, double prix, double consommationAnnuelle, double valeurConsommation,
                              double stockFinal, double valeurStock, double surstockValeur, boolean dormant) {
    }
}
