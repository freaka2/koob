package com.koob;

import com.koob.api.rest.AnalyseControleur;
import com.koob.api.rest.CubeControleur;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse.Synthese;
import com.koob.api.rest.DecisionControleur;
import com.koob.api.rest.ImportControleur;
import com.koob.api.rest.ScenarioControleur;
import com.koob.domaine.modele.decision.Decision;
import com.koob.domaine.modele.decision.DemandeDecision;
import com.koob.domaine.modele.decision.ProcessusDecisionnel;
import com.koob.domaine.modele.scenario.Scenario;
import com.koob.api.rest.ActionControleur;
import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.modele.plan.BilanActions;
import com.koob.domaine.modele.plan.Rituel;
import com.koob.domaine.modele.plan.SaisieAction;
import com.koob.domaine.modele.plan.StatutAction;
import com.koob.api.rest.MappingControleur;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.cube.CelluleCube;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.maturite.NiveauMaturite;
import com.koob.domaine.modele.maturite.ResultatMaturite;
import com.koob.domaine.modele.maturite.SaisieEvaluation;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** De bout en bout : jeu SAP d'exemple → mapping prédéfini → domaine → DuckDB → cube. */
@SpringBootTest(properties = {"koob.duckdb.url=jdbc:duckdb:", "koob.mappings.repertoire=target/test-mappings",
        "koob.organisation.fichier=target/test-organisation.json",
        "koob.scenarios.repertoire=target/test-scenarios", "koob.decisions.repertoire=target/test-decisions",
        "koob.historique.repertoire=target/test-historique", "koob.notes.repertoire=target/test-notes",
        "koob.actions.repertoire=target/test-actions", "koob.maturite.repertoire=target/test-maturite", "koob.a3.repertoire=target/test-a3",
        "koob.accompagnement.repertoire=target/test-accompagnement"})
class KoobApplicationTest {

    @Autowired
    ImportControleur imports;

    @Autowired
    CubeControleur cube;

    @Autowired
    MappingControleur mappings;

    @Autowired
    AnalyseControleur analyseControleur;

    @Autowired
    ScenarioControleur scenarios;

    @Autowired
    com.koob.api.rest.ReseauControleur reseau;

    @Autowired
    DecisionControleur decisions;

    @Autowired
    com.koob.api.rest.QualiteControleur qualite;

    @Autowired
    com.koob.api.rest.HistoriqueControleur historique;

    @Autowired
    ActionControleur actions;

    @Autowired
    com.koob.api.rest.ProblemeControleur a3;

    @Autowired
    com.koob.api.rest.MaturiteControleur maturite;

    @Autowired
    com.koob.api.rest.AccompagnementControleur suivi;

    @Autowired
    com.koob.api.rest.PropositionControleur proposition;

    @Autowired
    com.koob.api.rest.EstimationControleur estimation;

    @Test
    void note_la_qualite_de_l_exemple_et_exporte_la_liste_a_corriger() throws Exception {
        imports.importerExemple();

        var rapport = qualite.rapport();
        assertThat(rapport.nbArticles()).isEqualTo(180);
        assertThat(rapport.niveau()).isEqualTo(com.koob.domaine.modele.qualite.RapportQualite.Niveau.FIABLE);
        assertThat(rapport.score()).isBetween(90, 100);

        String csv = new String(qualite.exporter().getBody(), java.nio.charset.StandardCharsets.UTF_8);
        List<String> lignes = csv.lines().toList();
        assertThat(lignes.getFirst()).startsWith("\uFEFFGravité;Anomalie;Code;Site;");
        int attendues = rapport.controles().stream()
                .mapToInt(c -> c.global() ? 1 : c.nbArticles()).sum();
        assertThat(lignes).hasSize(1 + attendues);
    }

    @Test
    void livre_les_mappings_sap_predefinis() {
        assertThat(mappings.lister()).filteredOn(Mapping::predefini).extracting(Mapping::id)
                .contains("sap-mb51", "sap-tables");
        assertThat(mappings.lister()).allSatisfy(m -> assertThat(m.anomalies()).isEmpty());
    }

    @Test
    void importe_l_exemple_sap_et_interroge_le_cube() throws Exception {
        ResumeImport resume = imports.importerExemple();

        assertThat(resume.nbArticles()).isEqualTo(180); // 150 articles, dont 30 sur deux sites
        assertThat(resume.nbRejets()).isEqualTo(1); // l'article 999999 absent du fichier articles
        assertThat(cube.etat().nbMouvements()).isEqualTo(resume.nbMouvements());

        List<CelluleCube> parFamille = cube.interroger(List.of(Dimension.FAMILLE), Set.of(TypeMouvement.CONSOMMATION),
                null, null, true).cellules();
        assertThat(parFamille).hasSize(7); // 6 familles + total
        assertThat(parFamille.getLast().quantite()).isNegative();
        assertThat(parFamille.getLast().valeur()).isNegative();

        // Analyse ABC/XYZ par défaut sur l'extraction SAP.
        ResultatAnalyse analyse = analyseControleur.analyserParDefaut();
        Synthese s = analyse.synthese();
        assertThat(analyse.articles()).hasSize(180);
        assertThat(s.stocksEstimes()).isFalse(); // le stock vient de la colonne « Stock utilisable »
        assertThat(s.surstockValeur()).isPositive();
        assertThat(s.nbArticlesDormants()).isPositive();
        assertThat(analyse.matrice()).hasSize(9);
        assertThat(analyse.matrice().stream().mapToInt(c -> c.nbArticles()).sum()).isEqualTo(180);
        // Les classes A pèsent environ 80 % de la valeur consommée.
        double partA = analyse.matrice().stream().filter(c -> c.classeAbc().equals("A"))
                .mapToDouble(c -> c.partValeurConsommee()).sum();
        assertThat(partA).isBetween(75.0, 81.0);
        assertThat(analyse.articles()).allSatisfy(a -> {
            assertThat(a.cible().stockMoyen()).isFinite();
            assertThat(a.gains().gainAnnuel()).isFinite();
            assertThat(a.cible().stockMoyen()).isEqualTo(a.simulation().stockMoyen());
        });
        assertThat(s.tauxRemplissageSimule()).isBetween(0.5, 1.0);
    }

    @Test
    void exporte_l_analyse_en_csv_avec_les_grandeurs_intermediaires() throws Exception {
        imports.importerExemple();

        var reponse = analyseControleur.exporter(analyseControleur.parametresParDefaut());
        String csv = new String(reponse.getBody(), java.nio.charset.StandardCharsets.UTF_8);
        List<String> lignes = csv.lines().toList();

        assertThat(lignes).hasSize(181);
        assertThat(lignes.getFirst()).startsWith("\uFEFFCode;Site;Désignation")
                .contains(";z;", ";Écart-type / jour ouvré;", ";Stock moyen simulé;", ";Taux de remplissage simulé (β);");
        int colonnes = lignes.getFirst().split(";", -1).length;
        assertThat(lignes).allSatisfy(l -> assertThat(l.split(";", -1)).hasSize(colonnes));
        assertThat(lignes.get(1)).doesNotContain("E-", "E+").contains(",");
    }

    @Test
    void charge_l_exemple_d_un_secteur_avec_les_memes_constats() throws Exception {
        imports.reinitialiserDemonstration();
        Synthese mecanique = analyseControleur.analyserParDefaut().synthese();
        try {
            for (String secteur : List.of("agroalimentaire", "negoce", "btp")) {
                ResumeImport resume = imports.reinitialiserDemonstration(secteur);
                assertThat(resume.nbArticles()).as(secteur).isEqualTo(180);
                ResultatAnalyse analyse = analyseControleur.analyserParDefaut();
                Synthese s = analyse.synthese();
                // Le vocabulaire change, pas les chiffres de la démonstration.
                assertThat(s.valeurStockActuel()).as(secteur).isCloseTo(mecanique.valeurStockActuel(), within(0.01));
                assertThat(s.surstockValeur()).as(secteur).isCloseTo(mecanique.surstockValeur(), within(0.01));
                assertThat(s.gainAnnuel()).as(secteur).isCloseTo(mecanique.gainAnnuel(), within(0.01));
                assertThat(s.nbArticlesDormants()).as(secteur).isEqualTo(mecanique.nbArticlesDormants());
                assertThat(analyse.articles()).as(secteur).noneMatch(a -> a.designation().contains("Granulé"));
                assertThat(maturite.lister()).hasSize(2).allSatisfy(r -> assertThat(r.evaluation().entreprise())
                        .isNotEqualTo("Exemple · Mécanique de précision"));
            }
            assertThatThrownBy(() -> imports.importerExemple("chimie")).isInstanceOf(IllegalArgumentException.class);
        } finally {
            imports.reinitialiserDemonstration();
        }
    }

    @Test
    void remet_la_demonstration_a_zero() throws Exception {
        imports.importerExemple();
        Scenario scenario = scenarios.creer(new Scenario(null, "Essai", "À effacer", null));
        decisions.proposer(new DemandeDecision("Essai", ProcessusDecisionnel.REVUE_PARAMETRAGE, "Supply", null,
                scenario.id(), null, new DemandeDecision.Perimetre(List.of(), null, null, null, false, 5)));

        actions.ajouter(new SaisieAction("À effacer", null, null, null, null, null, null, null));
        maturite.enregistrer(new SaisieEvaluation("À effacer", null, java.time.LocalDate.now(), Map.of("D1", 2), null));

        ResumeImport resume = imports.reinitialiserDemonstration();

        assertThat(resume.nbArticles()).isEqualTo(180);
        assertThat(scenarios.lister()).isEmpty();
        assertThat(decisions.lister()).isEmpty();

        // Un secteur inconnu est refusé avant toute suppression : l'espace garde ses données.
        Scenario garde = scenarios.creer(new Scenario(null, "Gardé", "Secteur refusé", null));
        assertThatThrownBy(() -> imports.reinitialiserDemonstration("chimie")).isInstanceOf(IllegalArgumentException.class);
        assertThat(scenarios.lister()).extracting(Scenario::id).containsExactly(garde.id());
        assertThat(actions.lister()).hasSize(7);
        scenarios.supprimer(garde.id());
        // Le plan d'actions revient aux actions de l'exemple : cinq, plus les deux contre-mesures de la fiche A3
        assertThat(actions.lister()).hasSize(7).extracting(ActionPlan::titre).doesNotContain("À effacer");
        // Les auto-évaluations reviennent aux deux de l'exemple, six mois d'écart
        assertThat(maturite.lister()).hasSize(2)
                .allSatisfy(r -> assertThat(r.evaluation().entreprise()).isEqualTo("Exemple · Mécanique de précision"))
                .extracting(ResultatMaturite::scoreGlobal).containsExactly(60.0, 25.0);
        // L'historique repart de l'exemple seul, quelle que soit la date de l'import précédent
        assertThat(historique.lister()).singleElement().satisfies(point -> {
            assertThat(point.nbArticles()).isEqualTo(180);
            assertThat(point.valeurStock()).isPositive();
            assertThat(point.scoreQualite()).isEqualTo(92);
        });
    }

    @Test
    void enregistre_une_auto_evaluation_et_la_compare_a_la_precedente() throws Exception {
        imports.reinitialiserDemonstration();
        assertThat(maturite.referentiel().nbQuestions()).isEqualTo(20);
        Map<String, Integer> toutAQuatre = new java.util.HashMap<>();
        maturite.referentiel().axes().forEach(a -> a.questions().forEach(q -> toutAQuatre.put(q.code(), 4)));

        ResultatMaturite r = maturite.enregistrer(new SaisieEvaluation("exemple ·  mécanique de précision", "DAF",
                java.time.LocalDate.now(), toutAQuatre, null));
        assertThat(r.scoreGlobal()).isEqualTo(100.0);
        assertThat(r.niveau()).isEqualTo(NiveauMaturite.EXEMPLAIRE);
        assertThat(r.priorites()).isEmpty();
        // Même entreprise malgré la casse et les espaces : comparée à la dernière évaluation de l'exemple
        assertThat(r.precedente().scoreGlobal()).isEqualTo(60.0);
        assertThat(maturite.obtenir(r.evaluation().id())).isEqualTo(r);

        Map<String, Integer> terrainAZero = new java.util.HashMap<>(toutAQuatre);
        terrainAZero.put("T1", 0);
        ResultatMaturite modifiee = maturite.modifier(r.evaluation().id(), new SaisieEvaluation("exemple ·  mécanique de précision",
                "DAF", java.time.LocalDate.now(), terrainAZero, "Terrain à reprendre"));
        assertThat(modifiee.axes()).filteredOn(a -> a.code().equals("TERRAIN")).singleElement()
                .satisfies(a -> assertThat(a.score()).isEqualTo(75.0));

        assertThat(maturite.supprimer(r.evaluation().id()).getStatusCode().value()).isEqualTo(204);
        assertThat(maturite.lister()).hasSize(2);
    }

    @Test
    void genere_le_questionnaire_a_distance_et_importe_le_code_renvoye() throws Exception {
        imports.reinitialiserDemonstration();
        var reponse = maturite.questionnaire(new com.koob.domaine.modele.maturite.InvitationMaturite(
                "Usinage </script><img src=x> Martin", "Gérant", "Camille", "camille@exemple.fr", "Merci !"));

        assertThat(reponse.getHeaders().getContentType().toString()).startsWith("text/html");
        assertThat(reponse.getHeaders().getContentDisposition().getFilename())
                .isEqualTo("questionnaire-maturite-usinage-script-img-src-x-martin.html");
        String html = new String(reponse.getBody(), java.nio.charset.StandardCharsets.UTF_8);
        // Le gabarit est rempli ; le nom piégé reste une chaîne JSON, sans balise ouverte.
        assertThat(html).doesNotContain("__KOOB_CONFIG__").contains("Usinage \\u003c/script>\\u003cimg src=x> Martin")
                .contains("camille@exemple.fr").contains("Le stock affiché par l'ERP correspond au stock physique");
        assertThat(html.split("</script>", -1)).hasSize(3);

        // Le code que renverrait la page, collé dans l'e-mail reçu.
        String code = com.koob.domaine.modele.maturite.CodeReponses.encoder(new SaisieEvaluation("Usinage Martin",
                "Gérant", java.time.LocalDate.now(), Map.of("D1", 4, "D2", 4, "T1", 0), null));
        var importee = maturite.importer(new com.koob.api.rest.MaturiteControleur.DemandeImport("Bonjour,\n" + code));
        assertThat(importee.dejaImportee()).isFalse();
        assertThat(importee.resultat().scoreGlobal()).isEqualTo(50.0);
        assertThat(maturite.importer(new com.koob.api.rest.MaturiteControleur.DemandeImport(code)).dejaImportee()).isTrue();
        assertThat(maturite.lister()).hasSize(3);
        maturite.supprimer(importee.resultat().evaluation().id());
    }

    @Test
    void chiffre_la_proposition_et_son_retour_sur_investissement_sur_l_exemple() throws Exception {
        imports.importerExemple();
        var lignes = List.of(new com.koob.domaine.modele.proposition.LigneOffre("Diagnostic", 3, 900, 0, 0),
                new com.koob.domaine.modele.proposition.LigneOffre("Suivi", 0, 0, 600, 6));
        var chiffrage = proposition.chiffrage(new com.koob.api.rest.PropositionControleur.DemandeChiffrage(null, lignes,
                null));
        assertThat(chiffrage.coutTotal()).isEqualTo(6300);
        assertThat(chiffrage.gainAnnuelPotentiel()).isPositive();
        assertThat(chiffrage.gainAnnuelRetenu()).isEqualTo(chiffrage.gainAnnuelPotentiel() * 0.5, within(1e-6));
        assertThat(chiffrage.moisRetour()).isNotNull().isGreaterThan(3);
        assertThat(chiffrage.cumul()).hasSize(37);
        assertThat(chiffrage.gainNetHorizon()).isEqualTo(chiffrage.gainsHorizon() - chiffrage.coutsHorizon(), within(1e-6));

        assertThatThrownBy(() -> proposition.chiffrage(new com.koob.api.rest.PropositionControleur.DemandeChiffrage(null,
                List.of(), null))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("au moins une");
        var avecVide = new java.util.ArrayList<com.koob.domaine.modele.proposition.LigneOffre>();
        avecVide.add(null);
        assertThatThrownBy(() -> proposition.chiffrage(new com.koob.api.rest.PropositionControleur.DemandeChiffrage(null,
                avecVide, null))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void estime_le_potentiel_sans_donnees_importees() {
        var e = estimation.estimer(new com.koob.domaine.modele.estimation.SaisieEstimation(10e6, 2.5e6, 1200, 0.9, 30,
                null, null));
        assertThat(e.tresorerieBasse()).isPositive().isLessThanOrEqualTo(e.tresorerieHaute());
        assertThat(e.tresorerieHaute()).isLessThanOrEqualTo(2.5e6 * 0.35 + 1e-6);
        assertThat(e.saisie().partAchats()).isEqualTo(0.55);
    }

    @Test
    void suit_une_action_du_plan_par_l_api() throws Exception {
        imports.reinitialiserDemonstration();
        BilanActions avant = actions.bilan();

        ActionPlan action = actions.ajouter(new SaisieAction("Relancer Fixations Duval", "Julie", null,
                Rituel.QUOTIDIEN, "200580", "1000", null, null));
        assertThat(actions.lister()).contains(action);
        assertThat(actions.bilan().nbOuvertes()).isEqualTo(avant.nbOuvertes() + 1);

        ActionPlan modifiee = actions.modifier(action.id(), new SaisieAction("Relancer Fixations Duval", "Paul", null,
                null, "200580", "1000", "Livraison promise jeudi", null));
        assertThat(modifiee.responsable()).isEqualTo("Paul");
        assertThat(modifiee.rituel()).isEqualTo(Rituel.QUOTIDIEN);
        ActionPlan faite = actions.changerStatut(action.id(), new ActionControleur.ChangementStatut(StatutAction.FAITE));
        assertThat(faite.faiteLe()).isNotNull();
        assertThat(actions.bilan().nbFaitesPeriode()).isEqualTo(avant.nbFaitesPeriode() + 1);

        assertThat(actions.supprimer(action.id()).getStatusCode().value()).isEqualTo(204);
        assertThat(actions.bilan()).isEqualTo(avant);
    }

    @Test
    void suit_un_accompagnement_mois_apres_mois_sur_l_historique_des_imports() throws Exception {
        imports.reinitialiserDemonstration();
        var exemple = suivi.suivre();
        assertThat(exemple.engagement().client()).isEqualTo("Exemple · Mécanique de précision");
        assertThat(exemple.objectifs()).hasSize(4);
        assertThat(exemple.serie()).hasSize(2);
        assertThat(exemple.comptesRendus()).singleElement()
                .satisfies(c -> assertThat(c.recommandations()).hasSize(3));

        // Nouvel engagement relu depuis son fichier JSON : cibles par indicateur, comptes rendus gardés.
        var depart = exemple.engagement().reference();
        var s = suivi.engager(new com.koob.domaine.modele.suivi.SaisieEngagement("Fonderie Martin", "Aurélie",
                depart.au(), 9, depart, Map.of(com.koob.domaine.modele.suivi.IndicateurSuivi.VALEUR_STOCK,
                depart.valeurStock() * 0.9)));
        assertThat(s.engagement().dureeMois()).isEqualTo(9);
        assertThat(s.objectifs()).singleElement().satisfies(o -> assertThat(o.avancement()).isGreaterThan(1.0));
        s = suivi.rendreCompte("2026-01", new com.koob.domaine.modele.suivi.SaisieCompteRendu("Inventaire tournant lancé",
                "", List.of("Tenir le point quotidien"), java.time.LocalDate.parse("2026-02-27")));
        assertThat(suivi.suivre().comptesRendus()).hasSize(2).first()
                .satisfies(c -> assertThat(c.prochaineRevue()).isEqualTo("2026-02-27"));
        assertThatThrownBy(() -> suivi.rendreCompte("2026-1", null)).isInstanceOf(IllegalArgumentException.class);

        assertThat(suivi.terminer().getStatusCode().value()).isEqualTo(204);
        assertThat(suivi.suivre().engagement()).isNull();
        imports.reinitialiserDemonstration();
        assertThat(suivi.suivre().engagement().client()).as("la remise à zéro repose l'accompagnement d'exemple")
                .isEqualTo("Exemple · Mécanique de précision");
    }

    @Test
    void resout_un_probleme_a3_dont_les_contre_mesures_vont_au_plan_d_actions() throws Exception {
        imports.reinitialiserDemonstration();
        var exemple = a3.lister();
        assertThat(exemple).hasSize(1);
        assertThat(exemple.getFirst().phase()).isEqualTo(com.koob.domaine.modele.probleme.PhasePdca.DO);
        int nbActions = actions.lister().size();

        var fiche = a3.creer(new com.koob.domaine.modele.probleme.SaisieA3("Écarts d'inventaire allée C", "Paul",
                null, null, null, "Douze écarts au dernier inventaire.", null,
                List.of("Les sorties ne sont pas saisies.", "Le terminal est en panne."), "Terminal en panne", null,
                null, null));
        var suivi = a3.ajouterContreMesure(fiche.fiche().id(), new SaisieAction("Réparer le terminal", "Paul", null,
                null, null, null, null, null));
        assertThat(suivi.phase()).isEqualTo(com.koob.domaine.modele.probleme.PhasePdca.DO);
        assertThat(actions.lister()).hasSize(nbActions + 1);
        actions.changerStatut(suivi.contreMesures().getFirst().id(),
                new ActionControleur.ChangementStatut(StatutAction.FAITE));
        assertThat(a3.obtenir(fiche.fiche().id()).phase()).isEqualTo(com.koob.domaine.modele.probleme.PhasePdca.CHECK);

        assertThat(a3.supprimer(fiche.fiche().id()).getStatusCode().value()).isEqualTo(204);
        imports.reinitialiserDemonstration();
        assertThat(a3.lister()).as("la remise à zéro repose la seule fiche d'exemple").hasSize(1);
    }

    @Test
    void enregistre_un_scenario_propose_une_decision_et_l_exporte_au_format_sap() throws Exception {
        imports.importerExemple();
        Scenario scenario = scenarios.creer(new Scenario(null, "Référence", "Réglages par défaut", null));
        assertThat(scenarios.obtenir(scenario.id())).isEqualTo(scenario); // relu depuis le fichier JSON

        Decision decision = decisions.proposer(new DemandeDecision("Revue MRP", ProcessusDecisionnel.REVUE_PARAMETRAGE,
                "Supply", null, scenario.id(), null, new DemandeDecision.Perimetre(List.of(), null, null, null, false, 15)));
        assertThat(decision.lignes()).hasSize(15);
        assertThat(decisions.obtenir(decision.id())).isEqualTo(decision);

        var reponse = decisions.exporter(decision.id(), "sap-mb51");
        String csv = new String(reponse.getBody(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFFArticle;Division;Stock de sécurité;Taille de lot fixe;Point de commande;Stock maximum");
        assertThat(csv.lines()).hasSize(16);

        var mesure = decisions.mesurer(decision.id());
        assertThat(mesure.nbLignes()).isEqualTo(15);
        assertThat(mesure.nbVerifiablesErp()).isPositive(); // l'exemple SAP porte stock de sécurité et taille de lot
    }

    @Test
    void diagnostique_le_reseau_et_dimensionne_les_surfaces_de_l_exemple() throws Exception {
        imports.importerExemple();

        var diagnostic = reseau.diagnostiquer(null);
        assertThat(diagnostic.sites()).hasSize(2);
        assertThat(diagnostic.mutualisation().nbArticles()).isPositive();
        assertThat(diagnostic.mutualisation().gainStockMoyenValeur()).isPositive();

        var surfaces = reseau.dimensionner(new com.koob.api.rest.ReseauControleur.DemandeSurfaces(null, null));
        // Le conditionnement vient des colonnes « Qté par palette » et « Volume unitaire » de l'exemple.
        assertThat(surfaces.total().nbNonDimensionnes()).isBetween(1, 40);
        assertThat(surfaces.total().positionsActuelles()).isPositive();
        // Pas de sens imposé : avec l'aléa fournisseur de l'exemple, les stocks de sécurité cibles peuvent dépasser
        // les stocks actuels, déjà bas sur plusieurs références en rupture.
        assertThat(surfaces.total().surfaceCible()).isPositive();
    }

    @Test
    void evalue_un_scenario_de_schema_directeur_sur_l_exemple() throws Exception {
        imports.importerExemple();
        var actuel = scenarios.creer(new Scenario(null, "Réseau actuel", null, null));
        var hub = scenarios.creer(new Scenario(null, "Plateforme unique à 5 ans", null, null,
                new com.koob.domaine.modele.scenario.Projection(5,
                        List.of(new com.koob.domaine.modele.scenario.Projection.HypotheseVolume(null, "VISSERIE", 0.08))),
                new com.koob.domaine.modele.scenario.Reseau(java.util.Map.of("1000", "HUB", "2000", "HUB")), null,
                new com.koob.domaine.modele.scenario.CoutsScenario(40_000, 0, 300_000), null, null));
        assertThat(scenarios.obtenir(hub.id())).isEqualTo(hub); // aller-retour JSON complet

        var comparaison = scenarios.comparer(List.of(actuel.id(), hub.id()));

        assertThat(comparaison.get(0).nbSites()).isEqualTo(2);
        assertThat(comparaison.get(1).nbSites()).isEqualTo(1);
        assertThat(comparaison.get(1).synthese().nbArticles()).isEqualTo(150);
        assertThat(comparaison.get(1).facteurVolume()).isGreaterThan(1);
        assertThat(comparaison.get(1).coutAnnuelTotal()).isPositive();
    }
}
