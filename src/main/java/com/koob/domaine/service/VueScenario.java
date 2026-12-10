package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.scenario.Projection;
import com.koob.domaine.modele.scenario.Reseau;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Données telles que les verrait le réseau d'un scénario de schéma directeur :
 * <ol>
 *     <li>la consommation de chaque article est portée à l'horizon (le stock passé, lui, est inchangé :
 *     c'est la référence de comparaison) ;</li>
 *     <li>les articles des sites regroupés fusionnent sur le site d'accueil : stocks additionnés, flux
 *     additionnés jour par jour, si bien que les variations qui se compensent entre sites disparaissent
 *     et que les transferts entre sites regroupés s'annulent.</li>
 * </ol>
 */
final class VueScenario implements VueDonnees {

    private final Projection projection;
    private final Reseau reseau;
    private double consoHistorique;
    private double consoProjetee;

    VueScenario(Projection projection, Reseau reseau) {
        this.projection = projection;
        this.reseau = reseau;
    }

    /** Rapport entre demande projetée et demande observée, en valeur, sur tout le périmètre. */
    double facteurVolume() {
        return consoHistorique > 0 ? consoProjetee / consoHistorique : 1;
    }

    @Override
    public Donnees appliquer(List<Article> articles, Map<CleArticle, List<FluxJournalier>> flux) {
        Map<CleArticle, List<FluxJournalier>> projetes = new HashMap<>();
        for (Article a : articles) {
            double k = projection.facteur(a.site(), a.famille());
            List<FluxJournalier> origine = flux.getOrDefault(a.cle(), List.of());
            double prix = a.prixUnitaire().doubleValue();
            origine.forEach(f -> {
                consoHistorique += f.consommation() * prix;
                consoProjetee += f.consommation() * prix * k;
            });
            projetes.put(a.cle(), k == 1 ? origine : origine.stream()
                    .map(f -> new FluxJournalier(f.article(), f.date(), f.net(), f.consommation() * k, f.recu(),
                            f.nbReceptions(), f.nbSorties()))
                    .toList());
        }
        if (reseau.estVide()) {
            return new Donnees(articles, projetes);
        }

        Map<CleArticle, List<Article>> groupes = new LinkedHashMap<>();
        for (Article a : articles) {
            groupes.computeIfAbsent(new CleArticle(a.code(), reseau.siteFinal(a.site())), c -> new ArrayList<>()).add(a);
        }
        List<Article> fusionnes = new ArrayList<>();
        Map<CleArticle, List<FluxJournalier>> fluxFusionnes = new HashMap<>();
        groupes.forEach((cle, groupe) -> {
            fusionnes.add(fusionner(cle, groupe));
            fluxFusionnes.put(cle, groupe.size() == 1 ? renommer(cle, projetes.get(groupe.getFirst().cle()))
                    : additionner(cle, groupe.stream().map(a -> projetes.get(a.cle())).toList()));
        });
        return new Donnees(fusionnes, fluxFusionnes);
    }

    @Override
    public Map<CleArticle, String> magasins(Map<CleArticle, String> magasins) {
        if (reseau.estVide()) {
            return magasins;
        }
        Map<CleArticle, String> resultat = new HashMap<>();
        magasins.forEach((cle, magasin) -> {
            CleArticle finale = new CleArticle(cle.code(), reseau.siteFinal(cle.site()));
            // Le magasin du site d'accueil l'emporte sur celui des sites regroupés.
            if (finale.equals(cle) || !resultat.containsKey(finale)) {
                resultat.put(finale, magasin);
            }
        });
        return resultat;
    }

    /** L'article du site d'accueil donne ses paramètres ; à défaut (nouveau site), le premier du groupe. */
    private static Article fusionner(CleArticle cle, List<Article> groupe) {
        Article base = groupe.stream().filter(a -> a.site().equals(cle.site())).findFirst().orElse(groupe.getFirst());
        if (groupe.size() == 1) {
            return new Article(base.code(), cle.site(), base.designation(), base.unite(), base.famille(),
                    base.prixUnitaire(), base.stockActuel(), base.delaiJours(), base.stockSecurite(), base.tailleLot(),
                    base.quantiteParPalette(), base.volumeUnitaire(), base.minimumCommande(), base.multipleCommande());
        }
        BigDecimal stock = BigDecimal.ZERO;
        BigDecimal securite = null;
        for (Article a : groupe) {
            stock = stock == null || a.stockActuel() == null ? null : stock.add(a.stockActuel());
            if (a.stockSecurite() != null) {
                securite = securite == null ? a.stockSecurite() : securite.add(a.stockSecurite());
            }
        }
        BigDecimal qtePalette = groupe.stream().map(Article::quantiteParPalette).filter(q -> q != null).findFirst()
                .orElse(null);
        BigDecimal volume = groupe.stream().map(Article::volumeUnitaire).filter(v -> v != null).findFirst().orElse(null);
        return new Article(base.code(), cle.site(), base.designation(), base.unite(), base.famille(), base.prixUnitaire(),
                stock, base.delaiJours(), securite, base.tailleLot(), qtePalette, volume, base.minimumCommande(),
                base.multipleCommande());
    }

    private static List<FluxJournalier> renommer(CleArticle cle, List<FluxJournalier> flux) {
        return flux.stream().map(f -> new FluxJournalier(cle, f.date(), f.net(), f.consommation(), f.recu(),
                f.nbReceptions(), f.nbSorties())).toList();
    }

    private static List<FluxJournalier> additionner(CleArticle cle, List<List<FluxJournalier>> listes) {
        Map<LocalDate, double[]> parJour = new TreeMap<>();
        for (List<FluxJournalier> liste : listes) {
            for (FluxJournalier f : liste) {
                double[] t = parJour.computeIfAbsent(f.date(), d -> new double[5]);
                t[0] += f.net();
                t[1] += f.consommation();
                t[2] += f.recu();
                t[3] += f.nbReceptions();
                t[4] += f.nbSorties();
            }
        }
        List<FluxJournalier> resultat = new ArrayList<>(parJour.size());
        parJour.forEach((d, t) -> resultat.add(new FluxJournalier(cle, d, t[0], t[1], t[2], (int) t[3], (int) t[4])));
        return resultat;
    }
}
