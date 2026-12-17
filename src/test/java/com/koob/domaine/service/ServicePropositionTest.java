package com.koob.domaine.service;

import com.koob.domaine.modele.proposition.ChiffrageProposition;
import com.koob.domaine.modele.proposition.HypothesesRetour;
import com.koob.domaine.modele.proposition.LigneOffre;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicePropositionTest {

    /** 5 jours à 1 000 € (5 000 € au lancement) et un suivi à 500 € par mois pendant 6 mois (3 000 €). */
    private static final List<LigneOffre> OFFRE = List.of(new LigneOffre("Diagnostic", 5, 1000, 0, 0),
            new LigneOffre("Revue mensuelle à distance", 0, 0, 500, 6));

    @Test
    void le_retour_se_calcule_mois_par_mois() {
        // Gain annuel 48 000 € retenu à 50 % : 2 000 € par mois à partir du 4e mois.
        ChiffrageProposition c = ServiceProposition.chiffrer(OFFRE, new HypothesesRetour(0.5, 3, 12), 48_000, 100_000);

        assertThat(c.coutTotal()).isEqualTo(8_000);
        assertThat(c.lignes()).extracting(ChiffrageProposition.LigneChiffree::cout).containsExactly(5_000.0, 3_000.0);
        assertThat(c.gainAnnuelRetenu()).isEqualTo(24_000);
        assertThat(c.tresorerieRetenue()).isEqualTo(50_000);
        // Mois 6 : 6 000 € de gains pour 8 000 € de coûts ; mois 7 : 8 000 € pour 8 000 €.
        assertThat(c.cumul().get(6)).isEqualTo(new ChiffrageProposition.PointCumul(6, 6_000, 8_000));
        assertThat(c.moisRetour()).isEqualTo(7);
        // À 12 mois : 9 mois de gains (18 000 €) pour 8 000 € de coûts.
        assertThat(c.cumul()).hasSize(13);
        assertThat(c.gainsHorizon()).isEqualTo(18_000);
        assertThat(c.coutsHorizon()).isEqualTo(8_000);
        assertThat(c.gainNetHorizon()).isEqualTo(10_000);
        assertThat(c.multipleHorizon()).isEqualTo(2.25);
        assertThat(c.couvertureTresorerie()).isEqualTo(6.25);
    }

    @Test
    void les_jours_se_paient_au_lancement_et_les_forfaits_sur_leur_duree() {
        assertThat(ServiceProposition.coutsCumules(OFFRE, 0)).isEqualTo(5_000);
        assertThat(ServiceProposition.coutsCumules(OFFRE, 1)).isEqualTo(5_500);
        assertThat(ServiceProposition.coutsCumules(OFFRE, 6)).isEqualTo(8_000);
        assertThat(ServiceProposition.coutsCumules(OFFRE, 30)).isEqualTo(8_000);
        assertThat(ServiceProposition.gainsCumules(12_000, 3, 3)).isZero();
        assertThat(ServiceProposition.gainsCumules(12_000, 3, 5)).isEqualTo(2_000);
    }

    @Test
    void sans_gain_le_retour_n_est_pas_atteint_et_sans_cout_il_est_immediat() {
        ChiffrageProposition sansGain = ServiceProposition.chiffrer(OFFRE, HypothesesRetour.PAR_DEFAUT, 0, 0);
        assertThat(sansGain.moisRetour()).isNull();
        assertThat(sansGain.multipleHorizon()).isZero();
        assertThat(sansGain.couvertureTresorerie()).isZero();

        ChiffrageProposition gratuit = ServiceProposition.chiffrer(List.of(new LigneOffre("Offert", 1, 0, 0, 0)),
                HypothesesRetour.PAR_DEFAUT, 10_000, 0);
        assertThat(gratuit.moisRetour()).isZero();
        assertThat(gratuit.multipleHorizon()).isNull();
        assertThat(gratuit.couvertureTresorerie()).isNull();
    }

    @Test
    void un_retour_au_dela_de_l_horizon_est_quand_meme_trouve() {
        // 100 jours à 1 000 € = 100 000 € ; 24 000 €/an retenus dès le premier mois : couverts au 50e mois.
        ChiffrageProposition c = ServiceProposition.chiffrer(List.of(new LigneOffre("Long", 100, 1000, 0, 0)),
                new HypothesesRetour(1, 0, 12), 24_000, 0);

        assertThat(c.moisRetour()).isEqualTo(50);
        assertThat(c.gainNetHorizon()).isEqualTo(24_000 - 100_000);
        assertThat(c.cumul()).hasSize(13);
    }

    @Test
    void l_offre_et_les_hypotheses_sont_bornees() {
        ServiceProposition service = new ServiceProposition(null);
        assertThatThrownBy(() -> service.chiffrer(null, List.of(), null)).hasMessageContaining("au moins une");
        assertThatThrownBy(() -> service.chiffrer(null, Collections.nCopies(31, new LigneOffre("x", 1, 1, 0, 0)), null))
                .hasMessageContaining("Trop de prestations");
        assertThatThrownBy(() -> new LigneOffre(" ", 1, 1, 0, 0)).hasMessageContaining("libellé");
        assertThatThrownBy(() -> new LigneOffre("x", -1, 1, 0, 0)).hasMessageContaining("Jours hors bornes");
        assertThatThrownBy(() -> new LigneOffre("x", Double.NaN, 1, 0, 0)).hasMessageContaining("Jours hors bornes");
        assertThatThrownBy(() -> new LigneOffre("x", 1, Double.POSITIVE_INFINITY, 0, 0)).hasMessageContaining("Tarif");
        assertThatThrownBy(() -> new LigneOffre("x", 1, 1, 0, 61)).hasMessageContaining("Durée du forfait");
        assertThatThrownBy(() -> new LigneOffre("x".repeat(201), 1, 1, 0, 0)).hasMessageContaining("trop long");
        assertThatThrownBy(() -> new HypothesesRetour(1.2, 3, 36)).hasMessageContaining("Taux de réalisation");
        assertThatThrownBy(() -> new HypothesesRetour(0.5, 25, 36)).hasMessageContaining("Délai");
        assertThatThrownBy(() -> new HypothesesRetour(0.5, 3, 0)).hasMessageContaining("Horizon");
    }
}
