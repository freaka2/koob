package com.koob.domaine.modele.suivi;

/**
 * Indicateur sur lequel un accompagnement s'engage. Tous viennent de l'historique des imports, calculés avec les
 * paramètres par défaut : d'un mois à l'autre, ils restent comparables.
 */
public enum IndicateurSuivi {

    /** Valeur du stock en fin de période, en euros : à faire baisser. */
    VALEUR_STOCK(true),
    /** Valeur du stock au-delà du stock maximal recalculé, en euros : à faire baisser. */
    SURSTOCK(true),
    /** Valeur des articles sans consommation sur la période, en euros : à faire baisser. */
    STOCK_DORMANT(true),
    /** Service par cycle obtenu par la gestion actuelle, entre 0 et 1 : à faire monter. */
    TAUX_SERVICE(false);

    private final boolean aBaisser;

    IndicateurSuivi(boolean aBaisser) {
        this.aBaisser = aBaisser;
    }

    /** Vrai si l'objectif est une baisse, faux si c'est une hausse. */
    public boolean aBaisser() {
        return aBaisser;
    }

    /** Valeur admise pour cet indicateur : un montant positif, ou un taux entre 0 et 1 ; nul reste nul. */
    Double valider(Double valeur, String quoi) {
        if (valeur == null) {
            return null;
        }
        if (!Double.isFinite(valeur) || valeur < 0) {
            throw new IllegalArgumentException(quoi + " : nombre positif attendu");
        }
        if (this == TAUX_SERVICE && valeur > 1) {
            throw new IllegalArgumentException(quoi + " : taux entre 0 et 1 attendu");
        }
        return valeur;
    }
}
