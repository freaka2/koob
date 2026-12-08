package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.scenario.CoutsScenario;
import com.koob.domaine.modele.scenario.EvaluationScenario;
import com.koob.domaine.modele.scenario.Projection;
import com.koob.domaine.modele.scenario.Reseau;
import com.koob.domaine.modele.scenario.Scenario;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ServiceScenariosTest {

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final Doublures.Scenarios depot = new Doublures.Scenarios();
    private Instant maintenant = Instant.parse("2025-01-01T00:00:00Z");
    private final ServiceScenarios service = new ServiceScenarios(depot, new ServiceAnalyse(entrepot),
            new Clock() {
                @Override
                public java.time.ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(java.time.ZoneId zone) {
                    return this;
                }

                @Override
                public Instant instant() {
                    return maintenant;
                }
            });

    private void charger() {
        List<MouvementStock> mouvements = new ArrayList<>();
        for (LocalDate d = LocalDate.of(2025, 1, 6); d.isBefore(LocalDate.of(2025, 7, 1)); d = d.plusDays(1)) {
            if (d.getDayOfWeek().getValue() <= 5) {
                mouvements.add(new MouvementStock("A", "1000", null, d, TypeMouvement.CONSOMMATION, "x", BigDecimal.TEN.negate()));
            }
        }
        entrepot.remplacer(List.of(new Article("A", "1000", "A", "PC", "F", BigDecimal.TEN, new BigDecimal("3000"), 10,
                null, null)), mouvements);
    }

    @Test
    void attribue_un_identifiant_et_conserve_la_date_de_creation() {
        Scenario cree = service.enregistrer(new Scenario(null, "Possession à 25 %", null, null));
        assertThat(cree.id()).startsWith("possession-a-25-");
        assertThat(cree.parametres()).isEqualTo(ParametresAnalyse.parDefaut());

        maintenant = maintenant.plusSeconds(3600);
        Scenario modifie = service.enregistrer(new Scenario(cree.id(), "Possession à 25 % (v2)", "révisé", null));

        assertThat(modifie.creeLe()).isEqualTo(cree.creeLe());
        assertThat(modifie.modifieLe()).isAfter(cree.modifieLe());
        assertThat(service.lister()).singleElement().extracting(Scenario::libelle).isEqualTo("Possession à 25 % (v2)");
        assertThatThrownBy(() -> service.obtenir("inconnu")).hasMessageContaining("introuvable");
        assertThatThrownBy(() -> service.obtenir("../etc")).hasMessageContaining("invalide");
    }

    @Test
    void compare_les_scenarios_sur_les_memes_donnees() {
        charger();
        ParametresAnalyse d = ParametresAnalyse.parDefaut();
        var cher = new ParametresAnalyse(d.critere(), d.classesAbc(), d.classesXyz(), d.maille(), null, null, 0.40,
                d.coutCommande(), d.delaiDefautJours(), d.politiques(), d.plancherEconomique(), null, null);
        String ref = service.enregistrer(new Scenario(null, "Référence", null, d)).id();
        String alt = service.enregistrer(new Scenario(null, "Possession 40 %", null, cher)).id();

        List<EvaluationScenario> c = service.comparer(List.of(ref, alt));

        assertThat(c).extracting(EvaluationScenario::libelle).containsExactly("Référence", "Possession 40 %");
        // Le stock à date ne dépend pas des réglages ; le coût de possession, si.
        assertThat(c.get(1).synthese().valeurStockActuel()).isEqualTo(c.get(0).synthese().valeurStockActuel());
        assertThat(c.get(1).synthese().coutTotalActuel()).isGreaterThan(c.get(0).synthese().coutTotalActuel());
        assertThatThrownBy(() -> service.comparer(List.of())).hasMessageContaining("au moins un");
    }

    /** Deux sites dont les demandes hebdomadaires alternent : leur somme est constante. */
    private void chargerDeuxSites() {
        List<MouvementStock> mouvements = new ArrayList<>();
        int semaine = 0;
        for (LocalDate d = LocalDate.of(2025, 1, 6); d.isBefore(LocalDate.of(2025, 7, 1)); d = d.plusWeeks(1)) {
            boolean paire = semaine++ % 2 == 0;
            mouvements.add(new MouvementStock("A", "1", null, d, TypeMouvement.CONSOMMATION, "x", BigDecimal.valueOf(paire ? -100 : 0)));
            mouvements.add(new MouvementStock("A", "2", null, d, TypeMouvement.CONSOMMATION, "x", BigDecimal.valueOf(paire ? 0 : -100)));
            mouvements.add(new MouvementStock("B", "1", null, d, TypeMouvement.CONSOMMATION, "x", BigDecimal.valueOf(-50)));
        }
        entrepot.remplacer(List.of(
                new Article("A", "1", "A", "PC", "F1", BigDecimal.TEN, new BigDecimal("800"), 14, null, null, new BigDecimal("100"), null),
                new Article("A", "2", "A", "PC", "F1", BigDecimal.TEN, new BigDecimal("700"), 14, null, null, new BigDecimal("100"), null),
                new Article("B", "1", "B", "PC", "F2", BigDecimal.ONE, new BigDecimal("400"), 14, null, null)), mouvements);
    }

    private static ParametresAnalyse hebdo() {
        ParametresAnalyse d = ParametresAnalyse.parDefaut();
        return new ParametresAnalyse(d.critere(), d.classesAbc(), d.classesXyz(),
                com.koob.domaine.modele.analyse.Parametrage.MailleTemps.SEMAINE, null, null, 0.2, 50, 14,
                java.util.Map.of(), false, null, null);
    }

    @Test
    void retient_l_hypothese_de_volume_la_plus_precise() {
        var p = new Projection(2, List.of(
                new Projection.HypotheseVolume(null, null, 0.10),
                new Projection.HypotheseVolume("1", null, 0.0),
                new Projection.HypotheseVolume(null, "F1", 0.5),
                new Projection.HypotheseVolume("1", "F1", -0.5)));

        assertThat(p.facteur("9", "F9")).isCloseTo(1.21, within(1e-9));
        assertThat(p.facteur("1", "F9")).isEqualTo(1);
        assertThat(p.facteur("2", "F1")).isCloseTo(2.25, within(1e-9));
        assertThat(p.facteur("1", "F1")).isCloseTo(0.25, within(1e-9));
        assertThatThrownBy(() -> new Projection(30, List.of())).hasMessageContaining("horizon");
    }

    @Test
    void projette_la_demande_sans_toucher_au_stock_observe() {
        chargerDeuxSites();
        var actuel = service.evaluer(new Scenario(null, "Actuel", null, hebdo()));
        var croissance = service.evaluer(new Scenario(null, "+20 %/an F1", null, hebdo(),
                new Projection(3, List.of(new Projection.HypotheseVolume(null, "F1", 0.20))), null, null, null, null, null));

        assertThat(croissance.facteurVolume()).isGreaterThan(1).isLessThan(Math.pow(1.2, 3));
        assertThat(croissance.synthese().valeurStockActuel()).isEqualTo(actuel.synthese().valeurStockActuel());
        assertThat(croissance.synthese().valeurStockMoyenCible()).isGreaterThan(actuel.synthese().valeurStockMoyenCible());
        assertThat(croissance.surfaces().total().surfaceCible()).isGreaterThan(actuel.surfaces().total().surfaceCible());
    }

    @Test
    void regroupe_des_sites_sur_une_plateforme_et_chiffre_le_cout_complet() {
        chargerDeuxSites();
        var actuel = service.evaluer(new Scenario(null, "Actuel", null, hebdo()));
        var hub = service.evaluer(new Scenario(null, "Plateforme unique", null, hebdo(), null,
                new Reseau(java.util.Map.of("1", "HUB", "2", "HUB")), null,
                new CoutsScenario(12_000, 3_000, 250_000), null, null));

        assertThat(actuel.nbSites()).isEqualTo(2);
        assertThat(hub.nbSites()).isEqualTo(1);
        assertThat(hub.synthese().nbArticles()).isEqualTo(2); // A fusionné, B déplacé
        assertThat(hub.synthese().valeurStockActuel()).isEqualTo(actuel.synthese().valeurStockActuel());
        // Les demandes alternées se compensent : plus besoin de stock de sécurité sur A.
        assertThat(hub.synthese().valeurStockMoyenCible()).isLessThan(actuel.synthese().valeurStockMoyenCible());
        assertThat(hub.coutAnnuelTotal()).isCloseTo(hub.synthese().coutTotalCible() + hub.coutSurfaceAn() + 15_000, within(1e-6));
        assertThat(hub.investissement()).isEqualTo(250_000);
        assertThat(hub.facteurVolume()).isEqualTo(1);
    }

    @Test
    void refuse_un_regroupement_en_chaine() {
        assertThatThrownBy(() -> new Reseau(java.util.Map.of("1", "2", "2", "3"))).hasMessageContaining("site final");
        assertThat(new Reseau(java.util.Map.of("1", "1")).estVide()).isTrue();
    }
}
