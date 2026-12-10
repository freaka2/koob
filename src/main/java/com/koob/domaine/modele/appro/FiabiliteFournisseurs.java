package com.koob.domaine.modele.appro;

import com.koob.domaine.modele.analyse.ResultatAnalyse.AnalyseFournisseur;

import java.util.List;

/**
 * Délai réel d'approvisionnement comparé au délai prévu dans l'ERP, par fournisseur et par article, avec ce que
 * l'écart coûte en stock de sécurité et le délai à corriger dans l'ERP.
 *
 * @param receptionsChargees    faux si aucune réception de commande d'achat n'est chargée ; les listes sont vides
 * @param delaiReelPrisEnCompte l'analyse retient le délai réel (option « aléa fournisseur ») pour les articles qui ont
 *                              assez de livraisons ; sinon elle garde le délai de l'ERP
 * @param minLivraisons         livraisons nécessaires pour qu'un délai réel remplace celui de l'ERP
 * @param seuilEcartJours       écart (jours calendaires) au-delà duquel un délai ERP est à corriger
 * @param impactSecuriteValeur  somme, sur les articles dont le délai ERP est connu, de (stock de sécurité avec le
 *                              délai réel − avec le délai ERP) × prix
 */
public record FiabiliteFournisseurs(boolean receptionsChargees, boolean delaiReelPrisEnCompte, int minLivraisons,
                                    double seuilEcartJours, List<Fournisseur> fournisseurs,
                                    List<ArticleFournisseur> articles, int nbACorriger, double impactSecuriteValeur) {

    /**
     * Un fournisseur : sa fiabilité mesurée et ce qu'elle coûte.
     *
     * @param ecartMoyenJours délai réel − délai ERP, moyenne pondérée par les livraisons ; nul sans délai ERP
     */
    public record Fournisseur(AnalyseFournisseur mesure, Double ecartMoyenJours, int nbArticlesACorriger,
                              double impactSecuriteValeur) {
    }

    /**
     * Un article livré : délai prévu, délai réel et stock de sécurité qui en découle.
     *
     * @param securitePrevue  z × σ jour × √(délai ERP ouvré) : le stock de sécurité si le fournisseur tenait le délai
     *                        de l'ERP sans écart ; nul sans délai ERP
     * @param securiteReelle  z × √(délai réel ouvré × σ jour² + demande jour² × σ délai ouvré²)
     * @param impactValeur    (sécurité réelle − sécurité prévue) × prix ; nul sans délai ERP
     * @param delaiPropose    délai réel arrondi, à saisir dans l'ERP ; nul si l'écart est sous le seuil ou si les
     *                        livraisons sont trop peu nombreuses
     */
    public record ArticleFournisseur(String code, String site, String designation, String fournisseur, String unite,
                                     double prix, int nbLivraisons, Integer delaiErpJours, double delaiReelJours,
                                     double ecartTypeJours, Double tauxALHeure, Double retardMoyenJours,
                                     boolean prisEnCompte, Double securitePrevue, double securiteReelle,
                                     Double impactValeur, Integer delaiPropose) {
    }
}
