package com.koob.domaine.modele;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Mouvement de stock élémentaire.
 *
 * @param magasin     emplacement de stockage (magasin central, bord de ligne...), facultatif
 * @param codeOrigine code du mouvement dans l'ERP source (ex. type de mouvement SAP « 261 »), pour la traçabilité
 * @param quantite    quantité signée du point de vue du stock : positive pour une entrée, négative pour une sortie
 */
public record MouvementStock(String codeArticle, String site, String magasin, LocalDate date, TypeMouvement type,
                             String codeOrigine, BigDecimal quantite) {

    public MouvementStock {
        Validations.exigerTexte(codeArticle, "code article");
        Validations.exigerTexte(site, "site");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(type, "type de mouvement");
        Objects.requireNonNull(quantite, "quantité");
    }

    public CleArticle cleArticle() {
        return new CleArticle(codeArticle, site);
    }
}
