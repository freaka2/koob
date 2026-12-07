package com.koob.domaine.modele.analyse;

import java.time.LocalDate;
import java.util.List;

/**
 * Analyse complète du portefeuille d'articles.
 *
 * @param articles triés par valeur de surstock décroissante, puis par gain annuel
 */
public record ResultatAnalyse(ParametresAnalyse parametres, Synthese synthese, List<CelluleMatrice> matrice,
                              List<PointPareto> pareto, List<AnalyseArticle> articles) {

    public ResultatAnalyse {
        matrice = List.copyOf(matrice);
        pareto = List.copyOf(pareto);
        articles = List.copyOf(articles);
    }

    /**
     * Totaux du portefeuille, actuels et cibles. Valeurs en euros.
     *
     * @param tauxServiceGlobal taux de service visé du portefeuille : moyenne des taux par article pondérée par
     *                          la valeur consommée (les articles sans consommation n'ont pas de service à rendre)
     * @param tauxRemplissageGlobal part de la demande servie depuis le stock, pondérée de la même façon
     * @param nbTauxPersonnalises articles dont le taux de service a été choisi individuellement
     * @param tauxServiceObserveGlobal service par cycle obtenu avec la gestion actuelle, pondéré par la valeur
     *                          consommée ; nul si aucun article ne permet de le mesurer (stocks reconstitués)
     * @param disponibiliteObserveeGlobale part des jours ouvrés avec du stock, pondérée de même
     */
    public record Synthese(LocalDate du, LocalDate au, int joursOuvres, int nbArticles, int nbAModifier,
                           double valeurStockActuel, double valeurStockMoyenActuel, double valeurStockMoyenCible,
                           double surstockValeur, double economieSurstockAn, int nbArticlesEnSurstock,
                           double stockDormantValeur, int nbArticlesDormants,
                           double economiePossession, double economiePassation, double gainAnnuel,
                           double tresorerieLiberee, double coutTotalActuel, double coutTotalCible,
                           boolean stocksEstimes, double tauxServiceGlobal, double tauxRemplissageGlobal,
                           int nbTauxPersonnalises, Double tauxServiceObserveGlobal,
                           Double disponibiliteObserveeGlobale) {
    }

    /** Un segment de la matrice ABC/XYZ. */
    public record CelluleMatrice(String classeAbc, String classeXyz, String politique, int nbArticles,
                                 double partValeurConsommee, double valeurStockActuel, double surstockValeur,
                                 double gainAnnuel) {
    }

    /** Point de la courbe de Pareto : part des articles (en %) → part cumulée du critère (en %). */
    public record PointPareto(double partArticles, double partValeur) {
    }
}
