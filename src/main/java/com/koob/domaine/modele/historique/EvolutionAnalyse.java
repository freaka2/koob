package com.koob.domaine.modele.historique;

import java.util.List;
import java.util.Map;

/**
 * Ce qui a changé, article par article, entre deux analyses enregistrées.
 *
 * @param disponible        faux si l'un des deux imports n'a pas d'état article par article (import antérieur à cette
 *                          fonction, ou un seul import) ; les listes sont alors vides
 * @param transitionsAbc    classe avant → classe après → nombre d'articles présents dans les deux imports
 * @param transitionsXyz    idem pour l'axe XYZ
 * @param changementsClasse articles qui changent de classe ABC ou XYZ, les plus gros consommateurs d'abord
 * @param derives           articles dont la consommation annuelle varie de plus du seuil (hors nouveaux dormants),
 *                          les plus gros écarts en valeur d'abord
 * @param nouveauxDormants  articles consommés avant, sans aucune consommation maintenant, les plus gros stocks d'abord
 * @param reveilles         articles dormants avant, consommés maintenant
 * @param apparus           articles absents de l'import précédent
 * @param disparus          articles absents du dernier import
 * @param seuilDerive       variation de consommation au-delà de laquelle un article dérive (0,3 = ±30 %)
 * @param compteurs         taille complète de chaque liste ; les listes sont bornées aux plus importants
 */
public record EvolutionAnalyse(boolean disponible, PointHistorique avant, PointHistorique apres,
                               Map<String, Map<String, Integer>> transitionsAbc,
                               Map<String, Map<String, Integer>> transitionsXyz,
                               List<Changement> changementsClasse, List<Changement> derives,
                               List<Changement> nouveauxDormants, List<Changement> reveilles,
                               List<Changement> apparus, List<Changement> disparus, double seuilDerive,
                               int nbArticlesCommuns, Compteurs compteurs) {

    /** Nombre d'articles de chaque liste avant qu'elle soit bornée à l'affichage. */
    public record Compteurs(int nbChangementsClasse, int nbDerives, int nbNouveauxDormants, int nbReveilles,
                            int nbApparus, int nbDisparus) {
        public static final Compteurs ZERO = new Compteurs(0, 0, 0, 0, 0, 0);
    }

    /**
     * Un article dans les deux imports (l'un des deux côtés est nul pour un article apparu ou disparu).
     *
     * @param variationConsommation (après − avant) / avant ; nulle si l'article n'était pas consommé avant
     */
    public record Changement(String code, String site, String designation, String famille,
                             PhotoArticles.EtatArticle avant, PhotoArticles.EtatArticle apres,
                             Double variationConsommation) {
    }
}
