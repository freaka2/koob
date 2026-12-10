package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.commande.AjustementProposition;
import com.koob.domaine.modele.commande.LigneProposition;
import com.koob.domaine.modele.commande.OptionsProposition;
import com.koob.domaine.modele.commande.PropositionCommandes;
import com.koob.domaine.modele.commande.PropositionCommandes.TotalFournisseur;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.FormatNombre;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.MappingIntrouvableException;
import com.koob.domaine.modele.organisation.AffectationArticle;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.ProposerCommandes;
import com.koob.domaine.port.sortant.DepotCommandesOuvertes;
import com.koob.domaine.port.sortant.DepotMappings;
import com.koob.domaine.port.sortant.DepotOrganisation;
import com.koob.domaine.port.sortant.EntrepotCube;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Proposition de commandes : les articles dont la position de stock (stock physique + commandes ouvertes) est passée
 * sous le point de commande cible, avec une quantité en lots cibles entiers qui respecte le minimum de commande, le
 * multiple et, si l'écart est faible, la palette complète. La proposition s'exporte au format de l'ERP.
 */
public final class ServicePropositionCommandes implements ProposerCommandes {

    static final String SANS_FOURNISSEUR = "Fournisseur inconnu";
    private static final double EPSILON = 1e-9;
    /** Unités continues : les autres (pièces, cartons...) se commandent en quantités entières. */
    private static final Set<String> UNITES_CONTINUES =
            Set.of("KG", "G", "T", "TO", "L", "ML", "M", "M2", "M3", "CM", "MM", "KM", "H");

    private final AnalyserStocks analyse;
    private final EntrepotCube entrepot;
    private final DepotCommandesOuvertes commandes;
    private final DepotOrganisation organisation;
    private final DepotMappings mappings;

    public ServicePropositionCommandes(AnalyserStocks analyse, EntrepotCube entrepot, DepotCommandesOuvertes commandes,
                                       DepotOrganisation organisation, DepotMappings mappings) {
        this.analyse = analyse;
        this.entrepot = entrepot;
        this.commandes = commandes;
        this.organisation = organisation;
        this.mappings = mappings;
    }

    @Override
    public PropositionCommandes proposer(ParametresAnalyse parametres, OptionsProposition options) {
        OptionsProposition o = options == null ? OptionsProposition.parDefaut() : options;
        ResultatAnalyse r = analyse.analyser(parametres);
        LocalDate aujourdhui = r.synthese().au();
        JoursOuvres calendrier = JoursOuvres.de(parametres.calendrier());
        Map<CleArticle, Article> articles = new HashMap<>();
        entrepot.articles().forEach(a -> articles.put(a.cle(), a));
        Map<CleArticle, AffectationArticle> affectations = organisation.charger().parArticle();

        List<CommandeOuverte> ouvertes = o.commandesOuvertes() ? commandes.commandesOuvertes() : List.of();
        Map<CleArticle, double[]> enCommande = new HashMap<>();
        for (CommandeOuverte c : ouvertes) {
            double[] cumul = enCommande.computeIfAbsent(c.cleArticle(), k -> new double[2]);
            cumul[0] += c.quantite().doubleValue();
            cumul[1] += c.datePrevue().isBefore(aujourdhui) ? 1 : 0;
        }

        List<LigneProposition> lignes = new ArrayList<>();
        for (AnalyseArticle a : r.articles()) {
            CleArticle cle = new CleArticle(a.code(), a.site());
            AffectationArticle aff = affectations.get(cle);
            LigneProposition l = ligne(a, articles.get(cle), enCommande.getOrDefault(cle, new double[2]),
                    aff == null ? null : aff.approvisionneur(), aujourdhui, calendrier, o);
            if (l != null) {
                lignes.add(l);
            }
        }
        lignes.sort(Comparator.comparing((LigneProposition l) -> !l.urgente())
                .thenComparing(l -> l.fournisseur() == null ? "￿" : l.fournisseur())
                .thenComparing(LigneProposition::dateCommande)
                .thenComparing(LigneProposition::code).thenComparing(LigneProposition::site));
        return new PropositionCommandes(aujourdhui, o, !ouvertes.isEmpty(), lignes, totaux(lignes),
                (int) lignes.stream().filter(LigneProposition::urgente).count(),
                lignes.stream().mapToDouble(LigneProposition::valeur).sum());
    }

    /** La ligne de l'article s'il faut le commander dans l'horizon ; nulle sinon. */
    static LigneProposition ligne(AnalyseArticle a, Article article, double[] enCommande, String approvisionneur,
                                  LocalDate aujourdhui, JoursOuvres calendrier, OptionsProposition o) {
        double d = a.intermediaires().demandeJour();
        if (a.sansConsommation() || d <= EPSILON) {
            return null;
        }
        double stock = Math.max(0, a.stockFinal());
        double position = stock + enCommande[0];
        double r = a.pointCommande();
        double ss = a.cible().stockSecurite() == null ? 0 : a.cible().stockSecurite();
        double lot = a.cible().tailleLot() == null || a.cible().tailleLot() <= EPSILON
                ? Math.max(a.stockMaxCible() - ss, 1) : a.cible().tailleLot();
        LocalDate dateCommande;
        double besoin;
        if (position <= r + EPSILON) {
            dateCommande = aujourdhui;
            besoin = lot * (Math.floor((r - position) / lot + EPSILON) + 1);
        } else {
            double jours = (position - r) / d;
            if (jours > o.horizonJours() + EPSILON) {
                return null;
            }
            dateCommande = calendrier.plus(aujourdhui, (int) Math.floor(jours));
            besoin = lot;
        }
        Double minimum = article == null || article.minimumCommande() == null ? null
                : article.minimumCommande().doubleValue();
        Double multiple = article == null || article.multipleCommande() == null ? null
                : article.multipleCommande().doubleValue();
        Double parPalette = article == null || article.quantiteParPalette() == null ? null
                : article.quantiteParPalette().doubleValue();
        boolean entier = a.unite() == null || !UNITES_CONTINUES.contains(a.unite().toUpperCase(Locale.ROOT));
        List<String> contraintes = new ArrayList<>();
        double quantite = quantite(besoin, minimum, multiple, parPalette, o, entier, contraintes);
        LocalDate livraison = calendrier.plus(dateCommande, (int) Math.round(a.delaiOuvres()));
        String fournisseur = a.appro() == null ? null : a.appro().fournisseur();
        return new LigneProposition(a.code(), a.site(), a.designation(), a.famille(), a.unite(), a.segment(),
                fournisseur, approvisionneur, a.prix(), stock, enCommande[0], (int) enCommande[1], position, ss, r,
                a.stockMaxCible(), d, lot, minimum, multiple, parPalette, besoin, quantite,
                parPalette == null ? null : quantite / parPalette, quantite * a.prix(), dateCommande, livraison,
                position < ss - EPSILON || position <= EPSILON, contraintes);
    }

    /**
     * Applique les contraintes du fournisseur au besoin : minimum de commande, puis multiple supérieur, puis palette
     * complète si la compléter ajoute au plus la tolérance (et reste un multiple), enfin quantité entière pour les
     * unités qui se comptent, au millième supérieur pour les autres (kg, m, l...). Chaque contrainte qui change la
     * quantité est notée.
     */
    static double quantite(double besoin, Double minimum, Double multiple, Double parPalette, OptionsProposition o,
                           boolean entier, List<String> contraintes) {
        double q = besoin;
        if (minimum != null && q < minimum - EPSILON) {
            q = minimum;
            contraintes.add("minimum de commande " + nombre(minimum));
        }
        if (multiple != null) {
            double arrondi = Math.max(1, Math.ceil(q / multiple - EPSILON)) * multiple;
            if (Math.abs(arrondi - q) > EPSILON) {
                contraintes.add("multiple de " + nombre(multiple));
            }
            q = arrondi;
        }
        if (o.arrondirPalette() && parPalette != null) {
            double palettes = Math.ceil(q / parPalette - EPSILON);
            double complete = palettes * parPalette;
            boolean compatible = multiple == null || Math.abs(complete / multiple - Math.rint(complete / multiple)) < 1e-6;
            if (complete - q > EPSILON && complete - q <= o.tolerancePalette() * q + EPSILON && compatible) {
                contraintes.add("complété à " + nombre(palettes) + " palette(s)");
                q = complete;
            }
        }
        double pas = entier ? 1 : 0.001;
        return Math.ceil(q / pas - 1e-6) * pas;
    }

    private static List<TotalFournisseur> totaux(List<LigneProposition> lignes) {
        Map<String, List<LigneProposition>> parFournisseur = new LinkedHashMap<>();
        lignes.forEach(l -> parFournisseur.computeIfAbsent(l.fournisseur() == null ? SANS_FOURNISSEUR : l.fournisseur(),
                k -> new ArrayList<>()).add(l));
        return parFournisseur.entrySet().stream().map(e -> {
            List<LigneProposition> l = e.getValue();
            boolean palettesConnues = l.stream().allMatch(x -> x.palettes() != null);
            return new TotalFournisseur(e.getKey(), l.size(), (int) l.stream().filter(LigneProposition::urgente).count(),
                    l.stream().mapToDouble(LigneProposition::valeur).sum(),
                    palettesConnues ? l.stream().mapToDouble(LigneProposition::palettes).sum() : null);
        }).sorted(Comparator.comparingInt(TotalFournisseur::nbUrgentes).reversed()
                .thenComparing(Comparator.comparingDouble(TotalFournisseur::valeur).reversed())).toList();
    }

    @Override
    public ExportErp exporter(ParametresAnalyse parametres, OptionsProposition options, String idMapping,
                              List<AjustementProposition> ajustements) {
        Mapping mapping = mappings.obtenir(idMapping).orElseThrow(() -> new MappingIntrouvableException(idMapping));
        PropositionCommandes p = proposer(parametres, options);
        Map<CleArticle, Double> corrections = new HashMap<>();
        if (ajustements != null) {
            ajustements.forEach(a -> corrections.put(new CleArticle(a.code(), a.site()), a.quantite()));
        }
        FormatNombre format = mapping.formatNombre();
        String sep = CsvErp.SEPARATEUR;
        List<String> entetes = List.of(
                CsvErp.colonne(mapping, ChampCible.ARTICLE_CODE, "Article"),
                CsvErp.colonne(mapping, ChampCible.ARTICLE_SITE, "Site"),
                "Fournisseur",
                "Quantité",
                CsvErp.colonne(mapping, ChampCible.ARTICLE_UNITE, "Unité"),
                "Date de commande",
                "Date de livraison",
                CsvErp.colonne(mapping, ChampCible.ARTICLE_PRIX, "Prix unitaire"),
                "Valeur");
        StringBuilder csv = new StringBuilder(String.join(sep, entetes)).append(CsvErp.FIN_LIGNE);
        int n = 0;
        for (LigneProposition l : p.lignes()) {
            Double corrigee = corrections.get(new CleArticle(l.code(), l.site()));
            double q = corrigee == null ? l.quantite() : corrigee;
            if (q <= EPSILON) {
                continue;
            }
            n++;
            csv.append(CsvErp.cellule(l.code())).append(sep)
                    .append(CsvErp.cellule(l.site())).append(sep)
                    .append(CsvErp.cellule(l.fournisseur())).append(sep)
                    .append(CsvErp.nombre(q, format)).append(sep)
                    .append(CsvErp.cellule(l.unite())).append(sep)
                    .append(CsvErp.date(l.dateCommande(), mapping)).append(sep)
                    .append(CsvErp.date(l.dateLivraison(), mapping)).append(sep)
                    .append(CsvErp.nombre(l.prix(), format)).append(sep)
                    .append(CsvErp.nombre(q * l.prix(), format)).append(CsvErp.FIN_LIGNE);
        }
        if (n == 0) {
            throw new IllegalArgumentException("Aucune ligne à commander : rien à charger dans l'ERP");
        }
        return new ExportErp("koob-commandes-" + p.dateDonnees() + "-" + mapping.id() + ".csv", csv.toString());
    }

    private static String nombre(double v) {
        return Math.abs(v - Math.rint(v)) < 1e-6 ? String.format(Locale.FRANCE, "%,.0f", v)
                : String.format(Locale.FRANCE, "%,.2f", v);
    }
}
