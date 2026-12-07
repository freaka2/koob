package com.koob.domaine.modele.appro;

import com.koob.domaine.modele.CleArticle;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Une ligne de commande d'achat réceptionnée : de quoi mesurer le délai réel d'un fournisseur et sa ponctualité.
 *
 * @param datePrevue date de livraison confirmée ou demandée ; nulle si l'extraction ne la donne pas
 * @param quantite   quantité reçue ; nulle si inconnue
 */
public record ReceptionAchat(String codeArticle, String site, String fournisseur, String commande,
                             LocalDate dateCommande, LocalDate datePrevue, LocalDate dateReception,
                             BigDecimal quantite) {

    public ReceptionAchat {
        if (codeArticle == null || codeArticle.isBlank() || site == null || site.isBlank()) {
            throw new IllegalArgumentException("Article et site obligatoires");
        }
        if (fournisseur == null || fournisseur.isBlank()) {
            throw new IllegalArgumentException("Fournisseur obligatoire");
        }
        if (dateCommande == null || dateReception == null) {
            throw new IllegalArgumentException("Dates de commande et de réception obligatoires");
        }
        if (dateReception.isBefore(dateCommande)) {
            throw new IllegalArgumentException("Réception (" + dateReception + ") antérieure à la commande (" + dateCommande + ")");
        }
        codeArticle = codeArticle.strip();
        site = site.strip();
        fournisseur = fournisseur.strip();
        commande = commande == null || commande.isBlank() ? null : commande.strip();
    }

    public CleArticle cleArticle() {
        return new CleArticle(codeArticle, site);
    }

    /** Délai réel, en jours calendaires, de la commande à la réception. */
    public long delaiJours() {
        return ChronoUnit.DAYS.between(dateCommande, dateReception);
    }

    /** Jours de retard sur la date prévue (négatif = en avance) ; nul sans date prévue. */
    public Long retardJours() {
        return datePrevue == null ? null : ChronoUnit.DAYS.between(datePrevue, dateReception);
    }
}
