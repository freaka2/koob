package com.koob.domaine.modele.qualite;

import java.util.List;

/**
 * Résultat d'un contrôle : ce qu'il vérifie, ce qu'il a trouvé et comment le corriger.
 *
 * @param code         identifiant stable du contrôle (ex. PRIX_NUL)
 * @param global       vrai pour un contrôle de l'extraction entière (période, réceptions...), sans liste d'articles
 * @param effet        ce que l'anomalie change dans l'analyse
 * @param correction   ce qu'il faut corriger, et où (fiche article de l'ERP, périmètre de l'extraction...)
 * @param nbArticles   nombre d'articles touchés (0 pour un contrôle global)
 * @param valeurStock  valeur du stock des articles touchés
 * @param articles     les articles touchés, les plus gros stocks d'abord ; liste éventuellement tronquée
 */
public record ControleQualite(String code, Gravite gravite, boolean global, String titre, String effet,
                              String correction, int nbArticles, double valeurStock, List<ArticleConcerne> articles) {
    public ControleQualite {
        articles = List.copyOf(articles);
    }
}
