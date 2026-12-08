package com.koob.domaine.service;

import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.cube.CelluleCube;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.reseau.ArticleMutualise;
import com.koob.domaine.modele.reseau.DiagnosticReseau;
import com.koob.domaine.modele.reseau.Dimensionnement;
import com.koob.domaine.modele.reseau.ParametresSurface;
import com.koob.domaine.modele.reseau.IndicateursSite;
import com.koob.domaine.modele.reseau.Mutualisation;
import com.koob.domaine.port.entrant.AnalyserReseau;
import com.koob.domaine.port.sortant.EntrepotCube;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Diagnostic multi-sites et potentiel de mutualisation des stocks, à partir de l'analyse article par article. */
public final class ServiceReseau implements AnalyserReseau {

    private static final double EPSILON = 1e-9;

    private final ServiceAnalyse analyse;
    private final EntrepotCube entrepot;

    public ServiceReseau(ServiceAnalyse analyse, EntrepotCube entrepot) {
        this.analyse = analyse;
        this.entrepot = entrepot;
    }

    @Override
    public DiagnosticReseau diagnostiquer(ParametresAnalyse p) {
        ServiceAnalyse.Calcul calcul = analyse.calculer(p);
        Map<String, List<HistoriqueArticle>> parCode = new TreeMap<>();
        calcul.historiques().forEach(h -> parCode.computeIfAbsent(h.article.code(), c -> new ArrayList<>()).add(h));
        return new DiagnosticReseau(calcul.du(), calcul.au(), sites(calcul, parCode), mutualisation(calcul, parCode, p));
    }

    @Override
    public Dimensionnement dimensionner(ParametresAnalyse p, ParametresSurface surfaces) {
        return Dimensionneur.dimensionner(analyse.calculer(p), surfaces != null ? surfaces : ParametresSurface.parDefaut());
    }

    private List<IndicateursSite> sites(ServiceAnalyse.Calcul calcul, Map<String, List<HistoriqueArticle>> parCode) {
        Map<String, long[]> mouvements = new HashMap<>(); // site → {total, transferts}
        RequeteCube requete = new RequeteCube(List.of(Dimension.SITE, Dimension.TYPE_MOUVEMENT), Set.of(),
                calcul.du(), calcul.au(), false);
        for (CelluleCube c : entrepot.interroger(requete).cellules()) {
            long[] compte = mouvements.computeIfAbsent(c.coordonnees().get(Dimension.SITE), s -> new long[2]);
            compte[0] += c.nbMouvements();
            if (TypeMouvement.TRANSFERT.name().equals(c.coordonnees().get(Dimension.TYPE_MOUVEMENT))) {
                compte[1] += c.nbMouvements();
            }
        }

        Map<String, List<AnalyseArticle>> parSite = new TreeMap<>();
        calcul.historiques().forEach(h -> parSite.computeIfAbsent(h.article.site(), s -> new ArrayList<>())
                .add(calcul.analyses().get(h)));
        List<IndicateursSite> sites = new ArrayList<>();
        parSite.forEach((site, articles) -> {
            double stock = 0, moyen = 0, cible = 0, conso = 0, surstock = 0, dormant = 0, gain = 0;
            int partages = 0;
            for (AnalyseArticle a : articles) {
                stock += a.stockFinal() * a.prix();
                moyen += a.actuel().stockMoyen() * a.prix();
                cible += a.cible().stockMoyen() * a.prix();
                conso += a.valeurConsommationAnnuelle();
                surstock += a.gains().surstockValeur();
                gain += a.gains().gainAnnuel();
                if (a.gains().dormant()) {
                    dormant += a.stockFinal() * a.prix();
                }
                if (parCode.get(a.code()).size() > 1) {
                    partages++;
                }
            }
            long[] compte = mouvements.getOrDefault(site, new long[2]);
            sites.add(new IndicateursSite(site, articles.size(), partages, stock, moyen, cible, conso,
                    conso > EPSILON ? moyen / (conso / ServiceAnalyse.JOURS_OUVRES_AN) : null, surstock, dormant, gain,
                    compte[0], compte[0] == 0 ? 0 : (double) compte[1] / compte[0]));
        });
        return sites;
    }

    /**
     * Pour chaque référence consommée sur au moins deux sites : stock de sécurité et stock de cycle (quantité
     * économique) site par site, puis pour un stock unique servant la demande cumulée. La variabilité de la demande
     * cumulée est mesurée sur les séries réelles : les corrélations entre sites sont prises telles qu'elles sont.
     */
    private Mutualisation mutualisation(ServiceAnalyse.Calcul calcul, Map<String, List<HistoriqueArticle>> parCode,
                                        ParametresAnalyse p) {
        List<ArticleMutualise> articles = new ArrayList<>();
        double secDec = 0, secCent = 0, cycDec = 0, cycCent = 0;
        for (List<HistoriqueArticle> groupe : parCode.values()) {
            List<HistoriqueArticle> consommes = groupe.stream().filter(h -> !h.sansConsommation()).toList();
            if (consommes.size() < 2) {
                continue;
            }
            List<double[]> series = new ArrayList<>();
            double demandeTotale = 0, zMax = 0, delaiPondere = 0, prixPondere = 0;
            double securite = 0, securiteValeur = 0, cycleValeur = 0;
            int nbMailles = 0;
            for (HistoriqueArticle h : consommes) {
                double[] serie = h.consoParMaille(calcul.du(), calcul.au(), p.maille()).values().stream()
                        .mapToDouble(v -> Math.max(0, v)).toArray();
                series.add(serie);
                nbMailles = serie.length;
                double demandeAn = h.consoTotale / calcul.joursOuvres() * ServiceAnalyse.JOURS_OUVRES_AN;
                double z = LoiNormale.quantile(calcul.analyses().get(h).tauxService());
                double delai = delaiOuvres(h, p);
                double sec = z * ecartTypeJournalier(serie, calcul.joursOuvres()) * Math.sqrt(delai);
                securite += sec;
                securiteValeur += sec * h.prix;
                cycleValeur += quantiteEconomique(demandeAn, h.prix, p) / 2 * h.prix;
                demandeTotale += demandeAn;
                zMax = Math.max(zMax, z);
                delaiPondere += delai * demandeAn;
                prixPondere += h.prix * demandeAn;
            }
            double[] cumul = new double[nbMailles];
            series.forEach(s -> {
                for (int i = 0; i < cumul.length; i++) {
                    cumul[i] += s[i];
                }
            });
            double prix = prixPondere / demandeTotale;
            double secCentrale = zMax * ecartTypeJournalier(cumul, calcul.joursOuvres()) * Math.sqrt(delaiPondere / demandeTotale);
            double cycleCentral = quantiteEconomique(demandeTotale, prix, p) / 2 * prix;
            HistoriqueArticle premier = consommes.getFirst();
            double avant = securiteValeur + cycleValeur;
            double apres = secCentrale * prix + cycleCentral;
            articles.add(new ArticleMutualise(premier.article.code(), premier.article.designation(),
                    premier.article.famille(), consommes.stream().map(h -> h.article.site()).toList(), demandeTotale, prix,
                    correlationMoyenne(series), securite, secCentrale, avant, apres, avant - apres));
            secDec += securiteValeur;
            secCent += secCentrale * prix;
            cycDec += cycleValeur;
            cycCent += cycleCentral;
        }
        articles.sort(Comparator.comparingDouble(ArticleMutualise::gainValeur).reversed()
                .thenComparing(ArticleMutualise::code));
        double gain = secDec + cycDec - secCent - cycCent;
        return new Mutualisation(articles.size(), secDec, secCent, cycDec, cycCent, gain, gain * p.tauxPossession(), articles);
    }

    private static double delaiOuvres(HistoriqueArticle h, ParametresAnalyse p) {
        int delai = h.article.delaiJours() != null ? h.article.delaiJours() : p.delaiDefautJours();
        return delai * 5.0 / 7.0;
    }

    /** Écart-type de la demande par maille, ramené au jour ouvré comme dans l'analyse. */
    private static double ecartTypeJournalier(double[] serie, int joursOuvres) {
        int n = serie.length;
        if (n < 2) {
            return 0;
        }
        double moyenne = 0;
        for (double v : serie) {
            moyenne += v;
        }
        moyenne /= n;
        double carres = 0;
        for (double v : serie) {
            carres += (v - moyenne) * (v - moyenne);
        }
        return Math.sqrt(carres / (n - 1)) / Math.sqrt((double) joursOuvres / n);
    }

    private static double quantiteEconomique(double demandeAn, double prix, ParametresAnalyse p) {
        if (prix <= EPSILON || p.coutCommande() <= 0 || demandeAn <= EPSILON) {
            return 0;
        }
        return Math.sqrt(2 * demandeAn * p.coutCommande() / (p.tauxPossession() * prix));
    }

    /** Moyenne des corrélations de Pearson entre toutes les paires de sites ; nulle si aucune n'est calculable. */
    static Double correlationMoyenne(List<double[]> series) {
        double somme = 0;
        int paires = 0;
        for (int i = 0; i < series.size(); i++) {
            for (int j = i + 1; j < series.size(); j++) {
                Double r = correlation(series.get(i), series.get(j));
                if (r != null) {
                    somme += r;
                    paires++;
                }
            }
        }
        return paires == 0 ? null : somme / paires;
    }

    private static Double correlation(double[] a, double[] b) {
        int n = Math.min(a.length, b.length);
        if (n < 3) {
            return null;
        }
        double ma = 0, mb = 0;
        for (int i = 0; i < n; i++) {
            ma += a[i];
            mb += b[i];
        }
        ma /= n;
        mb /= n;
        double cov = 0, va = 0, vb = 0;
        for (int i = 0; i < n; i++) {
            cov += (a[i] - ma) * (b[i] - mb);
            va += (a[i] - ma) * (a[i] - ma);
            vb += (b[i] - mb) * (b[i] - mb);
        }
        return va < EPSILON || vb < EPSILON ? null : cov / Math.sqrt(va * vb);
    }
}
