package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse.AnalyseFournisseur;
import com.koob.domaine.modele.appro.FiabiliteFournisseurs;
import com.koob.domaine.modele.appro.FiabiliteFournisseurs.ArticleFournisseur;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.FormatNombre;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.MappingIntrouvableException;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.MesurerFiabiliteFournisseurs;
import com.koob.domaine.port.sortant.DepotMappings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Fiabilité des fournisseurs : délai réel mesuré sur les réceptions face au délai prévu dans l'ERP, stock de sécurité
 * que l'écart impose, et délais à corriger dans l'ERP.
 */
public final class ServiceFiabiliteFournisseurs implements MesurerFiabiliteFournisseurs {

    /** Écart (jours calendaires) au-delà duquel le délai de l'ERP est à corriger ; le même que la fiche article. */
    static final double SEUIL_ECART_JOURS = 2;
    private static final double OUVRES = 5.0 / 7.0;

    private final AnalyserStocks analyse;
    private final DepotMappings mappings;

    public ServiceFiabiliteFournisseurs(AnalyserStocks analyse, DepotMappings mappings) {
        this.analyse = analyse;
        this.mappings = mappings;
    }

    @Override
    public FiabiliteFournisseurs fiabilite(ParametresAnalyse parametres) {
        ResultatAnalyse r = analyse.analyser(parametres);
        List<ArticleFournisseur> articles = r.articles().stream().filter(a -> a.appro() != null)
                .map(ServiceFiabiliteFournisseurs::article)
                .sorted(Comparator.comparing((ArticleFournisseur a) -> a.impactValeur() == null ? 0 : -a.impactValeur())
                        .thenComparing(a -> -Math.abs(ecart(a)))
                        .thenComparing(ArticleFournisseur::code).thenComparing(ArticleFournisseur::site))
                .toList();
        Map<String, List<ArticleFournisseur>> parFournisseur = articles.stream()
                .collect(Collectors.groupingBy(ArticleFournisseur::fournisseur));
        List<FiabiliteFournisseurs.Fournisseur> fournisseurs = new ArrayList<>();
        for (AnalyseFournisseur f : r.fournisseurs()) {
            List<ArticleFournisseur> siens = parFournisseur.getOrDefault(f.fournisseur(), List.of());
            fournisseurs.add(new FiabiliteFournisseurs.Fournisseur(f,
                    f.delaiErpJours() == null ? null : f.delaiObserveJours() - f.delaiErpJours(),
                    (int) siens.stream().filter(a -> a.delaiPropose() != null).count(), impact(siens)));
        }
        return new FiabiliteFournisseurs(!r.fournisseurs().isEmpty(), parametres.aleaFournisseur(),
                DelaisObserves.MIN_LIVRAISONS, SEUIL_ECART_JOURS, fournisseurs, articles,
                (int) articles.stream().filter(a -> a.delaiPropose() != null).count(), impact(articles));
    }

    static ArticleFournisseur article(AnalyseArticle a) {
        AnalyseArticle.Approvisionnement ap = a.appro();
        AnalyseArticle.Intermediaires i = a.intermediaires();
        double z = i.z(), sigmaJour = i.ecartTypeJour(), demande = i.demandeJour();
        double reelOuvre = ap.delaiObserveJours() * OUVRES, sigmaDelaiOuvre = ap.ecartTypeDelaiJours() * OUVRES;
        double securiteReelle = z * Math.sqrt(reelOuvre * sigmaJour * sigmaJour
                + Math.pow(demande * sigmaDelaiOuvre, 2));
        Integer erp = ap.delaiErpJours();
        Double securitePrevue = erp == null ? null : z * sigmaJour * Math.sqrt(erp * OUVRES);
        Double impact = securitePrevue == null ? null : (securiteReelle - securitePrevue) * a.prix();
        boolean aCorriger = ap.nbLivraisons() >= DelaisObserves.MIN_LIVRAISONS
                && (erp == null || Math.abs(ap.delaiObserveJours() - erp) >= SEUIL_ECART_JOURS);
        Integer propose = aCorriger ? Math.toIntExact(Math.round(ap.delaiObserveJours())) : null;
        return new ArticleFournisseur(a.code(), a.site(), a.designation(), ap.fournisseur(), a.unite(), a.prix(),
                ap.nbLivraisons(), erp, ap.delaiObserveJours(), ap.ecartTypeDelaiJours(), ap.tauxALHeure(),
                ap.retardMoyenJours(), ap.prisEnCompte(), securitePrevue, securiteReelle, impact,
                propose != null && propose.equals(erp) ? null : propose);
    }

    private static double ecart(ArticleFournisseur a) {
        return a.delaiErpJours() == null ? 0 : a.delaiReelJours() - a.delaiErpJours();
    }

    private static double impact(List<ArticleFournisseur> articles) {
        return articles.stream().mapToDouble(a -> a.impactValeur() == null ? 0 : a.impactValeur()).sum();
    }

    @Override
    public ExportErp exporterDelais(ParametresAnalyse parametres, String idMapping) {
        Mapping mapping = mappings.obtenir(idMapping).orElseThrow(() -> new MappingIntrouvableException(idMapping));
        List<ArticleFournisseur> corrections = fiabilite(parametres).articles().stream()
                .filter(a -> a.delaiPropose() != null)
                .sorted(Comparator.comparing(ArticleFournisseur::fournisseur).thenComparing(ArticleFournisseur::code)
                        .thenComparing(ArticleFournisseur::site))
                .toList();
        if (corrections.isEmpty()) {
            throw new IllegalArgumentException("Aucun délai à corriger : l'ERP est à jour des délais réels");
        }
        FormatNombre format = mapping.formatNombre();
        String s = CsvErp.SEPARATEUR;
        StringBuilder csv = new StringBuilder(String.join(s,
                CsvErp.colonne(mapping, ChampCible.ARTICLE_CODE, "Article"),
                CsvErp.colonne(mapping, ChampCible.ARTICLE_SITE, "Site"),
                CsvErp.colonne(mapping, ChampCible.ARTICLE_DELAI, "Délai d'appro (jours)"),
                "Délai actuel", "Fournisseur", "Livraisons", "Écart-type du délai (jours)"))
                .append(CsvErp.FIN_LIGNE);
        for (ArticleFournisseur a : corrections) {
            csv.append(CsvErp.cellule(a.code())).append(s)
                    .append(CsvErp.cellule(a.site())).append(s)
                    .append(a.delaiPropose()).append(s)
                    .append(a.delaiErpJours() == null ? "" : a.delaiErpJours().toString()).append(s)
                    .append(CsvErp.cellule(a.fournisseur())).append(s)
                    .append(a.nbLivraisons()).append(s)
                    .append(CsvErp.nombre(a.ecartTypeJours(), format)).append(CsvErp.FIN_LIGNE);
        }
        return new ExportErp("koob-delais-fournisseurs-" + mapping.id() + ".csv", csv.toString());
    }
}
