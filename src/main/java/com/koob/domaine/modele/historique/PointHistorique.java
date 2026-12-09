package com.koob.domaine.modele.historique;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Photographie des indicateurs clés après un import, calculée avec les paramètres par défaut pour rester comparable
 * d'un import à l'autre. Deux imports de la même extraction (même période, mêmes volumes) donnent le même point.
 *
 * @param id                   « du-au-articles-mouvements » : réimporter la même extraction met le point à jour
 * @param importeLe            dernier import qui a donné ce point
 * @param valeurStock          valeur du stock en fin de période, en euros
 * @param tauxServiceObserve   service par cycle obtenu par la gestion actuelle ; nul s'il n'est pas mesurable
 * @param scoreQualite         note de qualité des données, de 0 à 100
 */
public record PointHistorique(String id, Instant importeLe, LocalDate du, LocalDate au, int nbArticles,
                              int nbMouvements, double valeurStock, double surstockValeur, double stockDormantValeur,
                              double gainAnnuel, double tresorerieLiberee, int nbAModifier,
                              Double tauxServiceObserve, Double disponibiliteObservee, int scoreQualite,
                              String niveauQualite) {

    /** Identifiant d'une extraction : la même période et les mêmes volumes désignent la même extraction. */
    public static String identifiant(LocalDate du, LocalDate au, int nbArticles, int nbMouvements) {
        return du + "-" + au + "-" + nbArticles + "-" + nbMouvements;
    }
}
