package com.koob.domaine.service;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.historique.EvolutionAnalyse;
import com.koob.domaine.modele.historique.EvolutionAnalyse.Changement;
import com.koob.domaine.modele.historique.PhotoArticles;
import com.koob.domaine.modele.historique.PhotoArticles.EtatArticle;
import com.koob.domaine.modele.historique.PointHistorique;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Compare l'état des articles de deux imports : changements de classe, dérives de consommation, nouveaux dormants,
 * articles apparus ou disparus.
 */
final class ComparaisonAnalyses {

    /** Variation de consommation annuelle au-delà de laquelle un article dérive. */
    static final double SEUIL_DERIVE = 0.30;
    /** En dessous de cette consommation annuelle (en euros, avant comme après), une dérive est négligeable. */
    static final double VALEUR_DERIVE_MINIMALE = 100;
    /** Lignes gardées par liste : au-delà, l'export complet suffit. */
    static final int MAX_LIGNES = 200;
    private static final double EPSILON = 1e-9;

    private ComparaisonAnalyses() {
    }

    static EvolutionAnalyse indisponible(PointHistorique avant, PointHistorique apres) {
        return new EvolutionAnalyse(false, avant, apres, Map.of(), Map.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), SEUIL_DERIVE, 0,
                EvolutionAnalyse.Compteurs.ZERO);
    }

    static EvolutionAnalyse comparer(PointHistorique pointAvant, PhotoArticles photoAvant, PointHistorique pointApres,
                                     PhotoArticles photoApres) {
        Map<CleArticle, EtatArticle> avant = parCle(photoAvant);
        Map<CleArticle, EtatArticle> apres = parCle(photoApres);
        Map<String, Map<String, Integer>> abc = new TreeMap<>();
        Map<String, Map<String, Integer>> xyz = new TreeMap<>();
        List<Changement> classes = new ArrayList<>(), derives = new ArrayList<>(), dormants = new ArrayList<>(),
                reveilles = new ArrayList<>(), apparus = new ArrayList<>(), disparus = new ArrayList<>();
        int communs = 0;
        for (Map.Entry<CleArticle, EtatArticle> e : apres.entrySet()) {
            EtatArticle n = e.getValue();
            EtatArticle a = avant.get(e.getKey());
            if (a == null) {
                apparus.add(changement(null, n));
                continue;
            }
            communs++;
            compter(abc, a.classeAbc(), n.classeAbc());
            compter(xyz, a.classeXyz(), n.classeXyz());
            Changement c = changement(a, n);
            if (!a.classeAbc().equals(n.classeAbc()) || !a.classeXyz().equals(n.classeXyz())) {
                classes.add(c);
            }
            boolean endormi = n.dormant() && !a.dormant() && a.consommationAnnuelle() > EPSILON;
            if (endormi) {
                dormants.add(c);
            } else if (derive(a, n)) {
                derives.add(c);
            }
            if (a.dormant() && n.consommationAnnuelle() > EPSILON) {
                reveilles.add(c);
            }
        }
        avant.forEach((cle, a) -> {
            if (!apres.containsKey(cle)) {
                disparus.add(changement(a, null));
            }
        });
        classes.sort(Comparator.comparingDouble((Changement c) -> -Math.max(c.avant().valeurConsommation(),
                c.apres().valeurConsommation())).thenComparing(Changement::code));
        derives.sort(Comparator.comparingDouble((Changement c) -> -Math.abs(c.apres().valeurConsommation()
                - c.avant().valeurConsommation())).thenComparing(Changement::code));
        dormants.sort(Comparator.comparingDouble((Changement c) -> -c.apres().valeurStock()).thenComparing(Changement::code));
        reveilles.sort(Comparator.comparingDouble((Changement c) -> -c.apres().valeurConsommation()).thenComparing(Changement::code));
        apparus.sort(Comparator.comparingDouble((Changement c) -> -c.apres().valeurConsommation()).thenComparing(Changement::code));
        disparus.sort(Comparator.comparingDouble((Changement c) -> -c.avant().valeurStock()).thenComparing(Changement::code));
        EvolutionAnalyse.Compteurs compteurs = new EvolutionAnalyse.Compteurs(classes.size(), derives.size(),
                dormants.size(), reveilles.size(), apparus.size(), disparus.size());
        return new EvolutionAnalyse(true, pointAvant, pointApres, abc, xyz, borner(classes), borner(derives),
                borner(dormants), borner(reveilles), borner(apparus), borner(disparus), SEUIL_DERIVE, communs,
                compteurs);
    }

    /** Consommation qui varie de plus du seuil, sur un article qui pèse quelque chose avant ou après. */
    static boolean derive(EtatArticle a, EtatArticle n) {
        if (Math.max(a.valeurConsommation(), n.valeurConsommation()) < VALEUR_DERIVE_MINIMALE) {
            return false;
        }
        if (a.consommationAnnuelle() <= EPSILON) {
            return false;   // pas de base : un réveil, pas une dérive
        }
        return Math.abs(n.consommationAnnuelle() / a.consommationAnnuelle() - 1) > SEUIL_DERIVE + EPSILON;
    }

    private static Changement changement(EtatArticle a, EtatArticle n) {
        EtatArticle ref = n != null ? n : a;
        Double variation = a == null || n == null || a.consommationAnnuelle() <= EPSILON ? null
                : n.consommationAnnuelle() / a.consommationAnnuelle() - 1;
        return new Changement(ref.code(), ref.site(), ref.designation(), ref.famille(), a, n, variation);
    }

    private static void compter(Map<String, Map<String, Integer>> transitions, String de, String vers) {
        transitions.computeIfAbsent(de, k -> new TreeMap<>()).merge(vers, 1, Integer::sum);
    }

    private static Map<CleArticle, EtatArticle> parCle(PhotoArticles photo) {
        Map<CleArticle, EtatArticle> m = new LinkedHashMap<>();
        photo.articles().forEach(a -> m.put(new CleArticle(a.code(), a.site()), a));
        return m;
    }

    private static List<Changement> borner(List<Changement> liste) {
        return liste.size() > MAX_LIGNES ? List.copyOf(liste.subList(0, MAX_LIGNES)) : List.copyOf(liste);
    }
}
