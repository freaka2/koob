package com.koob.domaine.modele.organisation;

import com.koob.domaine.modele.CleArticle;

/**
 * Qui gère l'article et où il est consommé.
 *
 * @param approvisionneur    gestionnaire du portefeuille (SAP : gestionnaire MRP, MARC-DISPO) ; facultatif
 * @param poste              poste de travail qui consomme l'article en bord de ligne ; facultatif
 * @param conditionnement    quantité par contenant (bac, carton, palette) ; facultatif
 * @param emplacementMagasin adresse de stockage au magasin, pour les tournées ; facultative
 */
public record AffectationArticle(String code, String site, String approvisionneur, String poste,
                                 Double conditionnement, String emplacementMagasin) {

    public AffectationArticle {
        if (code == null || code.isBlank() || site == null || site.isBlank()) {
            throw new IllegalArgumentException("Code article et site obligatoires");
        }
        if (conditionnement != null && conditionnement <= 0) {
            throw new IllegalArgumentException("Conditionnement nul ou négatif pour l'article " + code);
        }
    }

    public CleArticle cle() {
        return new CleArticle(code, site);
    }
}
