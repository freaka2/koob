package com.koob.domaine.modele.prevision;

import java.time.LocalDate;
import java.util.List;

/**
 * Prévision de la consommation mensuelle et son contrôle a posteriori : chaque méthode est rejouée sur les mois
 * passés (prévision du mois à partir des seuls mois antérieurs) et son erreur comparée à celle de la moyenne.
 *
 * @param mois              mois complets de la période (aaaa-mm), dans l'ordre
 * @param moisPrevus        mois prévus après la période
 * @param minHistorique     mois d'historique avant la première prévision contrôlée
 * @param alpha             coefficient du lissage exponentiel
 * @param nbArticlesEvalues articles consommés sur assez de mois pour être contrôlés
 * @param nbArticlesMieuxQueMoyenne articles pour lesquels une méthode bat nettement la moyenne
 * @param articles          les articles contrôlés, les plus gros consommateurs d'abord (bornés à l'affichage)
 */
public record BilanPrevision(LocalDate du, LocalDate au, List<String> mois, List<String> moisPrevus,
                             int minHistorique, double alpha, double seuilGain, boolean saisonnaliteDisponible,
                             List<BilanMethode> methodes, int nbArticlesEvalues, int nbArticlesMieuxQueMoyenne,
                             List<PrevisionArticle> articles) {

    /**
     * Une méthode sur l'ensemble des articles, erreurs pondérées par le prix.
     *
     * @param wape          Σ |prévision − réel| × prix / Σ réel × prix, sur les mois contrôlés
     * @param biais         Σ (prévision − réel) × prix / Σ réel × prix : positif si la méthode surestime
     * @param ratioMoyenne  erreur de la méthode / erreur de la moyenne sur les mêmes mois (sous 1 : meilleure)
     * @param nbMieuxQueMoyenne articles pour lesquels la méthode fait mieux que la moyenne
     * @param nbRetenue     articles pour lesquels c'est la méthode retenue
     */
    public record BilanMethode(MethodePrevision methode, boolean disponible, int nbArticles, Double wape, Double biais,
                               Double ratioMoyenne, int nbMieuxQueMoyenne, int nbRetenue) {
    }

    /**
     * Un article : son historique mensuel, chaque méthode rejouée, et la méthode retenue.
     *
     * @param historique     consommation de chaque mois de {@link BilanPrevision#mois()}
     * @param gainSurMoyenne 1 − erreur de la méthode retenue / erreur de la moyenne ; 0 si la moyenne est retenue
     */
    public record PrevisionArticle(String code, String site, String designation, String classeAbc,
                                   String classeXyz, String unite, double prix, double valeurConsommation,
                                   List<Double> historique, MethodePrevision retenue, double gainSurMoyenne,
                                   List<ErreurMethode> methodes) {
    }

    /**
     * Une méthode rejouée sur un article.
     *
     * @param erreurMoyenne     erreur absolue moyenne par mois contrôlé, en unités
     * @param biais             erreur moyenne (prévision − réel), en unités
     * @param ratioMoyenne      erreur absolue / celle de la moyenne sur les mêmes mois ; nul si la moyenne ne se
     *                          trompe jamais
     * @param previsionsPassees prévision de chaque mois de l'historique faite avec les mois antérieurs ; nulle pour
     *                          les premiers mois
     * @param prochains         prévision des mois suivant la période
     */
    public record ErreurMethode(MethodePrevision methode, double erreurMoyenne, double biais, Double ratioMoyenne,
                                List<Double> previsionsPassees, List<Double> prochains) {
    }
}
