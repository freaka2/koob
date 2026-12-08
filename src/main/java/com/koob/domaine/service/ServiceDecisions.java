package com.koob.domaine.service;

import com.koob.domaine.modele.CelluleCsv;
import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.decision.ChangementStatut;
import com.koob.domaine.modele.decision.Decision;
import com.koob.domaine.modele.decision.DemandeDecision;
import com.koob.domaine.modele.decision.DemandeDecision.Perimetre;
import com.koob.domaine.modele.decision.Evenement;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.modele.decision.Impact;
import com.koob.domaine.modele.decision.LigneDecision;
import com.koob.domaine.modele.decision.MesureDecision;
import com.koob.domaine.modele.decision.StatutDecision;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.FormatNombre;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.MappingIntrouvableException;
import com.koob.domaine.modele.mapping.SourceChamp;
import com.koob.domaine.modele.scenario.Scenario;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.PiloterDecisions;
import com.koob.domaine.port.sortant.DepotDecisions;
import com.koob.domaine.port.sortant.DepotMappings;
import com.koob.domaine.port.sortant.DepotScenarios;
import com.koob.domaine.port.sortant.EntrepotCube;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Journal des décisions : fige les cibles d'une analyse, suit leur validation et leur application,
 * produit le fichier de chargement ERP et mesure, sur les extractions suivantes, ce qui a été obtenu.
 */
public final class ServiceDecisions implements PiloterDecisions {

    /** Écart toléré entre le paramètre trouvé dans l'ERP et la cible pour la juger appliquée. */
    static final double TOLERANCE_CONFORMITE = 0.10;
    /** En dessous, la mesure reflète surtout le hasard des réceptions. */
    static final int JOURS_MESURE_SIGNIFICATIFS = 30;

    private final DepotDecisions depot;
    private final DepotScenarios scenarios;
    private final DepotMappings mappings;
    private final AnalyserStocks analyse;
    private final EntrepotCube entrepot;
    private final Clock horloge;

    public ServiceDecisions(DepotDecisions depot, DepotScenarios scenarios, DepotMappings mappings,
                            AnalyserStocks analyse, EntrepotCube entrepot, Clock horloge) {
        this.depot = depot;
        this.scenarios = scenarios;
        this.mappings = mappings;
        this.analyse = analyse;
        this.entrepot = entrepot;
        this.horloge = horloge;
    }

    @Override
    public List<Decision> lister() {
        return depot.lister().stream()
                .sorted(Comparator.comparing(Decision::creeLe, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Override
    public Decision obtenir(String id) {
        return depot.obtenir(Identifiants.exiger(id, "décision"))
                .orElseThrow(() -> new IllegalArgumentException("Décision introuvable : " + id));
    }

    @Override
    public Decision proposer(DemandeDecision demande) {
        if (demande.titre() == null || demande.titre().isBlank()) {
            throw new IllegalArgumentException("Donnez un titre à la décision");
        }
        Scenario scenario = demande.scenarioId() == null || demande.scenarioId().isBlank() ? null
                : scenarios.obtenir(Identifiants.exiger(demande.scenarioId(), "scénario"))
                .orElseThrow(() -> new IllegalArgumentException("Scénario introuvable : " + demande.scenarioId()));
        ParametresAnalyse parametres = scenario != null ? scenario.parametres()
                : demande.parametres() != null ? demande.parametres() : analyse.parametresParDefaut();
        ResultatAnalyse resultat = analyse.analyser(parametres);
        List<AnalyseArticle> retenus = selectionner(resultat.articles(),
                demande.perimetre() == null ? Perimetre.tout() : demande.perimetre());
        if (retenus.isEmpty()) {
            throw new IllegalArgumentException("Aucune référence à modifier dans ce périmètre");
        }
        List<LigneDecision> lignes = retenus.stream().map(ServiceDecisions::ligne).toList();
        Instant maintenant = horloge.instant();
        Decision decision = new Decision(Identifiants.nouveau(demande.titre(), maintenant), demande.titre(),
                demande.processus(), StatutDecision.PROPOSEE, texte(demande.auteur()), texte(demande.hypotheses()),
                scenario == null ? null : scenario.id(), scenario == null ? null : scenario.libelle(),
                resultat.parametres(), resultat.synthese().du(), resultat.synthese().au(), lignes, Impact.de(lignes),
                null, List.of(new Evenement(maintenant, StatutDecision.PROPOSEE, texte(demande.auteur()), null)),
                maintenant);
        depot.enregistrer(decision);
        return decision;
    }

    private static List<AnalyseArticle> selectionner(List<AnalyseArticle> articles, Perimetre p) {
        if (!p.articles().isEmpty()) {
            Map<CleArticle, AnalyseArticle> parCle = articles.stream()
                    .collect(Collectors.toMap(a -> new CleArticle(a.code(), a.site()), Function.identity()));
            List<AnalyseArticle> choisis = new ArrayList<>();
            for (CleArticle cle : new LinkedHashSet<>(p.articles())) {
                AnalyseArticle a = parCle.get(cle);
                if (a == null) {
                    throw new IllegalArgumentException("Article inconnu : " + cle.code() + " (site " + cle.site() + ")");
                }
                choisis.add(a);
            }
            return choisis;
        }
        // L'analyse est déjà triée par surstock puis gain décroissants : les plus rentables d'abord.
        return articles.stream()
                .filter(a -> p.dormantsSeulement() ? a.gains().dormant() : a.gains().aModifier())
                .filter(a -> p.segment() == null || p.segment().equals(a.segment()))
                .filter(a -> p.famille() == null || p.famille().equals(a.famille()))
                .filter(a -> p.site() == null || p.site().equals(a.site()))
                .limit(p.limite() == null ? Long.MAX_VALUE : p.limite())
                .toList();
    }

    private static LigneDecision ligne(AnalyseArticle a) {
        return new LigneDecision(a.code(), a.site(), a.designation(), a.famille(), a.segment(), a.prix(),
                a.actuel().tailleLot(), a.actuel().stockSecurite(),
                a.cible().tailleLot(), a.cible().stockSecurite() == null ? 0 : a.cible().stockSecurite(),
                a.pointCommande(), a.stockMaxCible(), a.actuel().stockMoyen(), a.cible().stockMoyen(),
                a.gains().surstockValeur(), a.gains().gainAnnuel(), a.gains().tresorerieLiberee());
    }

    @Override
    public Decision changerStatut(String id, ChangementStatut changement) {
        Decision decision = obtenir(id);
        StatutDecision cible = changement.statut();
        if (cible == null) {
            throw new IllegalArgumentException("Nouveau statut manquant");
        }
        if (!decision.statut().suivants().contains(cible)) {
            throw new IllegalArgumentException("Une décision « " + decision.statut().name().toLowerCase()
                    + " » ne peut pas passer à « " + cible.name().toLowerCase() + " »");
        }
        LocalDate application = decision.dateApplication();
        if (cible == StatutDecision.APPLIQUEE) {
            application = changement.dateApplication() != null ? changement.dateApplication()
                    : LocalDate.ofInstant(horloge.instant(), horloge.getZone());
        } else if (cible == StatutDecision.PROPOSEE) {
            application = null;
        }
        Decision modifiee = decision.avecStatut(cible, application,
                new Evenement(horloge.instant(), cible, texte(changement.auteur()), texte(changement.commentaire())));
        depot.enregistrer(modifiee);
        return modifiee;
    }

    @Override
    public void supprimer(String id) {
        depot.supprimer(Identifiants.exiger(id, "décision"));
    }

    @Override
    public MesureDecision mesurer(String id) {
        Decision decision = obtenir(id);
        Map<CleArticle, Article> erp = new HashMap<>();
        entrepot.articles().forEach(a -> erp.put(a.cle(), a));

        String avertissement = null;
        Map<CleArticle, AnalyseArticle> apres = Map.of();
        LocalDate du = decision.dateApplication();
        LocalDate au = null;
        EtatEntrepot etat = entrepot.etat();
        if (du == null) {
            avertissement = "La décision n'est pas encore appliquée : seule la conformité du paramétrage ERP est vérifiée.";
        } else if (etat.derniereDate() == null || etat.derniereDate().isBefore(du)) {
            avertissement = "Aucun mouvement depuis le " + du + " dans les données chargées : importez une extraction plus récente.";
        } else {
            if (etat.premiereDate() != null && etat.premiereDate().isAfter(du)) {
                du = etat.premiereDate();
            }
            au = etat.derniereDate();
            try {
                // Sans périmètre fournisseurs : un article dont le fournisseur principal a changé reste mesuré.
                apres = analyse.analyser(decision.parametres().sansPerimetre().avecPeriode(du, au)).articles().stream()
                        .collect(Collectors.toMap(a -> new CleArticle(a.code(), a.site()), Function.identity()));
            } catch (IllegalArgumentException e) {
                avertissement = "Mesure impossible sur la période du " + du + " au " + au + " : " + e.getMessage();
            }
            if (avertissement == null && ChronoUnit.DAYS.between(du, au) + 1 < JOURS_MESURE_SIGNIFICATIFS) {
                avertissement = "Moins d'un mois de recul depuis l'application : la mesure reste à confirmer.";
            }
            if (avertissement == null && decision.periodeAu() != null && !du.isAfter(decision.periodeAu())) {
                avertissement = "La période mesurée recouvre celle de l'analyse d'origine (jusqu'au " + decision.periodeAu()
                        + ") : une partie du stock mesuré date d'avant la décision.";
            }
        }

        List<MesureDecision.Ligne> lignes = new ArrayList<>();
        int conformes = 0, verifiables = 0;
        double avant = 0, mesure = 0, cible = 0, attendue = 0;
        for (LigneDecision l : decision.lignes()) {
            CleArticle cle = new CleArticle(l.code(), l.site());
            Article article = erp.get(cle);
            Double lotErp = article == null || article.tailleLot() == null ? null : article.tailleLot().doubleValue();
            Double securiteErp = article == null || article.stockSecurite() == null ? null : article.stockSecurite().doubleValue();
            Boolean conforme = conformite(lotErp, l.tailleLotCible(), securiteErp, l.securiteCible());
            if (conforme != null) {
                verifiables++;
                if (conforme) {
                    conformes++;
                }
            }
            AnalyseArticle a = apres.get(cle);
            Double stockApres = a == null ? null : a.actuel().stockMoyen();
            double ecart = 0;
            if (stockApres != null) {
                // Prix figé à la décision : on mesure l'effet du paramétrage, pas celui d'une revalorisation.
                avant += l.stockMoyenAvant() * l.prix();
                mesure += stockApres * l.prix();
                cible += l.stockMoyenCible() * l.prix();
                attendue += l.tresorerieLiberee();
                ecart = (l.stockMoyenAvant() - stockApres) * l.prix();
            }
            lignes.add(new MesureDecision.Ligne(l.code(), l.site(), conforme, lotErp, securiteErp, l.tailleLotCible(),
                    l.securiteCible(), l.stockMoyenAvant(), stockApres, l.stockMoyenCible(), ecart));
        }
        double realisee = avant - mesure;
        int jours = du != null && au != null ? (int) ChronoUnit.DAYS.between(du, au) + 1 : 0;
        return new MesureDecision(decision.id(), au == null ? decision.dateApplication() : du, au, jours,
                decision.lignes().size(), conformes, verifiables, avant, mesure, cible, realisee, attendue,
                attendue > 0 ? realisee / attendue : null, lignes, avertissement);
    }

    /** Vrai si chaque paramètre connu de l'ERP est à la cible ; nul si aucun n'est connu. */
    static Boolean conformite(Double lotErp, Double lotCible, Double securiteErp, double securiteCible) {
        Boolean resultat = null;
        if (lotErp != null && lotCible != null) {
            resultat = proche(lotErp, lotCible);
        }
        if (securiteErp != null) {
            boolean ok = proche(securiteErp, securiteCible);
            resultat = resultat == null ? ok : resultat && ok;
        }
        return resultat;
    }

    private static boolean proche(double erp, double cible) {
        return Math.abs(erp - cible) <= Math.max(1, Math.abs(cible) * TOLERANCE_CONFORMITE);
    }

    @Override
    public ExportErp exporter(String id, String idMapping) {
        Decision decision = obtenir(id);
        if (decision.statut() == StatutDecision.ABANDONNEE) {
            throw new IllegalArgumentException("Cette décision est abandonnée : rien à charger dans l'ERP");
        }
        Mapping mapping = mappings.obtenir(idMapping).orElseThrow(() -> new MappingIntrouvableException(idMapping));
        FormatNombre format = mapping.formatNombre();
        String separateur = ";";
        List<String> entetes = List.of(
                colonne(mapping, ChampCible.ARTICLE_CODE, "Article"),
                colonne(mapping, ChampCible.ARTICLE_SITE, "Site"),
                colonne(mapping, ChampCible.ARTICLE_STOCK_SECURITE, "Stock de sécurité"),
                colonne(mapping, ChampCible.ARTICLE_TAILLE_LOT, "Taille de lot"),
                "Point de commande", "Stock maximum");
        StringBuilder csv = new StringBuilder(String.join(separateur, entetes)).append("\r\n");
        for (LigneDecision l : decision.lignes()) {
            csv.append(cellule(l.code())).append(separateur)
                    .append(cellule(l.site())).append(separateur)
                    .append(nombre(l.securiteCible(), format)).append(separateur)
                    .append(l.tailleLotCible() == null ? "" : nombre(l.tailleLotCible(), format)).append(separateur)
                    .append(nombre(l.pointCommande(), format)).append(separateur)
                    .append(nombre(l.stockMaxCible(), format)).append("\r\n");
        }
        return new ExportErp("koob-" + decision.id() + "-" + mapping.id() + ".csv", csv.toString());
    }

    /** Nom de colonne du mapping, pour que le fichier se recharge avec les mêmes outils que l'extraction. */
    private static String colonne(Mapping mapping, ChampCible champ, String defaut) {
        return mapping.source(champ).filter(s -> !s.estFixe()).map(SourceChamp::colonne).orElse(defaut);
    }

    private static String nombre(double valeur, FormatNombre format) {
        String texte = BigDecimal.valueOf(valeur).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        return format == FormatNombre.VIRGULE_DECIMALE ? texte.replace('.', ',') : texte;
    }

    private static String cellule(String valeur) {
        if (valeur == null) {
            return "";
        }
        valeur = CelluleCsv.neutraliser(valeur);
        return valeur.contains(";") || valeur.contains("\"") ? "\"" + valeur.replace("\"", "\"\"") + "\"" : valeur;
    }

    private static String texte(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
