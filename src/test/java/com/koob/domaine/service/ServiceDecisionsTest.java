package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.Parametrage.CritereAbc;
import com.koob.domaine.modele.analyse.Parametrage.MailleTemps;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.decision.ChangementStatut;
import com.koob.domaine.modele.decision.Decision;
import com.koob.domaine.modele.decision.DemandeDecision;
import com.koob.domaine.modele.decision.DemandeDecision.Perimetre;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.modele.decision.LigneDecision;
import com.koob.domaine.modele.decision.MesureDecision;
import com.koob.domaine.modele.decision.ProcessusDecisionnel;
import com.koob.domaine.modele.decision.StatutDecision;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.ConventionSigne;
import com.koob.domaine.modele.mapping.FormatNombre;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.SourceChamp;
import com.koob.domaine.modele.scenario.Scenario;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceDecisionsTest {

    private static final LocalDate DEBUT = LocalDate.of(2025, 1, 1);
    private static final LocalDate APPLICATION = LocalDate.of(2025, 7, 1);
    private static final LocalDate FIN = LocalDate.of(2025, 12, 31);

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final Doublures.Decisions depot = new Doublures.Decisions();
    private final Doublures.Scenarios scenarios = new Doublures.Scenarios();
    private final Clock horloge = Clock.fixed(Instant.parse("2025-06-30T08:00:00Z"), ZoneOffset.UTC);
    private final ServiceAnalyse analyse = new ServiceAnalyse(entrepot);
    private final ServiceDecisions service = new ServiceDecisions(depot, scenarios,
            new Doublures.Depot(mappingSap()), analyse, entrepot, horloge);

    /** Mêmes réglages que par défaut, sur le premier semestre seulement (avant la décision). */
    private static final ParametresAnalyse SEMESTRE_1 = ParametresAnalyse.parDefaut().avecPeriode(DEBUT, APPLICATION.minusDays(1));

    /**
     * Deux articles consommés 10 / jour ouvré. « GROS » est réapprovisionné par lots de 2 000 au premier semestre
     * (surstock), puis par lots de 150 après l'application ; « PETIT » reste géré de la même façon.
     */
    private void charger(BigDecimal lotErp, BigDecimal securiteErp) {
        List<Article> articles = List.of(
                new Article("GROS", "1000", "Gros article", "PC", "F1", new BigDecimal("10"), null, 10, securiteErp, lotErp),
                new Article("PETIT", "1000", "Petit article", "PC", "F2", new BigDecimal("0.1"), null, 10, null, null));
        List<MouvementStock> mouvements = new ArrayList<>();
        int jour = 0;
        for (LocalDate d = DEBUT; !d.isAfter(FIN); d = d.plusDays(1)) {
            if (d.getDayOfWeek().getValue() > 5) {
                continue;
            }
            boolean avant = d.isBefore(APPLICATION);
            int lot = avant ? 2000 : 150;
            if (jour % (lot / 10) == 0) {
                mouvements.add(mvt("GROS", d, TypeMouvement.RECEPTION, lot));
            }
            mouvements.add(mvt("GROS", d, TypeMouvement.CONSOMMATION, -10));
            if (jour % 20 == 0) {
                mouvements.add(mvt("PETIT", d, TypeMouvement.RECEPTION, 200));
            }
            mouvements.add(mvt("PETIT", d, TypeMouvement.CONSOMMATION, -10));
            jour++;
        }
        entrepot.remplacer(articles, mouvements);
    }

    private static MouvementStock mvt(String code, LocalDate d, TypeMouvement type, double q) {
        return new MouvementStock(code, "1000", "MAG", d, type, "x", BigDecimal.valueOf(q));
    }

    private static Mapping mappingSap() {
        Map<ChampCible, SourceChamp> champs = new LinkedHashMap<>(Doublures.mappingSimple().champs());
        champs.put(ChampCible.ARTICLE_CODE, SourceChamp.colonne("Article"));
        champs.put(ChampCible.ARTICLE_STOCK_SECURITE, SourceChamp.colonne("Stock de sécurité"));
        champs.put(ChampCible.ARTICLE_TAILLE_LOT, SourceChamp.colonne("Taille de lot fixe"));
        return new Mapping("sap", "SAP", null, false, champs, null, Map.of(), null, ConventionSigne.SIGNEE, Set.of(),
                false, FormatNombre.VIRGULE_DECIMALE);
    }

    private Decision proposer(Perimetre perimetre) {
        return service.proposer(new DemandeDecision("Revue MRP de juillet", ProcessusDecisionnel.REVUE_PARAMETRAGE,
                "A. Martin", "Taux de possession 20 %", null, SEMESTRE_1, perimetre));
    }

    @Test
    void fige_les_cibles_des_references_a_modifier_et_trace_la_proposition() {
        charger(new BigDecimal("2000"), new BigDecimal("500"));

        Decision d = proposer(Perimetre.tout());

        assertThat(d.id()).startsWith("revue-mrp-de-juillet-");
        assertThat(d.statut()).isEqualTo(StatutDecision.PROPOSEE);
        assertThat(d.periodeAu()).isEqualTo(APPLICATION.minusDays(1));
        assertThat(d.lignes()).extracting(LigneDecision::code).contains("GROS");
        LigneDecision gros = d.lignes().stream().filter(l -> l.code().equals("GROS")).findFirst().orElseThrow();
        assertThat(gros.tailleLotAvant()).isEqualTo(2000);
        assertThat(gros.tailleLotCible()).isLessThan(2000);
        assertThat(gros.stockMoyenCible()).isLessThan(gros.stockMoyenAvant());
        assertThat(d.attendu().tresorerieLiberee()).isPositive();
        assertThat(d.historique()).singleElement().satisfies(e -> assertThat(e.auteur()).isEqualTo("A. Martin"));
        assertThat(depot.obtenir(d.id())).contains(d);
    }

    @Test
    void restreint_le_perimetre_et_refuse_un_perimetre_vide() {
        charger(null, null);

        Decision d = proposer(new Perimetre(List.of(new CleArticle("PETIT", "1000")), null, null, null, false, null));
        assertThat(d.lignes()).extracting(LigneDecision::code).containsExactly("PETIT");

        assertThatThrownBy(() -> proposer(new Perimetre(List.of(), "ZZ", null, null, false, null)))
                .hasMessageContaining("Aucune référence");
        assertThatThrownBy(() -> proposer(new Perimetre(List.of(new CleArticle("X", "1000")), null, null, null, false, null)))
                .hasMessageContaining("Article inconnu");
    }

    @Test
    void reprend_les_reglages_d_un_scenario() {
        charger(null, null);
        ParametresAnalyse p = SEMESTRE_1;
        var reglages = new ParametresAnalyse(CritereAbc.QUANTITE, p.classesAbc(), p.classesXyz(), MailleTemps.SEMAINE,
                p.du(), p.au(), 0.30, 80, 14, p.politiques(), true);
        scenarios.enregistrer(new Scenario("budget-2026", "Budget 2026", null, reglages, null, null));

        Decision d = service.proposer(new DemandeDecision("BFR 2026", ProcessusDecisionnel.BUDGET_BFR, null, null,
                "budget-2026", null, null));

        assertThat(d.scenarioLibelle()).isEqualTo("Budget 2026");
        assertThat(d.parametres().tauxPossession()).isEqualTo(0.30);
        assertThat(d.parametres().critere()).isEqualTo(CritereAbc.QUANTITE);
    }

    @Test
    void suit_le_cycle_de_vie_et_refuse_les_transitions_interdites() {
        charger(new BigDecimal("2000"), null);
        Decision d = proposer(Perimetre.tout());

        assertThatThrownBy(() -> service.changerStatut(d.id(), new ChangementStatut(StatutDecision.APPLIQUEE, null, null, null)))
                .hasMessageContaining("ne peut pas passer");
        service.changerStatut(d.id(), new ChangementStatut(StatutDecision.VALIDEE, "Comité", "Validé en revue", null));
        Decision appliquee = service.changerStatut(d.id(), new ChangementStatut(StatutDecision.APPLIQUEE, "ADV", null, null));

        assertThat(appliquee.dateApplication()).isEqualTo(LocalDate.of(2025, 6, 30)); // aujourd'hui par défaut
        assertThat(appliquee.historique()).extracting(e -> e.statut())
                .containsExactly(StatutDecision.PROPOSEE, StatutDecision.VALIDEE, StatutDecision.APPLIQUEE);
        assertThat(appliquee.historique().get(1).commentaire()).isEqualTo("Validé en revue");
        assertThat(appliquee.statut().suivants()).isEmpty();
    }

    @Test
    void mesure_la_tresorerie_realisee_et_la_conformite_du_parametrage_erp() {
        charger(new BigDecimal("2000"), new BigDecimal("500"));
        Decision d = proposer(new Perimetre(List.of(new CleArticle("GROS", "1000")), null, null, null, false, null));
        LigneDecision gros = d.lignes().getFirst();

        MesureDecision avantApplication = service.mesurer(d.id());
        assertThat(avantApplication.avertissement()).contains("pas encore appliquée");
        assertThat(avantApplication.nbConformesErp()).isZero();
        assertThat(avantApplication.nbVerifiablesErp()).isEqualTo(1);

        service.changerStatut(d.id(), new ChangementStatut(StatutDecision.VALIDEE, null, null, null));
        service.changerStatut(d.id(), new ChangementStatut(StatutDecision.APPLIQUEE, null, null, APPLICATION));
        // Nouvelle extraction : l'ERP porte maintenant les paramètres cibles.
        charger(BigDecimal.valueOf(gros.tailleLotCible()), BigDecimal.valueOf(gros.securiteCible()));

        MesureDecision m = service.mesurer(d.id());

        assertThat(m.du()).isEqualTo(APPLICATION);
        assertThat(m.au()).isEqualTo(FIN);
        assertThat(m.avertissement()).isNull(); // la référence s'arrête la veille de l'application
        assertThat(m.nbConformesErp()).isEqualTo(1);
        assertThat(m.lignes().getFirst().conformeErp()).isTrue();
        assertThat(m.stockMoyenApresValeur()).isLessThan(m.stockMoyenAvantValeur());
        assertThat(m.tresorerieRealisee()).isPositive();
        assertThat(m.tauxRealisation()).isPositive();
    }

    @Test
    void signale_l_absence_de_donnees_posterieures_a_l_application() {
        charger(null, null);
        Decision d = proposer(Perimetre.tout());
        service.changerStatut(d.id(), new ChangementStatut(StatutDecision.VALIDEE, null, null, null));
        service.changerStatut(d.id(), new ChangementStatut(StatutDecision.APPLIQUEE, null, null, LocalDate.of(2026, 3, 1)));

        MesureDecision m = service.mesurer(d.id());

        assertThat(m.avertissement()).contains("importez une extraction plus récente");
        assertThat(m.tresorerieRealisee()).isZero();
        assertThat(m.tauxRealisation()).isNull();
    }

    @Test
    void exporte_les_parametres_avec_les_colonnes_et_le_format_du_mapping() {
        charger(new BigDecimal("2000"), null);
        Decision d = proposer(new Perimetre(List.of(new CleArticle("GROS", "1000")), null, null, null, false, null));
        LigneDecision l = d.lignes().getFirst();

        ExportErp export = service.exporter(d.id(), "sap");

        String[] lignes = export.contenu().split("\r\n");
        assertThat(lignes[0]).isEqualTo("Article;Site;Stock de sécurité;Taille de lot fixe;Point de commande;Stock maximum");
        assertThat(lignes[1]).startsWith("GROS;1000;");
        assertThat(lignes[1]).contains(";" + (long) l.tailleLotCible().doubleValue() + ";");
        assertThat(export.nomFichier()).endsWith("-sap.csv");

        service.changerStatut(d.id(), new ChangementStatut(StatutDecision.ABANDONNEE, null, null, null));
        assertThatThrownBy(() -> service.exporter(d.id(), "sap")).hasMessageContaining("abandonnée");
    }

    @Test
    void la_conformite_tolere_dix_pour_cent_et_ignore_les_parametres_inconnus() {
        assertThat(ServiceDecisions.conformite(null, 100.0, null, 20)).isNull();
        assertThat(ServiceDecisions.conformite(105.0, 100.0, null, 20)).isTrue();
        assertThat(ServiceDecisions.conformite(105.0, 100.0, 40.0, 20)).isFalse();
        assertThat(ServiceDecisions.conformite(null, null, 0.0, 0.4)).isTrue(); // une unité d'écart tolérée
    }
}
