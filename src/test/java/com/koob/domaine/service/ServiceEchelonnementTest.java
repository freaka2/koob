package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.Calendrier;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.echelonnement.ActionEcheance;
import com.koob.domaine.modele.echelonnement.Ajustement;
import com.koob.domaine.modele.echelonnement.Echelonnement;
import com.koob.domaine.modele.echelonnement.LigneEchelonnement;
import com.koob.domaine.modele.echelonnement.OptionsEchelonnement;
import com.koob.domaine.modele.echelonnement.PlanEchelonnement;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ServiceEchelonnementTest {

    private static final LocalDate DU = LocalDate.of(2025, 1, 6);
    /** Un vendredi : le premier jour ouvré projeté est le lundi 30 juin. */
    private static final LocalDate AU = LocalDate.of(2025, 6, 27);
    private static final CleArticle P = new CleArticle("P", "1000");

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final Doublures.CommandesOuvertes commandes = new Doublures.CommandesOuvertes();
    private final ServiceEchelonnement service = new ServiceEchelonnement(new ServiceAnalyse(entrepot), commandes);

    /** Article consommé 10 par jour ouvré sur la période, avec le stock donné en fin de période. */
    private ParametresAnalyse article(String stock) {
        List<MouvementStock> mouvements = new ArrayList<>();
        for (LocalDate d = DU; !d.isAfter(AU); d = d.plusDays(1)) {
            if (d.getDayOfWeek().getValue() <= 5) {
                mouvements.add(new MouvementStock("P", "1000", "MAG1", d, TypeMouvement.CONSOMMATION, "x", BigDecimal.valueOf(-10)));
            }
        }
        entrepot.remplacer(List.of(new Article("P", "1000", "Article P", "PC", "F", BigDecimal.TEN, new BigDecimal(stock),
                7, null, null)), mouvements);
        // Sans jours fériés : les dates attendues se comptent du lundi au vendredi.
        return ParametresAnalyse.parDefaut().avecCalendrier(Calendrier.AUCUN);
    }

    private static CommandeOuverte echeance(String commande, LocalDate date, int quantite) {
        return new CommandeOuverte("P", "1000", "ACME", commande, "10", BigDecimal.valueOf(quantite), date, null);
    }

    private static LigneEchelonnement ligne(Echelonnement e, String commande) {
        return e.lignes().stream().filter(l -> l.commande().equals(commande)).findFirst().orElseThrow();
    }

    @Test
    void annule_ce_qui_n_a_pas_de_besoin_sur_l_horizon_mais_garde_la_zone_figee() {
        ParametresAnalyse p = article("1000");     // 100 jours ouvrés de consommation
        commandes.commandes = List.of(echeance("A", AU.plusDays(3), 100),
                echeance("B", ServicePilotage.plusJoursOuvres(AU, 10), 2000),
                echeance("C", ServicePilotage.plusJoursOuvres(AU, 15), 2000));

        Echelonnement e = service.article(P, p, new OptionsEchelonnement(5, 2, true, true, 60), List.of());

        assertThat(e.consommationJour()).isCloseTo(10, within(0.01));
        assertThat(ligne(e, "A").action()).isEqualTo(ActionEcheance.FIGEE);
        assertThat(ligne(e, "B").action()).isEqualTo(ActionEcheance.ANNULER);
        assertThat(ligne(e, "C").action()).isEqualTo(ActionEcheance.ANNULER);
        assertThat(ligne(e, "C").nouvelleQuantite()).isZero();
        assertThat(e.valeurAnnulee()).isCloseTo(40_000, within(0.01));
        assertThat(e.tresorerieLiberee()).isPositive();
        assertThat(e.apres().joursRupture()).isZero();
        assertThat(e.nbModifiees()).isEqualTo(2);
    }

    @Test
    void sans_annulation_permise_reporte_en_fin_d_horizon() {
        ParametresAnalyse p = article("1000");
        commandes.commandes = List.of(echeance("B", ServicePilotage.plusJoursOuvres(AU, 10), 2000));

        Echelonnement e = service.article(P, p, new OptionsEchelonnement(5, 2, false, false, 60), List.of());

        LigneEchelonnement b = ligne(e, "B");
        assertThat(b.action()).isEqualTo(ActionEcheance.DECALER);
        assertThat(b.nouvelleDate()).isEqualTo(ServicePilotage.plusJoursOuvres(AU, 60));
        assertThat(b.nouvelleQuantite()).isEqualTo(2000);
    }

    @Test
    void decale_une_livraison_trop_tot_au_jour_du_besoin_et_la_reduit_au_maximum_absorbable() {
        ParametresAnalyse p = article("300");
        commandes.commandes = List.of(echeance("B", ServicePilotage.plusJoursOuvres(AU, 6), 5000));

        Echelonnement e = service.article(P, p, OptionsEchelonnement.DEFAUT, List.of());

        LigneEchelonnement b = ligne(e, "B");
        assertThat(b.action()).isEqualTo(ActionEcheance.REDUIRE);
        assertThat(b.nouvelleDate()).isAfter(b.dateActuelle());
        // Le jour de l'arrivée, le stock ne dépasse pas le maximum cible.
        assertThat(e.apres().pic()).isLessThanOrEqualTo(Math.max(300, e.stockMax()) + 1e-6);
        assertThat(b.nouvelleQuantite()).isLessThan(5000).isPositive();
        assertThat(e.valeurReduite()).isCloseTo((5000 - b.nouvelleQuantite()) * 10, within(0.01));
        assertThat(e.besoinNonCouvert()).isNotNull();
        assertThat(e.conseil()).contains("Prochaine commande");
    }

    @Test
    void avance_une_livraison_qui_arriverait_apres_la_rupture() {
        ParametresAnalyse p = article("200");     // 20 jours ouvrés de stock
        commandes.commandes = List.of(echeance("B", ServicePilotage.plusJoursOuvres(AU, 60), 200));

        Echelonnement e = service.article(P, p, new OptionsEchelonnement(5, 2, false, true, 260), List.of());

        LigneEchelonnement b = ligne(e, "B");
        assertThat(b.action()).isEqualTo(ActionEcheance.AVANCER);
        assertThat(b.nouvelleDate()).isBefore(b.dateActuelle());
        assertThat(e.apres().joursRupture()).isLessThan(e.avant().joursRupture());
    }

    @Test
    void applique_les_ajustements_de_l_utilisateur_sauf_sur_les_echeances_figees() {
        ParametresAnalyse p = article("300");
        commandes.commandes = List.of(echeance("A", AU.plusDays(3), 100),
                echeance("B", ServicePilotage.plusJoursOuvres(AU, 6), 5000));
        LocalDate date = ServicePilotage.plusJoursOuvres(AU, 30);

        Echelonnement e = service.article(P, p, OptionsEchelonnement.DEFAUT,
                List.of(new Ajustement(0, date, 0), new Ajustement(1, date, 400)));

        assertThat(ligne(e, "A").action()).isEqualTo(ActionEcheance.FIGEE);
        assertThat(ligne(e, "A").ajustee()).isFalse();
        LigneEchelonnement b = ligne(e, "B");
        assertThat(b.ajustee()).isTrue();
        assertThat(b.nouvelleDate()).isEqualTo(date);
        assertThat(b.nouvelleQuantite()).isEqualTo(400);
        assertThat(b.action()).isEqualTo(ActionEcheance.REDUIRE);
    }

    @Test
    void le_plan_liste_les_articles_avec_commandes_et_ce_que_le_reechelonnement_rapporte() {
        ParametresAnalyse p = article("1000");
        commandes.commandes = List.of(echeance("B", ServicePilotage.plusJoursOuvres(AU, 10), 2000));

        PlanEchelonnement plan = service.plan(p, new OptionsEchelonnement(5, 2, true, true, 60));

        assertThat(plan.commandesChargees()).isTrue();
        assertThat(plan.au()).isEqualTo(AU);
        assertThat(plan.articles()).singleElement().satisfies(s -> {
            assertThat(s.nbAnnulees()).isEqualTo(1);
            assertThat(s.valeurOuverte()).isCloseTo(20_000, within(0.01));
            assertThat(s.lignes()).hasSize(1);
        });
        assertThat(plan.valeurAnnulee()).isCloseTo(20_000, within(0.01));
    }

    @Test
    void compte_les_jours_ouvres_et_ramene_week_ends_et_retards() {
        assertThat(ServiceEchelonnement.indice(AU, AU.minusDays(10))).isEqualTo(1);   // en retard
        assertThat(ServiceEchelonnement.indice(AU, LocalDate.of(2025, 6, 28))).isEqualTo(1); // samedi → lundi
        assertThat(ServiceEchelonnement.indice(AU, LocalDate.of(2025, 6, 30))).isEqualTo(1);
        assertThat(ServiceEchelonnement.indice(AU, LocalDate.of(2025, 7, 4))).isEqualTo(5);
        assertThat(ServiceEchelonnement.indice(AU, LocalDate.of(2025, 7, 5))).isEqualTo(6);  // samedi → lundi 7
        assertThat(ServiceEchelonnement.projeter(100, 10, new double[]{0, 0, 50, 0}, 3)).containsExactly(100, 90, 130, 120);
    }

    @Test
    void une_quantite_reduite_respecte_le_minimum_et_le_multiple_de_commande() {
        var contraintes = new AnalyseArticle.Intermediaires(130, 10, 6, 0, 0, 14, false, 10, 1.645, null, 0, 50, 1.0,
                120.0, 36.0, null);
        assertThat(ServiceEchelonnement.contraindre(0, contraintes)).isZero();             // annulée : reste annulée
        assertThat(ServiceEchelonnement.contraindre(40, contraintes)).isEqualTo(144);      // 120 → 4 × 36
        assertThat(ServiceEchelonnement.contraindre(150, contraintes)).isEqualTo(180);     // 5 × 36
        assertThat(ServiceEchelonnement.contraindre(40, null)).isEqualTo(40);
    }
}
