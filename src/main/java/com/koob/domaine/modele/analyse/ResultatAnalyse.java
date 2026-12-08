package com.koob.domaine.modele.analyse;

import java.time.LocalDate;
import java.util.List;

/**
 * Analyse complète du portefeuille d'articles.
 *
 * @param articles triés par valeur de surstock décroissante, puis par gain annuel
 * @param fournisseurs fiabilité de chaque fournisseur, du moins fiable au plus fiable ; vide sans réceptions chargées
 */
public record ResultatAnalyse(ParametresAnalyse parametres, Synthese synthese, List<CelluleMatrice> matrice,
                              List<PointPareto> pareto, List<AnalyseArticle> articles,
                              List<AnalyseFournisseur> fournisseurs) {

    public ResultatAnalyse {
        matrice = List.copyOf(matrice);
        pareto = List.copyOf(pareto);
        articles = List.copyOf(articles);
        fournisseurs = fournisseurs == null ? List.of() : List.copyOf(fournisseurs);
    }

    /**
     * Totaux du portefeuille, actuels et cibles. Valeurs en euros. Le stock moyen cible est celui de la simulation ;
     * le stock moyen théorique (sécurité + lot / 2) est donné pour comparaison.
     *
     * @param tauxRemplissageSimule part de la valeur consommée servie sur stock dans la simulation de la cible
     * @param nbArticlesAvecRupture articles dont la simulation a connu au moins un jour de rupture
     * @param nbArticlesIrreguliers articles à demande intermittente ou erratique (loi normale fragile)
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
                           double valeurStockMoyenCibleTheorique, Double tauxRemplissageSimule,
                           int nbArticlesAvecRupture, int nbArticlesIrreguliers,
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

    /**
     * Fiabilité d'un fournisseur, mesurée sur ses lignes de commande réceptionnées.
     *
     * @param delaiObserveJours     délai moyen réel, en jours calendaires
     * @param delaiErpJours         délai moyen paramétré dans l'ERP pour ses articles ; nul s'il n'y en a pas
     * @param ecartTypeDelaiJours   écart-type des écarts de délai au délai moyen de chaque article
     * @param tauxALHeure           part des lignes reçues au plus tard à la date prévue ; nul sans date prévue
     * @param retardMoyenJours      retard moyen sur la date prévue ; nul sans date prévue
     * @param valeurStockSecuriteAlea valeur du stock de sécurité imposée par l'irrégularité de ses délais
     */
    public record AnalyseFournisseur(String fournisseur, int nbLivraisons, int nbArticles, double delaiObserveJours,
                                     Double delaiErpJours, double ecartTypeDelaiJours, Double tauxALHeure,
                                     Double retardMoyenJours, double valeurStockSecuriteAlea) {
    }
}
