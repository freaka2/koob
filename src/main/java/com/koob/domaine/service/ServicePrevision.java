package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.Parametrage.MailleTemps;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.prevision.BilanPrevision;
import com.koob.domaine.modele.prevision.BilanPrevision.BilanMethode;
import com.koob.domaine.modele.prevision.BilanPrevision.ErreurMethode;
import com.koob.domaine.modele.prevision.BilanPrevision.PrevisionArticle;
import com.koob.domaine.modele.prevision.MethodePrevision;
import com.koob.domaine.port.entrant.PrevoirConsommation;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Prévision simple de la consommation mensuelle, avec contrôle a posteriori : chaque méthode prévoit chaque mois
 * passé à partir des seuls mois antérieurs, et son erreur est comparée à celle de la moyenne de l'historique.
 */
public final class ServicePrevision implements PrevoirConsommation {

    /** Mois d'historique avant la première prévision contrôlée. */
    static final int MIN_HISTORIQUE = 6;
    /** Mois contrôlés au minimum pour juger une méthode sur un article. */
    static final int MIN_MOIS_CONTROLES = 3;
    /** Fenêtre de la moyenne mobile. */
    static final int FENETRE = 3;
    /** Coefficient du lissage exponentiel. */
    static final double ALPHA = 0.3;
    /** Une méthode n'est retenue que si elle réduit l'erreur de la moyenne d'au moins 10 %. */
    static final double SEUIL_GAIN = 0.10;
    /** Mois de prévision après la période. */
    static final int HORIZON = 3;
    /** Un mois au bord de la période n'est gardé que s'il est couvert à 80 % au moins. */
    static final double COUVERTURE_MOIS = 0.8;
    static final int MAX_ARTICLES = 500;
    private static final double EPSILON = 1e-9;

    private final ServiceAnalyse analyse;

    public ServicePrevision(ServiceAnalyse analyse) {
        this.analyse = analyse;
    }

    @Override
    public BilanPrevision prevision(ParametresAnalyse parametres) {
        ServiceAnalyse.Calcul calcul = analyse.calculer(parametres);
        List<YearMonth> mois = moisComplets(calcul.du(), calcul.au());
        int n = mois.size();
        int[] calendrier = new int[n + HORIZON];
        for (int i = 0; i < n + HORIZON; i++) {
            calendrier[i] = (n == 0 ? YearMonth.from(calcul.au()).plusMonths(i + 1L) : mois.getFirst().plusMonths(i))
                    .getMonthValue();
        }
        List<PrevisionArticle> articles = new ArrayList<>();
        Map<MethodePrevision, double[]> cumuls = new EnumMap<>(MethodePrevision.class);
        for (MethodePrevision m : MethodePrevision.values()) {
            cumuls.put(m, new double[6]);   // Σ|e|·p, Σe·p, Σy·p, Σ|e_moyenne|·p, articles, mieux que la moyenne
        }
        int[] retenues = new int[MethodePrevision.values().length];
        if (n >= MIN_HISTORIQUE + MIN_MOIS_CONTROLES) {
            for (HistoriqueArticle h : calcul.historiques()) {
                if (h.sansConsommation()) {
                    continue;
                }
                Map<Object, Double> parMois = h.consoParMaille(calcul.du(), calcul.au(), MailleTemps.MOIS);
                double[] y = mois.stream().mapToDouble(m -> Math.max(0, parMois.getOrDefault(m, 0.0))).toArray();
                if (Arrays.stream(y).sum() <= EPSILON) {
                    continue;
                }
                AnalyseArticle a = calcul.analyses().get(h);
                PrevisionArticle p = article(a, y, calendrier, cumuls);
                retenues[p.retenue().ordinal()]++;
                articles.add(p);
            }
        }
        List<BilanMethode> methodes = new ArrayList<>();
        for (MethodePrevision m : MethodePrevision.values()) {
            double[] c = cumuls.get(m);
            boolean disponible = c[4] > 0;
            methodes.add(new BilanMethode(m, disponible, (int) c[4],
                    disponible && c[2] > EPSILON ? c[0] / c[2] : null, disponible && c[2] > EPSILON ? c[1] / c[2] : null,
                    disponible && c[3] > EPSILON ? c[0] / c[3] : null, (int) c[5], retenues[m.ordinal()]));
        }
        int evalues = articles.size();
        int mieux = (int) articles.stream().filter(p -> p.retenue() != MethodePrevision.MOYENNE).count();
        articles.sort(Comparator.comparingDouble((PrevisionArticle p) -> -p.valeurConsommation())
                .thenComparing(PrevisionArticle::code).thenComparing(PrevisionArticle::site));
        List<String> prevus = new ArrayList<>();
        YearMonth dernier = n == 0 ? YearMonth.from(calcul.au()) : mois.getLast();
        for (int h = 1; h <= HORIZON; h++) {
            prevus.add(dernier.plusMonths(h).toString());
        }
        return new BilanPrevision(calcul.du(), calcul.au(), mois.stream().map(YearMonth::toString).toList(), prevus,
                MIN_HISTORIQUE, ALPHA, SEUIL_GAIN, n >= 24 + MIN_MOIS_CONTROLES, methodes, evalues, mieux,
                List.copyOf(articles.subList(0, Math.min(MAX_ARTICLES, articles.size()))));
    }

    private static PrevisionArticle article(AnalyseArticle a, double[] y, int[] calendrier,
                                            Map<MethodePrevision, double[]> cumuls) {
        int n = y.length;
        double prix = a.prix();
        Double[] moyenne = rejouer(MethodePrevision.MOYENNE, y, calendrier);
        List<ErreurMethode> erreurs = new ArrayList<>();
        MethodePrevision retenue = MethodePrevision.MOYENNE;
        double meilleurRatio = 1 - SEUIL_GAIN;
        for (MethodePrevision m : MethodePrevision.values()) {
            Double[] passees = m == MethodePrevision.MOYENNE ? moyenne : rejouer(m, y, calendrier);
            double absolue = 0, signee = 0, absolueMoyenne = 0, reel = 0;
            int controles = 0;
            for (int t = 0; t < n; t++) {
                if (passees[t] == null) {
                    continue;
                }
                double e = passees[t] - y[t];
                absolue += Math.abs(e);
                signee += e;
                absolueMoyenne += Math.abs(moyenne[t] - y[t]);
                reel += y[t];
                controles++;
            }
            if (controles < MIN_MOIS_CONTROLES) {
                continue;
            }
            Double ratio = absolueMoyenne > EPSILON ? absolue / absolueMoyenne : null;
            double[] c = cumuls.get(m);
            c[0] += absolue * prix;
            c[1] += signee * prix;
            c[2] += reel * prix;
            c[3] += absolueMoyenne * prix;
            c[4]++;
            c[5] += ratio != null && ratio < 1 - EPSILON ? 1 : 0;
            double[] prochains = prevoir(m, y, calendrier, HORIZON);
            erreurs.add(new ErreurMethode(m, absolue / controles, signee / controles, ratio, Arrays.asList(passees),
                    prochains == null ? List.of() : Arrays.stream(prochains).boxed().toList()));
            if (m != MethodePrevision.MOYENNE && ratio != null && ratio <= meilleurRatio + EPSILON) {
                meilleurRatio = ratio;
                retenue = m;
            }
        }
        double gain = retenue == MethodePrevision.MOYENNE ? 0 : 1 - meilleurRatio;
        return new PrevisionArticle(a.code(), a.site(), a.designation(), a.classeAbc(), a.classeXyz(), a.unite(), prix,
                a.valeurConsommationAnnuelle(), Arrays.stream(y).boxed().toList(), retenue, gain, erreurs);
    }

    /** Prévision de chaque mois avec les seuls mois antérieurs ; nulle tant que l'historique ne suffit pas. */
    static Double[] rejouer(MethodePrevision m, double[] y, int[] calendrier) {
        Double[] passees = new Double[y.length];
        for (int t = MIN_HISTORIQUE; t < y.length; t++) {
            double[] f = prevoir(m, Arrays.copyOf(y, t), calendrier, 1);
            passees[t] = f == null ? null : f[0];
        }
        return passees;
    }

    /**
     * Prévision des {@code horizon} mois qui suivent {@code y}.
     *
     * @param calendrier mois de l'année (1 à 12) de chaque mois de {@code y}, puis des mois prévus
     * @return nul si la méthode demande plus d'historique
     */
    static double[] prevoir(MethodePrevision m, double[] y, int[] calendrier, int horizon) {
        int n = y.length;
        if (n == 0) {
            return null;
        }
        double[] f = new double[horizon];
        switch (m) {
            case MOYENNE -> Arrays.fill(f, Arrays.stream(y).average().orElse(0));
            case MOYENNE_MOBILE -> Arrays.fill(f, Arrays.stream(y, Math.max(0, n - FENETRE), n).average().orElse(0));
            case LISSAGE -> Arrays.fill(f, lisser(y));
            case LISSAGE_SAISONNIER -> {
                double[] indices = indicesSaisonniers(y, calendrier);
                if (indices == null) {
                    return null;
                }
                double[] desaisonnalise = new double[n];
                for (int i = 0; i < n; i++) {
                    double s = indices[calendrier[i] - 1];
                    desaisonnalise[i] = s > EPSILON ? y[i] / s : 0;
                }
                double niveau = lisser(desaisonnalise);
                for (int h = 0; h < horizon; h++) {
                    f[h] = niveau * indices[calendrier[n + h] - 1];
                }
            }
        }
        return f;
    }

    /** Lissage exponentiel simple, niveau de départ = moyenne des premiers mois. */
    static double lisser(double[] y) {
        double niveau = Arrays.stream(y, 0, Math.min(FENETRE, y.length)).average().orElse(0);
        for (int i = Math.min(FENETRE, y.length); i < y.length; i++) {
            niveau = ALPHA * y[i] + (1 - ALPHA) * niveau;
        }
        return niveau;
    }

    /**
     * Indice de chaque mois de l'année : moyenne de ce mois / moyenne générale, sur les dernières années complètes.
     *
     * @return nul avec moins de deux ans d'historique ou sans consommation
     */
    static double[] indicesSaisonniers(double[] y, int[] calendrier) {
        int annees = y.length / 12;
        if (annees < 2) {
            return null;
        }
        int debut = y.length - annees * 12;
        double[] somme = new double[12];
        double total = 0;
        for (int i = debut; i < y.length; i++) {
            somme[calendrier[i] - 1] += y[i];
            total += y[i];
        }
        double moyenne = total / (annees * 12);
        if (moyenne <= EPSILON) {
            return null;
        }
        double[] indices = new double[12];
        for (int k = 0; k < 12; k++) {
            indices[k] = somme[k] / annees / moyenne;
        }
        return indices;
    }

    /** Mois de la période, sans les mois de bord couverts à moins de 80 %. */
    static List<YearMonth> moisComplets(LocalDate du, LocalDate au) {
        List<YearMonth> mois = new ArrayList<>();
        for (YearMonth m = YearMonth.from(du); !m.isAfter(YearMonth.from(au)); m = m.plusMonths(1)) {
            LocalDate debut = m.atDay(1).isBefore(du) ? du : m.atDay(1);
            LocalDate fin = m.atEndOfMonth().isAfter(au) ? au : m.atEndOfMonth();
            double couverture = (fin.toEpochDay() - debut.toEpochDay() + 1) / (double) m.lengthOfMonth();
            if (couverture >= COUVERTURE_MOIS - EPSILON) {
                mois.add(m);
            }
        }
        return mois;
    }
}
