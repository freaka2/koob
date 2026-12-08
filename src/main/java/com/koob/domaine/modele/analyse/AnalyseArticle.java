package com.koob.domaine.modele.analyse;

import com.koob.domaine.modele.analyse.Parametrage.Emplacement;
import com.koob.domaine.modele.analyse.Parametrage.MethodeLot;

/**
 * Résultat de l'analyse pour un article : classement, paramètres actuels, paramètres cibles et gains.
 *
 * @param partValeurCumulee   part cumulée du critère ABC jusqu'à cet article inclus (courbe de Pareto), en %
 * @param coefficientVariation écart-type / moyenne de la demande par maille ; nul si pas de consommation
 * @param stockFinal          stock en fin de période (relevé dans l'ERP, ou reconstitué)
 * @param stockEstime         vrai si le stock a été reconstitué faute de stock actuel dans l'extraction
 * @param cible               paramètres cibles ; le stock moyen et le coût de possession sont ceux de la simulation
 * @param intermediaires      grandeurs intermédiaires du calcul, pour le vérifier à la main
 * @param simulation          politique cible rejouée jour par jour sur la consommation réelle de la période
 * @param demandeIrreguliere  demande intermittente (ADI &gt; 1,32) ou erratique (CV &gt; 1) : l'hypothèse de loi normale
 *                            du stock de sécurité est fragile
 */
public record AnalyseArticle(String code, String site, String designation, String famille, String unite, double prix,
                             String classeAbc, String classeXyz, String segment, double partValeurCumulee,
                             double consommationAnnuelle, double valeurConsommationAnnuelle,
                             Double coefficientVariation, int nbSorties, boolean sansConsommation,
                             double stockFinal, boolean stockEstime, String magasinActuel,
                             Parametres actuel, String sourceLotActuel, String sourceSecuriteActuelle,
                             Parametres cible, String politique, MethodeLot methode, double tauxService,
                             Emplacement emplacementCible, double pointCommande, double stockMaxCible,
                             Intermediaires intermediaires, Simulation simulation, boolean demandeIrreguliere,
                             Gains gains) {

    /** Au-delà, la demande est intermittente (Syntetos et Boylan) : la loi normale la décrit mal. */
    public static final double ADI_INTERMITTENT = 1.32;
    /** Au-delà, la demande est trop dispersée pour que la loi normale soit une bonne approximation. */
    public static final double CV_ERRATIQUE = 1.0;

    /**
     * Les valeurs qui entrent dans les formules de la cible, telles qu'utilisées (avant arrondi).
     *
     * @param joursOuvres          jours ouvrés de la période analysée
     * @param demandeJour          consommation de la période / jours ouvrés
     * @param nbMailles            nombre de mois (ou semaines) de la période
     * @param ecartTypeMaille      écart-type de la consommation par maille (mailles vides comprises)
     * @param ecartTypeJour        écart-type ramené au jour ouvré : σ maille / √(jours ouvrés par maille)
     * @param delaiJours           délai d'appro en jours calendaires (article, sinon délai par défaut)
     * @param delaiParDefaut       vrai si le délai de l'article est absent de l'extraction
     * @param delaiOuvres          délai en jours ouvrés : délai × 5 / 7
     * @param z                    quantile de la loi normale pour le taux de service visé
     * @param quantiteEconomique   quantité de Wilson ; nulle sans prix ou sans coût de commande
     * @param securiteBrute        z × σ jour × √délai ouvré, avant arrondi
     * @param lotBrut              taille de lot avant plancher économique et arrondi
     * @param intervalleMoyenDemande ADI : mailles / mailles avec consommation
     */
    public record Intermediaires(int joursOuvres, double demandeJour, int nbMailles, double ecartTypeMaille,
                                 double ecartTypeJour, int delaiJours, boolean delaiParDefaut, double delaiOuvres,
                                 double z, Double quantiteEconomique, double securiteBrute, double lotBrut,
                                 Double intervalleMoyenDemande) {
    }

    /**
     * Ce qu'aurait donné la politique cible sur la consommation réelle de la période : commande d'un lot dès que
     * la position (stock + commandes en cours) atteint le point de commande, livraison après le délai,
     * départ au stock moyen théorique, demande non servie perdue.
     *
     * @param stockMoyenTheorique sécurité + lot / 2
     * @param stockMoyen          stock moyen simulé, jour calendaire par jour calendaire
     * @param tauxRemplissage     part de la consommation servie sur stock (taux de service β) ; nul sans consommation
     * @param joursRupture        jours où la consommation n'a pas pu être servie entièrement
     * @param nbCommandes         commandes passées pendant la simulation
     */
    public record Simulation(double stockMoyenTheorique, double stockMoyen, Double tauxRemplissage, int joursRupture,
                             int nbCommandes) {
    }

    /** Vrai si l'hypothèse de demande normale est fragile (demande intermittente ou erratique). */
    public static boolean irreguliere(Double intervalleMoyenDemande, Double coefficientVariation) {
        return (intervalleMoyenDemande != null && intervalleMoyenDemande > ADI_INTERMITTENT)
                || (coefficientVariation != null && coefficientVariation > CV_ERRATIQUE);
    }

    /**
     * Paramètres de gestion d'un article, actuels ou cibles.
     *
     * @param tailleLot       quantité par réception ; nulle si inconnue
     * @param frequenceAn     réceptions (ou commandes) par an
     * @param stockSecurite   stock de sécurité ; nul si inconnu
     * @param stockMoyen      stock moyen en quantité
     * @param couvertureJours stock moyen / consommation journalière, en jours ouvrés ; nulle sans consommation
     * @param coutPossession  coût annuel de possession du stock moyen, en euros
     * @param coutPassation   coût annuel des commandes, en euros
     */
    public record Parametres(Double tailleLot, double frequenceAn, Double stockSecurite, double stockMoyen,
                             Double couvertureJours, double coutPossession, double coutPassation) {

        public double coutTotal() {
            return coutPossession + coutPassation;
        }
    }

    /**
     * Gains attendus en passant aux paramètres cibles.
     *
     * @param surstockQuantite    stock final au-delà du stock maximal cible (sécurité + lot)
     * @param surstockValeur      valeur de ce surstock, immobilisée sans nécessité
     * @param economieSurstockAn  coût annuel de possession évité en résorbant le surstock
     * @param economiePossession  baisse du coût de possession du stock moyen, réel → simulé (négative si la cible stocke plus)
     * @param economiePassation   baisse du coût des commandes (négative si la cible commande plus souvent)
     * @param gainAnnuel          économie annuelle totale (possession + passation)
     * @param tresorerieLiberee   baisse de la valeur du stock moyen, réel → simulé, ponctuelle
     * @param dormant             stock sans aucune consommation sur la période
     */
    public record Gains(double surstockQuantite, double surstockValeur, double economieSurstockAn,
                        double economiePossession, double economiePassation, double gainAnnuel,
                        double tresorerieLiberee, boolean dormant) {

        /** Seuils de matérialité : en dessous, changer le paramétrage ne vaut pas l'effort. */
        public static final double SURSTOCK_SIGNIFICATIF = 500;
        public static final double GAIN_SIGNIFICATIF = 100;

        public boolean aModifier() {
            return surstockValeur >= SURSTOCK_SIGNIFICATIF || gainAnnuel >= GAIN_SIGNIFICATIF;
        }
    }
}
