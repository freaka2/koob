package com.koob.domaine.service;

import com.koob.domaine.modele.estimation.EstimationExpress;
import com.koob.domaine.modele.estimation.EstimationExpress.Constat;
import com.koob.domaine.modele.estimation.SaisieEstimation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ServiceEstimationTest {

    private final ServiceEstimation service = new ServiceEstimation();

    @Test
    void estime_une_fourchette_prudente_plafonnee_a_35_pourcent_du_stock() {
        // 10 M€ de CA, 55 % d'achats : 5,5 M€ consommés, soit 15 068,49 €/jour ; 2,5 M€ de stock = 165,9 jours.
        // Référence : 30 jours × 1,5 + 10 = 55 jours ; excédent = 2 500 000 − 55 × 15 068,49 = 1 671 232,88 €.
        EstimationExpress e = service.estimer(new SaisieEstimation(10e6, 2.5e6, 1200, 0.90, 30, null, null));

        assertThat(e.consommationAnnuelle()).isEqualTo(5.5e6, within(1e-6));
        assertThat(e.couvertureJours()).isEqualTo(165.909, within(1e-3));
        assertThat(e.couvertureReference()).isEqualTo(55);
        assertThat(e.rotation()).isEqualTo(2.2, within(1e-9));
        assertThat(e.excedent()).isEqualTo(1_671_232.88, within(0.01));
        assertThat(e.tresorerieBasse()).isEqualTo(501_369.86, within(0.01));
        // 60 % de l'excédent (1 002 739,73 €) dépasse le plafond de 35 % du stock.
        assertThat(e.tresorerieHaute()).isEqualTo(875_000, within(1e-6));
        assertThat(e.gainAnnuelBas()).isEqualTo(100_273.97, within(0.01));
        assertThat(e.gainAnnuelHaut()).isEqualTo(175_000, within(1e-6));
        assertThat(e.referencesEnjeu()).isEqualTo(240);
        assertThat(e.constats()).containsExactly(Constat.COUVERTURE_ELEVEE, Constat.STOCK_MAL_REPARTI);
    }

    @Test
    void ne_promet_rien_quand_la_couverture_est_deja_serree() {
        // 800 k€ de stock = 53,1 jours, sous la référence de 45 × 1,5 + 10 = 77,5 jours.
        EstimationExpress e = service.estimer(new SaisieEstimation(10e6, 800e3, 3, 0.80, 45, null, null));

        assertThat(e.excedent()).isZero();
        assertThat(e.tresorerieBasse()).isZero();
        assertThat(e.tresorerieHaute()).isZero();
        assertThat(e.gainAnnuelHaut()).isZero();
        assertThat(e.referencesEnjeu()).isEqualTo(1);
        assertThat(e.constats()).containsExactly(Constat.COUVERTURE_SERREE, Constat.SERVICE_A_SECURISER,
                Constat.DELAI_LONG);
    }

    @Test
    void applique_la_part_des_achats_et_le_taux_de_possession_saisis() {
        EstimationExpress e = service.estimer(new SaisieEstimation(4e6, 1e6, 500, null, 10, 0.5, 0.25));

        // 2 M€ consommés, 5 479,45 €/jour ; référence 25 jours ; excédent = 1 000 000 − 25 × 5 479,45.
        assertThat(e.excedent()).isEqualTo(1e6 - 25 * 2e6 / 365, within(1e-6));
        assertThat(e.tresorerieBasse()).isEqualTo(0.3 * e.excedent(), within(1e-6));
        assertThat(e.tresorerieHaute()).isEqualTo(0.35e6, within(1e-6));
        assertThat(e.gainAnnuelBas()).isEqualTo(0.25 * e.tresorerieBasse(), within(1e-6));
        // Sans taux de service saisi, pas de constat sur les ruptures.
        assertThat(e.constats()).containsExactly(Constat.COUVERTURE_ELEVEE);
    }

    @Test
    void refuse_une_saisie_absente_ou_hors_bornes() {
        assertThatThrownBy(() -> service.estimer(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SaisieEstimation(0, 1e6, 10, null, 10, null, null))
                .hasMessageContaining("Chiffre d'affaires");
        assertThatThrownBy(() -> new SaisieEstimation(Double.NaN, 1e6, 10, null, 10, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SaisieEstimation(1e6, Double.POSITIVE_INFINITY, 10, null, 10, null, null))
                .hasMessageContaining("Valeur du stock");
        assertThatThrownBy(() -> new SaisieEstimation(1e6, 1e5, 0, null, 10, null, null))
                .hasMessageContaining("références");
        assertThatThrownBy(() -> new SaisieEstimation(1e6, 1e5, 10, null, 0, null, null))
                .hasMessageContaining("Délai");
        assertThatThrownBy(() -> new SaisieEstimation(1e6, 1e5, 10, 1.2, 10, null, null))
                .hasMessageContaining("service");
        assertThatThrownBy(() -> new SaisieEstimation(1e6, 1e5, 10, null, 10, 0.99, null))
                .hasMessageContaining("achats");
        assertThatThrownBy(() -> new SaisieEstimation(1e6, 1e5, 10, null, 10, null, Double.NaN))
                .hasMessageContaining("possession");
        SaisieEstimation defauts = new SaisieEstimation(1e6, 1e5, 10, null, 10, null, null);
        assertThat(defauts.partAchats()).isEqualTo(SaisieEstimation.PART_ACHATS_DEFAUT);
        assertThat(defauts.tauxPossession()).isEqualTo(SaisieEstimation.TAUX_POSSESSION_DEFAUT);
    }
}
