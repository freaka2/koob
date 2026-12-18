package com.koob.domaine.service;

import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.modele.plan.BilanActions;
import com.koob.domaine.modele.plan.Rituel;
import com.koob.domaine.modele.plan.SaisieAction;
import com.koob.domaine.modele.plan.StatutAction;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicePlanActionsTest {

    /** Lundi 2 mars 2026. */
    private static final LocalDate LUNDI = LocalDate.of(2026, 3, 2);

    private final Doublures.Actions depot = new Doublures.Actions();
    private final MutableClock horloge = new MutableClock(Instant.parse("2026-03-02T09:00:00Z"));
    private final ServicePlanActions service = new ServicePlanActions(depot, horloge);

    private static SaisieAction saisie(String titre, String responsable, LocalDate echeance) {
        return new SaisieAction(titre, responsable, echeance, Rituel.QUOTIDIEN, null, null, null, null);
    }

    @Test
    void garde_quoi_qui_et_pour_quand() {
        ActionPlan a = service.ajouter(new SaisieAction("  Relancer le fournisseur des roulements  ", " Julie ",
                LUNDI.plusDays(2), Rituel.QUOTIDIEN, " 200580 ", "1000", null, null));

        assertThat(a.titre()).isEqualTo("Relancer le fournisseur des roulements");
        assertThat(a.responsable()).isEqualTo("Julie");
        assertThat(a.statut()).isEqualTo(StatutAction.A_FAIRE);
        assertThat(a.code()).isEqualTo("200580");
        assertThat(a.site()).isEqualTo("1000");
        assertThat(a.commentaire()).isEmpty();
        assertThat(a.faiteLe()).isNull();
        assertThat(a.id()).startsWith("action-relancer-le-fournisseur-");
        assertThat(depot.obtenir(a.id())).contains(a);
    }

    @Test
    void sans_rituel_ni_article_l_action_est_generale() {
        ActionPlan a = service.ajouter(new SaisieAction("Ranger l'allée C", null, null, null, "", "1000", null,
                null));

        assertThat(a.rituel()).isEqualTo(Rituel.AUTRE);
        assertThat(a.site()).as("un site sans article n'a pas de sens").isEmpty();
        assertThat(a.enRetard(LUNDI.plusYears(1))).as("sans échéance, jamais en retard").isFalse();
    }

    @Test
    void les_actions_ouvertes_viennent_d_abord_de_la_plus_pressee_a_la_plus_lointaine() {
        ActionPlan lointaine = service.ajouter(saisie("Lointaine", "A", LUNDI.plusDays(30)));
        ActionPlan sansDate = service.ajouter(saisie("Sans date", "A", null));
        ActionPlan close = service.ajouter(saisie("Close", "A", LUNDI.minusDays(10)));
        service.changerStatut(close.id(), StatutAction.FAITE);
        ActionPlan retard = service.ajouter(saisie("En retard", "A", LUNDI.minusDays(2)));
        ActionPlan demain = service.ajouter(saisie("Demain", "A", LUNDI.plusDays(1)));

        assertThat(service.lister()).extracting(ActionPlan::id)
                .containsExactly(retard.id(), demain.id(), lointaine.id(), sansDate.id(), close.id());
    }

    @Test
    void une_action_faite_garde_son_jour_de_cloture() {
        ActionPlan a = service.ajouter(saisie("Compter l'allée C", "Paul", LUNDI.plusDays(1)));
        ActionPlan faite = service.changerStatut(a.id(), StatutAction.FAITE);
        assertThat(faite.faiteLe()).isEqualTo(LUNDI);
        assertThat(faite.faiteALHeure()).isTrue();

        // Modifiée deux jours plus tard (commentaire), elle reste faite le lundi.
        horloge.avancer(Duration.ofDays(2));
        ActionPlan commentee = service.modifier(a.id(), new SaisieAction("Compter l'allée C", "Paul",
                LUNDI.plusDays(1), null, null, null, "12 écarts trouvés", null));
        assertThat(commentee.statut()).isEqualTo(StatutAction.FAITE);
        assertThat(commentee.faiteLe()).isEqualTo(LUNDI);
        assertThat(commentee.rituel()).isEqualTo(Rituel.QUOTIDIEN);
        assertThat(commentee.creeLe()).isEqualTo(a.creeLe());

        // Rouverte, elle perd son jour de clôture ; refaite, elle prend le nouveau jour.
        assertThat(service.changerStatut(a.id(), StatutAction.EN_COURS).faiteLe()).isNull();
        ActionPlan refaite = service.changerStatut(a.id(), StatutAction.FAITE);
        assertThat(refaite.faiteLe()).isEqualTo(LUNDI.plusDays(2));
        assertThat(refaite.faiteALHeure()).isFalse();
    }

    @Test
    void le_bilan_compte_retards_semaine_et_tenue_des_echeances() {
        // Ouvertes : une en retard (Julie), une aujourd'hui et une dimanche (dans la semaine), une lointaine.
        service.ajouter(saisie("Retard", "Julie", LUNDI.minusDays(1)));
        service.ajouter(saisie("Aujourd'hui", "Paul", LUNDI));
        service.ajouter(saisie("Dimanche", "Paul", LUNDI.plusDays(6)));
        service.ajouter(saisie("Lundi prochain", "", LUNDI.plusDays(7)));
        // Faites dans les 30 jours : deux à l'heure, une en retard, une sans échéance (hors taux).
        horloge.avancer(Duration.ofDays(-10));
        ActionPlan aLHeure1 = service.ajouter(saisie("Faite 1", "Julie", LUNDI.minusDays(5)));
        ActionPlan aLHeure2 = service.ajouter(saisie("Faite 2", "Julie", LUNDI.minusDays(10)));
        ActionPlan tard = service.ajouter(saisie("Faite tard", "Julie", LUNDI.minusDays(12)));
        ActionPlan sansDate = service.ajouter(saisie("Faite sans date", "Julie", null));
        for (ActionPlan a : new ActionPlan[] {aLHeure1, aLHeure2, tard, sansDate}) {
            service.changerStatut(a.id(), StatutAction.FAITE);
        }
        // Faite il y a plus de 30 jours : hors période.
        horloge.avancer(Duration.ofDays(-30));
        service.changerStatut(service.ajouter(saisie("Ancienne", "Julie", LUNDI.minusDays(60))).id(),
                StatutAction.FAITE);
        // Abandonnée : ni ouverte, ni faite.
        service.changerStatut(service.ajouter(saisie("Abandonnée", "Julie", LUNDI.minusDays(50))).id(),
                StatutAction.ABANDONNEE);
        horloge.avancer(Duration.ofDays(40));

        BilanActions b = service.bilan();

        assertThat(b.jour()).isEqualTo(LUNDI);
        assertThat(b.nbOuvertes()).isEqualTo(4);
        assertThat(b.nbEnRetard()).isEqualTo(1);
        assertThat(b.nbAEcheanceSemaine()).isEqualTo(2);
        assertThat(b.nbFaitesPeriode()).isEqualTo(4);
        assertThat(b.tauxTenue()).isEqualTo(2.0 / 3);
        assertThat(b.responsables()).containsExactly(
                new BilanActions.Charge("Julie", 1, 1),
                new BilanActions.Charge("Paul", 2, 0),
                new BilanActions.Charge("", 1, 0));
    }

    @Test
    void sans_action_faite_la_tenue_n_est_pas_mesuree() {
        service.ajouter(saisie("Ouverte", "Julie", null));

        assertThat(service.bilan().tauxTenue()).isNull();
    }

    @Test
    void l_exemple_ne_s_ajoute_qu_a_un_plan_vide() {
        assertThat(service.amorcerExemple()).isEqualTo(5);
        BilanActions b = service.bilan();
        assertThat(b.nbOuvertes()).isEqualTo(4);
        assertThat(b.nbEnRetard()).isEqualTo(1);
        assertThat(b.tauxTenue()).isEqualTo(1.0);

        assertThat(service.amorcerExemple()).isZero();
        assertThat(service.lister()).hasSize(5);
    }

    @Test
    void l_exemple_prend_le_vocabulaire_du_secteur() {
        service.amorcerExemple(com.koob.domaine.modele.exemple.SecteurExemple.BTP);
        assertThat(service.lister()).extracting(ActionPlan::titre)
                .contains("Relancer le fournisseur des aciers à béton : deux livraisons en retard cette semaine",
                        "Mettre à jour le tableau d'indicateurs du dépôt")
                .noneMatch(t -> t.contains("roulements") || t.contains("atelier"));
    }

    @Test
    void deux_actions_au_meme_instant_ont_chacune_leur_identifiant() {
        ActionPlan une = service.ajouter(saisie("Même titre", "A", null));
        ActionPlan autre = service.ajouter(saisie("Même titre", "A", null));

        assertThat(autre.id()).isNotEqualTo(une.id()).startsWith(une.id());
        service.supprimer(une.id());
        assertThat(service.lister()).containsExactly(autre);
    }

    @Test
    void refuse_une_action_vide_trop_longue_ou_inconnue() {
        assertThatThrownBy(() -> service.ajouter(saisie("  ", "A", null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ce qu'il faut faire");
        assertThatThrownBy(() -> service.ajouter(saisie(null, "A", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ajouter(saisie("x".repeat(ActionPlan.LONGUEUR_TITRE_MAX + 1), "A", null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("trop longue");
        assertThatThrownBy(() -> service.ajouter(saisie("Titre", "x".repeat(ActionPlan.LONGUEUR_RESPONSABLE_MAX + 1),
                null))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("responsable");
        assertThatThrownBy(() -> service.ajouter(new SaisieAction("Titre", "A", null, null, null, null,
                "x".repeat(ActionPlan.LONGUEUR_COMMENTAIRE_MAX + 1), null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Commentaire");
        assertThatThrownBy(() -> service.changerStatut("action-inconnue", StatutAction.FAITE))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("introuvable");
        ActionPlan a = service.ajouter(saisie("Titre", "A", null));
        assertThatThrownBy(() -> service.changerStatut(a.id(), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Statut");
        assertThatThrownBy(() -> service.supprimer("../../etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Horloge qu'on avance (ou recule) à la main. */
    private static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void avancer(Duration duree) {
            instant = instant.plus(duree);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
