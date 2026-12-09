package com.koob.domaine.modele.appro;

import com.koob.domaine.modele.CleArticle;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Une échéance de commande d'achat pas encore livrée : ce qui va entrer en stock, et quand.
 *
 * @param commande     numéro de la commande ; nul si l'extraction ne le donne pas
 * @param poste        poste (ligne) de la commande ; nul si inconnu
 * @param quantite     quantité restant à livrer, strictement positive
 * @param datePrevue   date de livraison confirmée (à défaut, demandée)
 * @param dateCommande date de la commande ; nulle si inconnue
 */
public record CommandeOuverte(String codeArticle, String site, String fournisseur, String commande, String poste,
                              BigDecimal quantite, LocalDate datePrevue, LocalDate dateCommande) {

    public CommandeOuverte {
        if (codeArticle == null || codeArticle.isBlank() || site == null || site.isBlank()) {
            throw new IllegalArgumentException("Article et site obligatoires");
        }
        if (quantite == null || quantite.signum() <= 0) {
            throw new IllegalArgumentException("Quantité restant à livrer nulle ou absente");
        }
        if (datePrevue == null) {
            throw new IllegalArgumentException("Date de livraison prévue obligatoire");
        }
        codeArticle = codeArticle.strip();
        site = site.strip();
        fournisseur = fournisseur == null || fournisseur.isBlank() ? null : fournisseur.strip();
        commande = commande == null || commande.isBlank() ? null : commande.strip();
        poste = poste == null || poste.isBlank() ? null : poste.strip();
    }

    public CleArticle cleArticle() {
        return new CleArticle(codeArticle, site);
    }

    /** « 4500000123 / 10 », ou ce qu'on en connaît. */
    public String reference() {
        if (commande == null) {
            return poste == null ? "" : "poste " + poste;
        }
        return poste == null ? commande : commande + " / " + poste;
    }
}
