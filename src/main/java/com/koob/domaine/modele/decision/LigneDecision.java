package com.koob.domaine.modele.decision;

/**
 * Paramètres d'un article avant et après la décision, figés au moment où elle est proposée :
 * c'est la référence qui permet ensuite de mesurer ce qui a été réellement obtenu.
 *
 * @param stockMoyenAvant stock moyen (en quantité) sur la période analysée lors de la proposition
 * @param stockMoyenCible stock moyen attendu avec les paramètres cibles
 */
public record LigneDecision(String code, String site, String designation, String famille, String segment, double prix,
                            Double tailleLotAvant, Double securiteAvant,
                            Double tailleLotCible, double securiteCible, double pointCommande, double stockMaxCible,
                            double stockMoyenAvant, double stockMoyenCible, double surstockValeur,
                            double gainAnnuel, double tresorerieLiberee) {
}
