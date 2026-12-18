package com.koob.domaine.service;

import com.koob.domaine.modele.exemple.SecteurExemple;
import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.modele.plan.Rituel;
import com.koob.domaine.modele.plan.SaisieAction;
import com.koob.domaine.modele.plan.StatutAction;
import com.koob.domaine.modele.probleme.Efficacite;
import com.koob.domaine.modele.probleme.FicheA3;
import com.koob.domaine.modele.probleme.Objectif;
import com.koob.domaine.modele.probleme.PhasePdca;
import com.koob.domaine.modele.probleme.SaisieA3;
import com.koob.domaine.modele.probleme.SuiviA3;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceResolutionProblemesTest {

    /** Lundi 2 mars 2026. */
    private static final LocalDate LUNDI = LocalDate.of(2026, 3, 2);

    private final Clock horloge = Clock.fixed(Instant.parse("2026-03-02T09:00:00Z"), ZoneOffset.UTC);
    private final Doublures.Actions depotActions = new Doublures.Actions();
    private final ServicePlanActions plan = new ServicePlanActions(depotActions, horloge);
    private final Doublures.FichesA3 depot = new Doublures.FichesA3();
    private final ServiceResolutionProblemes service = new ServiceResolutionProblemes(depot, plan, horloge);

    private static SaisieA3 analyse(Efficacite efficacite, String resultat, String standardisation) {
        return new SaisieA3("Ruptures sur les roulements", "Julie", "200580", "1000", "La ligne s'arrête.",
                "Six ruptures en trois mois.", new Objectif("Ruptures par mois", "2", "0", LUNDI.plusMonths(3)),
                List.of("Le stock tombe à zéro.", "La commande arrive en retard.", "Le délai ERP est faux."),
                "Délais ERP jamais confrontés au réel.", efficacite, resultat, standardisation);
    }

    private static SaisieAction contreMesure(String titre, StatutAction statut) {
        return new SaisieAction(titre, "Paul", LUNDI.plusDays(7), null, null, null, null, statut);
    }

    @Test
    void une_fiche_neuve_est_a_preparer_et_dit_ce_qui_manque() {
        SuiviA3 s = service.creer(new SaisieA3("  Ruptures sur les roulements ", null, null, null, null, null,
                null, null, null, null, null, null));

        assertThat(s.fiche().titre()).isEqualTo("Ruptures sur les roulements");
        assertThat(s.fiche().id()).startsWith("a3-ruptures-sur-les-roulements-");
        assertThat(s.phase()).isEqualTo(PhasePdca.PLAN);
        assertThat(s.aCompleter()).containsExactly("Situation actuelle", "Objectif mesurable (indicateur et cible)",
                "Analyse des causes (deux « pourquoi » au moins)", "Cause racine", "Contre-mesures");
        assertThat(depot.obtenir(s.fiche().id())).isPresent();
    }

    @Test
    void la_phase_suit_les_contre_mesures_du_plan_d_actions_jusqu_a_la_cloture() {
        String id = service.creer(analyse(null, null, null)).fiche().id();
        assertThat(service.obtenir(id).aCompleter()).containsExactly("Contre-mesures");

        SuiviA3 s = service.ajouterContreMesure(id, contreMesure("Corriger les délais dans l'ERP", null));
        ActionPlan action = s.contreMesures().getFirst();
        assertThat(s.phase()).isEqualTo(PhasePdca.DO);
        assertThat(s.nbOuvertes()).isEqualTo(1);
        assertThat(s.aCompleter()).isEmpty();
        assertThat(action.code()).as("l'article de la fiche passe à l'action").isEqualTo("200580");
        assertThat(action.site()).isEqualTo("1000");
        assertThat(action.rituel()).as("suivie en revue hebdomadaire par défaut").isEqualTo(Rituel.HEBDOMADAIRE);
        assertThat(action.commentaire()).isEqualTo("Contre-mesure de l'A3 « Ruptures sur les roulements »");
        assertThat(plan.lister()).extracting(ActionPlan::id).containsExactly(action.id());

        // L'action est close en réunion : la fiche passe à la vérification, sans rien saisir.
        plan.changerStatut(action.id(), StatutAction.FAITE);
        s = service.obtenir(id);
        assertThat(s.phase()).isEqualTo(PhasePdca.CHECK);
        assertThat(s.aCompleter()).containsExactly("Résultat mesuré", "Verdict : efficace ou non");

        s = service.modifier(id, analyse(Efficacite.EFFICACE, "Zéro rupture en mars.", null));
        assertThat(s.phase()).isEqualTo(PhasePdca.ACT);
        assertThat(s.aCompleter()).containsExactly("Standardisation");
        assertThat(s.fiche().contreMesures()).as("la saisie ne touche pas aux contre-mesures").hasSize(1);

        s = service.modifier(id, analyse(Efficacite.EFFICACE, "Zéro rupture en mars.",
                "Revue mensuelle des délais fournisseurs, étendue aux trois sites."));
        assertThat(s.phase()).isEqualTo(PhasePdca.CLOS);
        assertThat(s.aCompleter()).isEmpty();
    }

    @Test
    void un_verdict_non_efficace_renvoie_a_l_analyse_puis_une_nouvelle_contre_mesure_ouvre_un_nouveau_tour() {
        String id = service.creer(analyse(null, null, null)).fiche().id();
        service.ajouterContreMesure(id, contreMesure("Corriger les délais dans l'ERP", StatutAction.FAITE));
        SuiviA3 s = service.modifier(id, analyse(Efficacite.NON_EFFICACE, "Encore deux ruptures.", null));

        assertThat(s.phase()).isEqualTo(PhasePdca.PLAN);
        assertThat(s.aCompleter()).containsExactly("Nouvelles contre-mesures");

        s = service.ajouterContreMesure(id, contreMesure("Stock de sécurité sur délai réel", null));
        assertThat(s.fiche().efficacite()).as("le verdict du tour précédent est effacé").isNull();
        assertThat(s.phase()).isEqualTo(PhasePdca.DO);
        plan.changerStatut(s.contreMesures().get(1).id(), StatutAction.FAITE);
        assertThat(service.obtenir(id).phase()).isEqualTo(PhasePdca.CHECK);
    }

    @Test
    void des_contre_mesures_abandonnees_ou_supprimees_du_plan_ne_font_pas_avancer_la_fiche() {
        String id = service.creer(analyse(null, null, null)).fiche().id();
        SuiviA3 s = service.ajouterContreMesure(id, contreMesure("Changer de fournisseur", null));
        plan.changerStatut(s.contreMesures().getFirst().id(), StatutAction.ABANDONNEE);
        assertThat(service.obtenir(id).phase()).isEqualTo(PhasePdca.PLAN);

        s = service.ajouterContreMesure(id, contreMesure("Corriger les délais", null));
        plan.supprimer(s.contreMesures().get(1).id());
        s = service.obtenir(id);
        assertThat(s.contreMesures()).as("une action supprimée du plan disparaît de la fiche").hasSize(1);
        assertThat(s.phase()).isEqualTo(PhasePdca.PLAN);
    }

    @Test
    void detacher_une_contre_mesure_la_laisse_au_plan_et_supprimer_la_fiche_aussi() {
        String id = service.creer(analyse(null, null, null)).fiche().id();
        String action = service.ajouterContreMesure(id, contreMesure("Corriger les délais", null))
                .contreMesures().getFirst().id();

        assertThat(service.detacherContreMesure(id, action).fiche().contreMesures()).isEmpty();
        assertThat(plan.lister()).extracting(ActionPlan::id).containsExactly(action);
        service.supprimer(id);
        assertThat(service.lister()).isEmpty();
        assertThat(plan.lister()).hasSize(1);
    }

    @Test
    void une_contre_mesure_en_retard_est_comptee() {
        String id = service.creer(analyse(null, null, null)).fiche().id();
        SuiviA3 s = service.ajouterContreMesure(id, new SaisieAction("Relancer le fournisseur", "Paul",
                LUNDI.minusDays(1), Rituel.QUOTIDIEN, "", "", "", null));
        assertThat(s.nbEnRetard()).isEqualTo(1);
    }

    @Test
    void les_fiches_ouvertes_viennent_de_la_moins_avancee_a_la_plus_avancee_les_closes_en_dernier() {
        String close = service.creer(analyse(Efficacite.EFFICACE, "ok", "Standard écrit")).fiche().id();
        String enCours = service.creer(analyse(null, null, null)).fiche().id();
        service.ajouterContreMesure(enCours, contreMesure("Corriger", null));
        String neuve = service.creer(analyse(null, null, null)).fiche().id();

        assertThat(service.lister()).extracting(s -> s.fiche().id()).containsExactly(neuve, enCours, close);
    }

    @Test
    void la_fiche_est_bornee_et_ses_cinq_pourquoi_aussi() {
        assertThatThrownBy(() -> service.creer(new SaisieA3(" ", null, null, null, null, null, null, null, null,
                null, null, null))).hasMessageContaining("nommer le problème");
        assertThatThrownBy(() -> service.creer(new SaisieA3("Ruptures", null, null, null, "x".repeat(2001), null,
                null, null, null, null, null, null))).hasMessageContaining("Contexte trop long");
        assertThatThrownBy(() -> service.creer(new SaisieA3("Ruptures", null, null, null, null, null, null,
                Collections.nCopies(6, "parce que"), null, null, null, null))).hasMessageContaining("Cinq");

        SuiviA3 s = service.creer(new SaisieA3("Ruptures", null, null, "1000", null, null, null,
                List.of("Premier", "", "Troisième", "", " "), null, null, null, null));
        assertThat(s.fiche().pourquoi()).as("cases vides de fin retirées, trou du milieu gardé")
                .containsExactly("Premier", "", "Troisième");
        assertThat(s.fiche().site()).as("un site sans article n'a pas de sens").isEmpty();
        assertThat(s.aCompleter()).as("deux réponses suffisent").doesNotContain("Analyse des causes (deux « pourquoi » au moins)");
    }

    @Test
    void un_identifiant_hors_liste_blanche_est_refuse() {
        assertThatThrownBy(() -> service.obtenir("../../etc/passwd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.supprimer("A3/x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.obtenir("a3-inconnue")).hasMessageContaining("introuvable");
        assertThatThrownBy(() -> new FicheA3("a3-x", "Titre", null, null, null, null, null, null, null, null,
                List.of("../x"), null, null, null, null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void l_exemple_pose_une_fiche_en_cours_dans_le_vocabulaire_du_secteur_une_seule_fois() {
        assertThat(service.amorcerExemple(SecteurExemple.NEGOCE)).isEqualTo(1);
        assertThat(service.amorcerExemple(SecteurExemple.NEGOCE)).isZero();

        SuiviA3 s = service.lister().getFirst();
        assertThat(s.fiche().titre()).isEqualTo("Ruptures répétées sur les disjoncteurs");
        assertThat(s.fiche().pourquoi()).hasSize(5);
        assertThat(s.phase()).isEqualTo(PhasePdca.DO);
        assertThat(s.contreMesures()).extracting(ActionPlan::statut)
                .containsExactly(StatutAction.FAITE, StatutAction.EN_COURS);
        assertThat(plan.lister()).hasSize(2);
    }
}
