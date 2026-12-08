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
     * Totaux du portefeuille, actuels et cibles. Valeurs en euros. Le stock moyen cible est celui de la simulation ;
     * le stock moyen théorique (sécurité + lot / 2) est donné pour comparaison.
     *
     * @param tauxRemplissageSimule part de la valeur consommée servie sur stock dans la simulation de la cible
     * @param nbArticlesAvecRupture articles dont la simulation a connu au moins un jour de rupture
     * @param nbArticlesIrreguliers articles à demande intermittente ou erratique (loi normale fragile)
     */
    public record Synthese(LocalDate du, LocalDate au, int joursOuvres, int nbArticles, int nbAModifier,
                           double valeurStockActuel, double valeurStockMoyenActuel, double valeurStockMoyenCible,
                           double valeurStockMoyenCibleTheorique, Double tauxRemplissageSimule,
                           int nbArticlesAvecRupture, int nbArticlesIrreguliers,
                           double surstockValeur, double economieSurstockAn, int nbArticlesEnSurstock,
                           double stockDormantValeur, int nbArticlesDormants,
                           double economiePossession, double economiePassation, double gainAnnuel,
                           double tresorerieLiberee, double coutTotalActuel, double coutTotalCible,
                           boolean stocksEstimes) {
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
