package com.koob.domaine.service;

import com.koob.domaine.modele.exemple.SecteurExemple;
import com.koob.domaine.modele.historique.EvolutionAnalyse;
import com.koob.domaine.modele.historique.PointHistorique;
import com.koob.domaine.modele.suivi.Accompagnement;
import com.koob.domaine.modele.suivi.AvancementObjectif;
import com.koob.domaine.modele.suivi.CompteRendu;
import com.koob.domaine.modele.suivi.Engagement;
import com.koob.domaine.modele.suivi.IndicateurSuivi;
import com.koob.domaine.modele.suivi.Releve;
import com.koob.domaine.modele.suivi.SaisieCompteRendu;
import com.koob.domaine.modele.suivi.SaisieEngagement;
import com.koob.domaine.modele.suivi.StatutObjectif;
import com.koob.domaine.modele.suivi.SuiviAccompagnement;
import com.koob.domaine.port.entrant.SuivreHistorique;
import com.koob.domaine.port.sortant.DepotAccompagnement;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ServiceSuiviAccompagnementTest {

    private final Clock horloge = Clock.fixed(Instant.parse("2026-04-15T09:00:00Z"), ZoneOffset.UTC);
    private final List<PointHistorique> points = new ArrayList<>();
    private final Depot depot = new Depot();
    private final ServiceSuiviAccompagnement service = new ServiceSuiviAccompagnement(depot, new Historique(points), horloge);

    private static PointHistorique point(String au, double stock, double surstock, double dormant, Double service) {
        LocalDate fin = LocalDate.parse(au);
        return new PointHistorique(au, Instant.parse(au + "T12:00:00Z"), fin.minusYears(1), fin, 100, 1000, stock,
                surstock, dormant, 0, 0, 0, service, null, 90, "BONNE");
    }

    private static Map<IndicateurSuivi, Double> cibles() {
        return Map.of(IndicateurSuivi.VALEUR_STOCK, 800_000.0, IndicateurSuivi.SURSTOCK, 100_000.0,
                IndicateurSuivi.STOCK_DORMANT, 50_000.0, IndicateurSuivi.TAUX_SERVICE, 0.95);
    }

    private SaisieEngagement engagement(Releve reference) {
        return new SaisieEngagement(" Fonderie Martin ", "Aurélie", LocalDate.parse("2026-01-01"), 6, reference, cibles());
    }

    private static Releve depart() {
        return new Releve(LocalDate.parse("2025-12-31"), 1_000_000.0, 300_000.0, 80_000.0, 0.90);
    }

    @Test
    void sans_accompagnement_le_dernier_releve_est_propose_comme_reference() {
        assertThat(service.suivre().actuel()).isNull();
        points.add(point("2025-12-31", 1_000_000, 300_000, 80_000, 0.9));
        SuiviAccompagnement s = service.suivre();
        assertThat(s.engagement()).isNull();
        assertThat(s.actuel().valeurStock()).isEqualTo(1_000_000.0);
        assertThat(s.objectifs()).isEmpty();
    }

    @Test
    void l_avancement_se_mesure_de_la_reference_a_la_cible_et_se_compare_a_la_duree_ecoulee() {
        points.add(point("2025-12-31", 1_000_000, 300_000, 80_000, 0.90));
        points.add(point("2026-03-31", 900_000, 120_000, 82_000, 0.96));
        SuiviAccompagnement s = service.engager(engagement(null));

        assertThat(s.engagement().client()).isEqualTo("Fonderie Martin");
        assertThat(s.engagement().reference().au()).as("sans référence donnée, le dernier relevé").isEqualTo("2026-03-31");
        // Référence prise au dernier relevé : aucun chemin parcouru.
        assertThat(s.objectifs()).allSatisfy(o -> assertThat(o.avancement()).isIn(0.0, null));

        s = service.engager(engagement(depart()));
        assertThat(s.serie()).extracting(Releve::au).containsExactly(LocalDate.parse("2025-12-31"), LocalDate.parse("2026-03-31"));
        assertThat(s.moisEnCours()).as("données au 31 mars : troisième mois").isEqualTo(3);
        AvancementObjectif stock = objectif(s, IndicateurSuivi.VALEUR_STOCK);
        // (1 000 000 − 900 000) / (1 000 000 − 800 000) = 50 % ; au 31 mars, 89 jours sur 181 sont écoulés.
        assertThat(stock.avancement()).isCloseTo(0.5, within(1e-9));
        assertThat(stock.attendu()).isCloseTo(89.0 / 181, within(1e-9));
        assertThat(stock.statut()).isEqualTo(StatutObjectif.DANS_LA_TRAJECTOIRE);
        assertThat(objectif(s, IndicateurSuivi.SURSTOCK).avancement()).isCloseTo(0.9, within(1e-9));
        assertThat(objectif(s, IndicateurSuivi.TAUX_SERVICE).statut()).as("96 % pour 95 % visés").isEqualTo(StatutObjectif.ATTEINT);
        AvancementObjectif dormant = objectif(s, IndicateurSuivi.STOCK_DORMANT);
        assertThat(dormant.avancement()).as("le dormant a monté").isCloseTo(-2.0 / 30, within(1e-9));
        assertThat(dormant.statut()).isEqualTo(StatutObjectif.EN_RETARD);
    }

    @Test
    void statut_et_avancement_aux_limites() {
        assertThat(ServiceSuiviAccompagnement.statut(0.40, 0.49)).isEqualTo(StatutObjectif.DANS_LA_TRAJECTOIRE);
        assertThat(ServiceSuiviAccompagnement.statut(0.38, 0.49)).isEqualTo(StatutObjectif.EN_RETARD);
        assertThat(ServiceSuiviAccompagnement.statut(1.0, 0.2)).isEqualTo(StatutObjectif.ATTEINT);
        assertThat(ServiceSuiviAccompagnement.statut(null, 0.2)).isEqualTo(StatutObjectif.NON_MESURABLE);
        assertThat(ServiceSuiviAccompagnement.avancement(IndicateurSuivi.VALEUR_STOCK, 100.0, 90.0, 120.0))
                .as("une cible au-dessus de la référence n'est pas un objectif de baisse").isNull();
        assertThat(ServiceSuiviAccompagnement.avancement(IndicateurSuivi.TAUX_SERVICE, 0.9, 0.95, 0.9)).isNull();
        assertThat(ServiceSuiviAccompagnement.avancement(IndicateurSuivi.TAUX_SERVICE, null, 0.95, 0.97)).isNull();
        assertThat(ServiceSuiviAccompagnement.avancement(IndicateurSuivi.TAUX_SERVICE, 0.90, 0.95, 1.0)).isCloseTo(0.5, within(1e-9));
    }

    @Test
    void mois_en_cours_et_duree_ecoulee_sont_bornes() {
        Engagement e = new Engagement("", "", LocalDate.parse("2026-01-01"), 6, depart(), Map.of(), null, null);
        assertThat(ServiceSuiviAccompagnement.moisEnCours(e, LocalDate.parse("2025-12-31"))).isZero();
        assertThat(ServiceSuiviAccompagnement.moisEnCours(e, LocalDate.parse("2026-01-31"))).isEqualTo(1);
        assertThat(ServiceSuiviAccompagnement.moisEnCours(e, LocalDate.parse("2027-05-01"))).isEqualTo(6);
        assertThat(ServiceSuiviAccompagnement.attendu(e, LocalDate.parse("2025-11-01"))).isZero();
        assertThat(ServiceSuiviAccompagnement.attendu(e, LocalDate.parse("2026-07-01"))).isEqualTo(1.0);
        assertThat(ServiceSuiviAccompagnement.attendu(e, LocalDate.parse("2028-01-01"))).isEqualTo(1.0);
    }

    @Test
    void un_engagement_invalide_est_refuse() {
        assertThatThrownBy(() -> service.engager(engagement(null))).hasMessageContaining("Aucune référence");
        assertThatThrownBy(() -> service.engager(new SaisieEngagement("", "", null, 0, depart(), Map.of())))
                .hasMessageContaining("entre 1 et 36 mois");
        assertThatThrownBy(() -> service.engager(new SaisieEngagement("", "", null, 37, depart(), Map.of())))
                .hasMessageContaining("entre 1 et 36 mois");
        assertThatThrownBy(() -> service.engager(new SaisieEngagement("x".repeat(121), "", null, 6, depart(), Map.of())))
                .hasMessageContaining("Client trop long");
        assertThatThrownBy(() -> service.engager(new SaisieEngagement("", "", null, 6, depart(),
                Map.of(IndicateurSuivi.TAUX_SERVICE, 1.5)))).hasMessageContaining("taux entre 0 et 1");
        assertThatThrownBy(() -> service.engager(new SaisieEngagement("", "", null, 6, depart(),
                Map.of(IndicateurSuivi.VALEUR_STOCK, Double.NaN)))).hasMessageContaining("nombre positif");
        assertThatThrownBy(() -> new Releve(LocalDate.parse("2026-01-01"), -1.0, null, null, null))
                .hasMessageContaining("nombre positif");
        assertThatThrownBy(() -> new Releve(null, 1.0, null, null, null)).hasMessageContaining("daté");
        assertThat(depot.contenu).isNull();
        // Durée et début par défaut : six mois, à partir d'aujourd'hui.
        SuiviAccompagnement s = service.engager(new SaisieEngagement(null, null, null, null, depart(), null));
        assertThat(s.engagement().dureeMois()).isEqualTo(6);
        assertThat(s.engagement().debut()).isEqualTo("2026-04-15");
        assertThat(s.objectifs()).isEmpty();
    }

    @Test
    void les_comptes_rendus_se_remplacent_par_mois_et_survivent_a_un_nouvel_engagement() {
        assertThatThrownBy(() -> service.rendreCompte("2026-03", new SaisieCompteRendu("f", "c", List.of(), null)))
                .hasMessageContaining("Aucun accompagnement engagé");
        service.engager(engagement(depart()));
        service.rendreCompte("2026-02", new SaisieCompteRendu("Février", "", List.of("Un", " ", "Deux"), null));
        SuiviAccompagnement s = service.rendreCompte("2026-03", new SaisieCompteRendu("Mars", "Bien", List.of(),
                LocalDate.parse("2026-04-30")));
        assertThat(s.comptesRendus()).extracting(CompteRendu::mois).containsExactly("2026-03", "2026-02");
        assertThat(s.comptesRendus().get(1).recommandations()).as("les lignes vides sont retirées").containsExactly("Un", "Deux");
        s = service.rendreCompte("2026-02", new SaisieCompteRendu("Février revu", "", null, null));
        assertThat(s.comptesRendus()).hasSize(2);
        assertThat(s.comptesRendus().get(1).faits()).isEqualTo("Février revu");

        s = service.engager(new SaisieEngagement("Autre nom", "", LocalDate.parse("2026-01-01"), 12, depart(), cibles()));
        assertThat(s.comptesRendus()).hasSize(2);
        assertThat(s.engagement().dureeMois()).isEqualTo(12);

        s = service.supprimerCompteRendu("2026-02");
        assertThat(s.comptesRendus()).extracting(CompteRendu::mois).containsExactly("2026-03");
        service.terminer();
        assertThat(service.suivre().engagement()).isNull();
    }

    @Test
    void le_mois_d_un_compte_rendu_est_verifie_strictement() {
        service.engager(engagement(depart()));
        SaisieCompteRendu vide = new SaisieCompteRendu("", "", List.of(), null);
        for (String mauvais : Arrays.asList("2026-13", "2026-3", "26-03", "2026-03-01", "../x", "+12026-03", "1999-12", "", null)) {
            assertThatThrownBy(() -> service.rendreCompte(mauvais, vide)).as(String.valueOf(mauvais))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> service.rendreCompte("2026-03", new SaisieCompteRendu("", "", List.of("1", "2", "3", "4", "5", "6"), null)))
                .hasMessageContaining("Cinq recommandations");
        assertThatThrownBy(() -> service.rendreCompte("2026-03", new SaisieCompteRendu("x".repeat(3001), "", null, null)))
                .hasMessageContaining("Faits marquants trop long");
        assertThatThrownBy(() -> new Accompagnement("autre", depot.contenu.engagement(), List.of()))
                .hasMessageContaining("Identifiant");
    }

    @Test
    void l_exemple_engage_un_accompagnement_en_cours_avec_un_compte_rendu() {
        service.amorcerExemple(SecteurExemple.BTP);
        assertThat(depot.contenu).as("rien sans historique").isNull();
        points.add(point("2026-03-31", 900_000, 120_000, 82_000, 0.93));
        service.amorcerExemple(SecteurExemple.BTP);
        SuiviAccompagnement s = service.suivre();
        assertThat(s.engagement().client()).isEqualTo(SecteurExemple.BTP.entreprise());
        assertThat(s.engagement().debut()).isEqualTo("2025-12-01");
        assertThat(s.serie()).hasSize(2);
        assertThat(s.objectifs()).hasSize(4).allSatisfy(o -> assertThat(o.statut()).isNotEqualTo(StatutObjectif.NON_MESURABLE));
        assertThat(objectif(s, IndicateurSuivi.VALEUR_STOCK).avancement()).isBetween(0.1, 1.0);
        assertThat(s.comptesRendus()).singleElement().satisfies(c -> {
            assertThat(c.mois()).isEqualTo("2026-02");
            assertThat(c.recommandations()).first().asString().contains("aciers à béton");
        });
        Engagement avant = depot.contenu.engagement();
        service.amorcerExemple(SecteurExemple.MECANIQUE);
        assertThat(depot.contenu.engagement()).as("un accompagnement existant n'est pas remplacé").isEqualTo(avant);
    }

    private static AvancementObjectif objectif(SuiviAccompagnement s, IndicateurSuivi i) {
        return s.objectifs().stream().filter(o -> o.indicateur() == i).findFirst().orElseThrow();
    }

    private static final class Depot implements DepotAccompagnement {
        Accompagnement contenu;

        @Override public Optional<Accompagnement> lire() { return Optional.ofNullable(contenu); }
        @Override public void enregistrer(Accompagnement accompagnement) { contenu = accompagnement; }
        @Override public void supprimer() { contenu = null; }
    }

    private record Historique(List<PointHistorique> points) implements SuivreHistorique {
        @Override public Optional<PointHistorique> photographier() { throw new UnsupportedOperationException(); }
        @Override public List<PointHistorique> lister() { return List.copyOf(points); }
        @Override public EvolutionAnalyse evolution(String idAvant, String idApres) { throw new UnsupportedOperationException(); }
        @Override public void effacer() { points.clear(); }
    }
}
