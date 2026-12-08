package com.koob.domaine.modele;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Article géré sur un site (division SAP, dépôt Sage...).
 *
 * @param prixUnitaire   prix par unité de base, déjà ramené à l'unité de prix
 * @param stockActuel    stock à la date de l'extraction, facultatif
 * @param delaiJours     délai d'approvisionnement en jours calendaires, facultatif
 * @param stockSecurite  stock de sécurité paramétré dans l'ERP, facultatif
 * @param tailleLot      taille de lot paramétrée dans l'ERP, facultative
 * @param quantiteParPalette quantité d'unités de base par palette (ou unité de manutention), facultative
 * @param volumeUnitaire volume d'une unité de base en litres (dm³), facultatif
 */
public record Article(String code, String site, String designation, String unite, String famille,
                      BigDecimal prixUnitaire, BigDecimal stockActuel, Integer delaiJours,
                      BigDecimal stockSecurite, BigDecimal tailleLot, BigDecimal quantiteParPalette,
                      BigDecimal volumeUnitaire) {

    public Article {
        Validations.exigerTexte(code, "code article");
        Validations.exigerTexte(site, "site");
        Objects.requireNonNull(prixUnitaire, "prix unitaire");
        if (prixUnitaire.signum() < 0) {
            throw new IllegalArgumentException("Prix unitaire négatif pour l'article " + code);
        }
        if (delaiJours != null && delaiJours < 0) {
            throw new IllegalArgumentException("Délai d'approvisionnement négatif pour l'article " + code);
        }
        // Zéro ou négatif = non renseigné dans la plupart des ERP.
        quantiteParPalette = quantiteParPalette == null || quantiteParPalette.signum() <= 0 ? null : quantiteParPalette;
        volumeUnitaire = volumeUnitaire == null || volumeUnitaire.signum() <= 0 ? null : volumeUnitaire;
    }

    /** Article sans données de conditionnement. */
    public Article(String code, String site, String designation, String unite, String famille, BigDecimal prixUnitaire,
                   BigDecimal stockActuel, Integer delaiJours, BigDecimal stockSecurite, BigDecimal tailleLot) {
        this(code, site, designation, unite, famille, prixUnitaire, stockActuel, delaiJours, stockSecurite, tailleLot,
                null, null);
    }

    /** Article sans paramètres de stock. */
    public Article(String code, String site, String designation, String unite, String famille, BigDecimal prixUnitaire) {
        this(code, site, designation, unite, famille, prixUnitaire, null, null, null, null, null, null);
    }

    public CleArticle cle() {
        return new CleArticle(code, site);
    }
}
