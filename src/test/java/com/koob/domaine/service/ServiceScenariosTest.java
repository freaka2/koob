package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.scenario.EvaluationScenario;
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
        Scenario cree = service.enregistrer(new Scenario(null, "Possession à 25 %", null, null, null, null));
        assertThat(cree.id()).startsWith("possession-a-25-");
        assertThat(cree.parametres()).isEqualTo(ParametresAnalyse.parDefaut());

        maintenant = maintenant.plusSeconds(3600);
        Scenario modifie = service.enregistrer(new Scenario(cree.id(), "Possession à 25 % (v2)", "révisé", null, null, null));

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
                d.coutCommande(), d.delaiDefautJours(), d.politiques(), d.plancherEconomique());
        String ref = service.enregistrer(new Scenario(null, "Référence", null, d, null, null)).id();
        String alt = service.enregistrer(new Scenario(null, "Possession 40 %", null, cher, null, null)).id();

        List<EvaluationScenario> c = service.comparer(List.of(ref, alt));

        assertThat(c).extracting(EvaluationScenario::libelle).containsExactly("Référence", "Possession 40 %");
        // Le stock à date ne dépend pas des réglages ; le coût de possession, si.
        assertThat(c.get(1).synthese().valeurStockActuel()).isEqualTo(c.get(0).synthese().valeurStockActuel());
        assertThat(c.get(1).synthese().coutTotalActuel()).isGreaterThan(c.get(0).synthese().coutTotalActuel());
        assertThatThrownBy(() -> service.comparer(List.of())).hasMessageContaining("au moins un");
    }
}
