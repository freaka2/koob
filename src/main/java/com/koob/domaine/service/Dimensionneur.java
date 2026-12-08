package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.Parametrage.Emplacement;
import com.koob.domaine.modele.reseau.Dimensionnement;
import com.koob.domaine.modele.reseau.Dimensionnement.SurfaceSite;
import com.koob.domaine.modele.reseau.ParametresSurface;
import com.koob.domaine.modele.reseau.ParametresSurface.BaseDimensionnement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Convertit le stock en positions palettes puis en m² au sol. En emplacements dédiés, chaque référence occupe
 * un nombre entier de positions en magasin ; en bord de ligne (étagères, bacs) on compte des équivalents palettes.
 */
final class Dimensionneur {

    private Dimensionneur() {
    }

    static Dimensionnement dimensionner(ServiceAnalyse.Calcul calcul, ParametresSurface p) {
        Map<String, double[]> parSite = new TreeMap<>();
        // 0 articles, 1 positions actuelles, 2 positions magasin cible, 3 positions bord de ligne cible,
        // 4 non dimensionnés, 5 valeur non dimensionnée
        for (HistoriqueArticle h : calcul.historiques()) {
            AnalyseArticle a = calcul.analyses().get(h);
            double[] s = parSite.computeIfAbsent(h.article.site(), x -> new double[6]);
            s[0]++;
            Double palettesParUnite = palettesParUnite(h.article, p);
            if (palettesParUnite == null) {
                s[4]++;
                s[5] += a.stockFinal() * a.prix();
                continue;
            }
            boolean dedie = p.base() == BaseDimensionnement.STOCK_MAX;
            double actuel = (dedie ? h.stockMaxPeriode : h.stockMoyen) * palettesParUnite;
            double cible = (dedie ? a.stockMaxCible() : a.cible().stockMoyen()) * palettesParUnite;
            s[1] += dedie ? Math.ceil(actuel - 1e-9) : actuel;
            if (a.emplacementCible() == Emplacement.BORD_DE_LIGNE) {
                s[3] += cible;
            } else {
                s[2] += dedie ? Math.ceil(cible - 1e-9) : cible;
            }
        }
        List<SurfaceSite> sites = new ArrayList<>();
        double[] t = new double[6];
        parSite.forEach((site, s) -> {
            sites.add(surface(site, s, p));
            for (int i = 0; i < t.length; i++) {
                t[i] += s[i];
            }
        });
        SurfaceSite total = surface(null, t, p);
        return new Dimensionnement(p, sites, total, (total.surfaceActuelle() - total.surfaceCible()) * p.coutM2An());
    }

    private static SurfaceSite surface(String site, double[] s, ParametresSurface p) {
        double sol = p.surfaceParPositionSol();
        return new SurfaceSite(site, (int) s[0], s[1], s[1] / p.niveauxMagasin() * sol,
                s[2], s[2] / p.niveauxMagasin() * sol, s[3], s[3] / p.niveauxBordDeLigne() * sol, (int) s[4], s[5]);
    }

    /** Fraction de palette occupée par une unité de base ; nulle si le conditionnement est inconnu. */
    static Double palettesParUnite(Article article, ParametresSurface p) {
        if (article.quantiteParPalette() != null) {
            return 1 / article.quantiteParPalette().doubleValue();
        }
        if (article.volumeUnitaire() != null) {
            return article.volumeUnitaire().doubleValue() / (p.volumePaletteLitres() * p.tauxRemplissage());
        }
        return null;
    }
}
