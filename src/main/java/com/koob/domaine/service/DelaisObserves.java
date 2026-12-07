package com.koob.domaine.service;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.ResultatAnalyse.AnalyseFournisseur;
import com.koob.domaine.modele.appro.ReceptionAchat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Délais réels d'approvisionnement, mesurés sur les réceptions de commandes d'achat. */
final class DelaisObserves {

    /** En dessous, la moyenne et surtout l'écart-type du délai sont trop incertains pour remplacer le délai ERP. */
    static final int MIN_LIVRAISONS = 3;

    private DelaisObserves() {
    }

    /**
     * Délai observé d'un article, toutes livraisons confondues.
     *
     * @param ecartType écart-type du délai (jours calendaires) ; nul avec une seule livraison
     */
    record Stats(String fournisseur, int n, double moyenne, double ecartType, Double tauxALHeure, Double retardMoyen) {
    }

    static Map<CleArticle, Stats> parArticle(List<ReceptionAchat> receptions) {
        Map<CleArticle, List<ReceptionAchat>> groupes = receptions.stream()
                .collect(Collectors.groupingBy(ReceptionAchat::cleArticle, LinkedHashMap::new, Collectors.toList()));
        Map<CleArticle, Stats> stats = new HashMap<>();
        groupes.forEach((cle, lignes) -> stats.put(cle, stats(lignes)));
        return stats;
    }

    private static Stats stats(List<ReceptionAchat> lignes) {
        int n = lignes.size();
        double moyenne = lignes.stream().mapToLong(ReceptionAchat::delaiJours).average().orElse(0);
        double carres = lignes.stream().mapToDouble(r -> Math.pow(r.delaiJours() - moyenne, 2)).sum();
        String principal = lignes.stream()
                .collect(Collectors.groupingBy(ReceptionAchat::fournisseur, Collectors.counting()))
                .entrySet().stream()
                .max(Map.Entry.<String, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
                .map(Map.Entry::getKey).orElseThrow();
        return new Stats(principal, n, moyenne, n > 1 ? Math.sqrt(carres / (n - 1)) : 0,
                tauxALHeure(lignes), retardMoyen(lignes));
    }

    private static Double tauxALHeure(List<ReceptionAchat> lignes) {
        List<Long> retards = lignes.stream().map(ReceptionAchat::retardJours).filter(r -> r != null).toList();
        return retards.isEmpty() ? null : retards.stream().filter(r -> r <= 0).count() / (double) retards.size();
    }

    private static Double retardMoyen(List<ReceptionAchat> lignes) {
        List<Long> retards = lignes.stream().map(ReceptionAchat::retardJours).filter(r -> r != null).toList();
        return retards.isEmpty() ? null : retards.stream().mapToLong(Long::longValue).average().orElse(0);
    }

    /**
     * Fiabilité par fournisseur, du moins ponctuel au plus ponctuel (puis du plus irrégulier au plus régulier).
     *
     * @param delaisErp délai ERP de chaque article, en jours calendaires (absent s'il n'est pas paramétré)
     */
    static List<AnalyseFournisseur> parFournisseur(List<ReceptionAchat> receptions, Map<CleArticle, Stats> parArticle,
                                                   Map<CleArticle, Integer> delaisErp, List<AnalyseArticle> analyses) {
        Map<String, List<ReceptionAchat>> groupes = receptions.stream()
                .collect(Collectors.groupingBy(ReceptionAchat::fournisseur, LinkedHashMap::new, Collectors.toList()));
        Map<String, Double> valeurAlea = new HashMap<>();
        for (AnalyseArticle a : analyses) {
            if (a.appro() != null) {
                valeurAlea.merge(a.appro().fournisseur(), a.appro().stockSecuriteAlea() * a.prix(), Double::sum);
            }
        }
        List<AnalyseFournisseur> resultat = new ArrayList<>();
        groupes.forEach((fournisseur, lignes) -> {
            int n = lignes.size();
            Set<CleArticle> articles = new HashSet<>();
            double sommeDelai = 0, carres = 0, sommeErp = 0;
            int nbErp = 0;
            for (ReceptionAchat r : lignes) {
                articles.add(r.cleArticle());
                sommeDelai += r.delaiJours();
                // Écart au délai habituel de l'article : la variabilité propre au fournisseur, pas l'écart entre articles
                carres += Math.pow(r.delaiJours() - parArticle.get(r.cleArticle()).moyenne(), 2);
                Integer erp = delaisErp.get(r.cleArticle());
                if (erp != null) {
                    sommeErp += erp;
                    nbErp++;
                }
            }
            resultat.add(new AnalyseFournisseur(fournisseur, n, articles.size(), sommeDelai / n,
                    nbErp == 0 ? null : sommeErp / nbErp, n > 1 ? Math.sqrt(carres / (n - 1)) : 0,
                    tauxALHeure(lignes), retardMoyen(lignes), valeurAlea.getOrDefault(fournisseur, 0.0)));
        });
        Function<AnalyseFournisseur, Double> ponctualite = f -> f.tauxALHeure() == null ? 2.0 : f.tauxALHeure();
        resultat.sort(Comparator.comparing(ponctualite)
                .thenComparing(Comparator.comparingDouble(AnalyseFournisseur::ecartTypeDelaiJours).reversed())
                .thenComparing(AnalyseFournisseur::fournisseur));
        return resultat;
    }
}
