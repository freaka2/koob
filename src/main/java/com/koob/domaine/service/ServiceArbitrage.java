package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.Parametrage.Seuil;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.arbitrage.ArbitrageService;
import com.koob.domaine.modele.arbitrage.ArbitrageService.CourbeArbitrage;
import com.koob.domaine.modele.arbitrage.ArbitrageService.PointArbitrage;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.ArbitrerServiceStock;

import java.util.ArrayList;
import java.util.List;

/**
 * Arbitrage entre taux de service et stock : pour chaque classe ABC, le stock de sécurité et le stock moyen qu'exige
 * chaque taux de service, le taux de remplissage attendu et le coût marginal d'un point de service. Les paramètres de
 * chaque article (écart-type de la demande sur le délai, taille de lot) sont ceux de l'analyse : seul le taux change.
 */
public final class ServiceArbitrage implements ArbitrerServiceStock {

    /** Taux essayés : resserrés vers le haut, où chaque point coûte le plus. */
    static final List<Double> TAUX = List.of(0.80, 0.85, 0.90, 0.92, 0.94, 0.95, 0.96, 0.97, 0.98, 0.99, 0.995, 0.999);
    static final String ENSEMBLE = "Ensemble";
    private static final double EPSILON = 1e-9;

    private final AnalyserStocks analyse;

    public ServiceArbitrage(AnalyserStocks analyse) {
        this.analyse = analyse;
    }

    @Override
    public ArbitrageService arbitrage(ParametresAnalyse parametres) {
        ResultatAnalyse r = analyse.analyser(parametres);
        List<AnalyseArticle> consommes = r.articles().stream().filter(a -> !a.sansConsommation()).toList();
        List<CourbeArbitrage> classes = new ArrayList<>();
        for (Seuil s : parametres.classesAbc()) {
            classes.add(courbe(s.classe(), consommes.stream().filter(a -> a.classeAbc().equals(s.classe())).toList(),
                    parametres.tauxPossession()));
        }
        return new ArbitrageService(TAUX, classes, courbe(ENSEMBLE, consommes, parametres.tauxPossession()),
                parametres.tauxPossession());
    }

    static CourbeArbitrage courbe(String classe, List<AnalyseArticle> articles, double tauxPossession) {
        List<PointArbitrage> points = new ArrayList<>();
        PointArbitrage precedent = null;
        for (double taux : TAUX) {
            PointArbitrage p = point(taux, articles, tauxPossession, precedent);
            points.add(p);
            precedent = p;
        }
        double conso = articles.stream().mapToDouble(AnalyseArticle::valeurConsommationAnnuelle).sum();
        double securite = articles.stream()
                .mapToDouble(a -> (a.cible().stockSecurite() == null ? 0 : a.cible().stockSecurite()) * a.prix()).sum();
        return new CourbeArbitrage(classe, articles.size(), conso,
                ServiceAnalyse.moyennePonderee(articles, a -> a.tauxService()), securite,
                ServiceAnalyse.moyennePonderee(articles, AnalyseArticle::tauxRemplissage), points);
    }

    static PointArbitrage point(double taux, List<AnalyseArticle> articles, double tauxPossession,
                                PointArbitrage precedent) {
        double z = LoiNormale.quantile(taux);
        double securite = 0, moyen = 0, remplissagePondere = 0, poids = 0, remplissageSimple = 0;
        for (AnalyseArticle a : articles) {
            double sigma = a.ecartTypeDelai();
            double lot = a.cible().tailleLot() == null ? 0 : a.cible().tailleLot();
            double ss = Math.max(0, z * sigma);
            securite += ss * a.prix();
            moyen += (ss + lot / 2) * a.prix();
            double beta = remplissage(z, sigma, lot);
            remplissagePondere += beta * a.valeurConsommationAnnuelle();
            poids += a.valeurConsommationAnnuelle();
            remplissageSimple += beta;
        }
        Double remplissage = articles.isEmpty() ? null
                : poids > EPSILON ? remplissagePondere / poids : remplissageSimple / articles.size();
        Double marginal = precedent == null ? null
                : (securite - precedent.valeurSecurite()) / ((taux - precedent.taux()) * 100);
        return new PointArbitrage(taux, z, securite, moyen, moyen * tauxPossession, remplissage, marginal);
    }

    /** β = 1 − σ_délai × G(z) / lot, entre 0 et 1 ; 1 sans variabilité. */
    static double remplissage(double z, double sigma, double lot) {
        if (sigma <= EPSILON) {
            return 1;
        }
        if (lot <= EPSILON) {
            return 0;
        }
        return Math.clamp(1 - sigma * LoiNormale.perte(z) / lot, 0.0, 1.0);
    }
}
