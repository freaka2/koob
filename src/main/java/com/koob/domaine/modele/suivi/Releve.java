package com.koob.domaine.modele.suivi;

import java.time.LocalDate;

import com.koob.domaine.modele.historique.PointHistorique;

/**
 * Les indicateurs suivis à une date : point de l'historique des imports, ou référence de départ d'un accompagnement
 * (relevée dans koob, ou saisie d'après les chiffres du client quand koob n'était pas encore là).
 *
 * @param au date des données
 */
public record Releve(LocalDate au, Double valeurStock, Double surstockValeur, Double stockDormantValeur,
                     Double tauxService) {

    public Releve {
        if (au == null) {
            throw new IllegalArgumentException("Un relevé doit être daté");
        }
        valeurStock = IndicateurSuivi.VALEUR_STOCK.valider(valeurStock, "Valeur du stock");
        surstockValeur = IndicateurSuivi.SURSTOCK.valider(surstockValeur, "Surstock");
        stockDormantValeur = IndicateurSuivi.STOCK_DORMANT.valider(stockDormantValeur, "Stock dormant");
        tauxService = IndicateurSuivi.TAUX_SERVICE.valider(tauxService, "Service obtenu");
    }

    /** Relevé d'un point de l'historique. */
    public static Releve de(PointHistorique p) {
        return new Releve(p.au(), p.valeurStock(), p.surstockValeur(), p.stockDormantValeur(), p.tauxServiceObserve());
    }

    /** Valeur d'un indicateur ; nulle si elle n'est pas connue. */
    public Double valeur(IndicateurSuivi indicateur) {
        return switch (indicateur) {
            case VALEUR_STOCK -> valeurStock;
            case SURSTOCK -> surstockValeur;
            case STOCK_DORMANT -> stockDormantValeur;
            case TAUX_SERVICE -> tauxService;
        };
    }
}
