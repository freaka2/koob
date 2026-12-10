package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.Calendrier;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.prevision.BilanPrevision;
import com.koob.domaine.modele.prevision.BilanPrevision.PrevisionArticle;
import com.koob.domaine.modele.prevision.MethodePrevision;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntToDoubleFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ServicePrevisionTest {

    private static final int[] CALENDRIER = new int[48];

    static {
        for (int i = 0; i < CALENDRIER.length; i++) {
            CALENDRIER[i] = i % 12 + 1;   // janvier en premier
        }
    }

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final ServicePrevision service = new ServicePrevision(new ServiceAnalyse(entrepot));
    private final List<Article> articles = new ArrayList<>();
    private final List<MouvementStock> mouvements = new ArrayList<>();

    @Test
    void chaque_methode_se_calcule_a_la_main() {
        double[] y = {10, 20, 30, 40};

        assertThat(ServicePrevision.prevoir(MethodePrevision.MOYENNE, y, CALENDRIER, 2)).containsExactly(25, 25);
        assertThat(ServicePrevision.prevoir(MethodePrevision.MOYENNE_MOBILE, y, CALENDRIER, 1)).containsExactly(30);
        // départ à la moyenne des trois premiers mois (20), puis 0,3 × 40 + 0,7 × 20
        assertThat(ServicePrevision.lisser(y)).isCloseTo(26, within(1e-9));
        assertThat(ServicePrevision.prevoir(MethodePrevision.LISSAGE_SAISONNIER, y, CALENDRIER, 1))
                .as("moins de deux ans : pas de saisonnalité").isNull();
    }

    @Test
    void les_indices_saisonniers_viennent_des_dernieres_annees_completes() {
        int[] decale = new int[40];
        for (int i = 0; i < decale.length; i++) {
            decale[i] = (i + 10) % 12 + 1;   // la série commence en novembre
        }
        double[] y = new double[26];
        for (int i = 0; i < y.length; i++) {
            y[i] = decale[i] == 12 ? 300 : 100;
        }

        double[] indices = ServicePrevision.indicesSaisonniers(y, decale);

        // 24 derniers mois : deux décembres à 300, vingt-deux mois à 100 → moyenne 116,67
        assertThat(indices[11]).isCloseTo(300 / (2800.0 / 24), within(1e-9));
        assertThat(indices[0]).isCloseTo(100 / (2800.0 / 24), within(1e-9));
    }

    @Test
    void les_mois_trop_partiels_au_bord_de_la_periode_sont_ecartes() {
        assertThat(ServicePrevision.moisComplets(LocalDate.of(2025, 1, 2), LocalDate.of(2025, 12, 20)))
                .hasSize(11).startsWith(YearMonth.of(2025, 1)).endsWith(YearMonth.of(2025, 11));
    }

    @Test
    void le_controle_a_posteriori_ne_prevoit_qu_avec_les_mois_anterieurs() {
        double[] y = {1, 2, 3, 4, 5, 6, 7, 8, 9};

        Double[] passees = ServicePrevision.rejouer(MethodePrevision.MOYENNE_MOBILE, y, CALENDRIER);

        assertThat(passees).hasSize(9);
        assertThat(passees[5]).isNull();
        assertThat(passees[6]).isEqualTo(5.0);   // (4 + 5 + 6) / 3
        assertThat(passees[8]).isEqualTo(7.0);
    }

    /** Consommation d'un mois, posée le 10 ; trois années complètes. */
    private void article(String code, IntToDoubleFunction parMois) {
        articles.add(new Article(code, "1000", "Article " + code, "PC", "F", BigDecimal.TEN, new BigDecimal("100"), 10,
                null, null));
        YearMonth debut = YearMonth.of(2023, 1);
        for (int i = 0; i < 36; i++) {
            double q = parMois.applyAsDouble(i);
            LocalDate jour = debut.plusMonths(i).atDay(10);
            if (q > 0) {
                mouvements.add(new MouvementStock(code, "1000", "MAG1", jour, TypeMouvement.CONSOMMATION, "x",
                        BigDecimal.valueOf(-q)));
            }
        }
    }

    private BilanPrevision bilan() {
        // bornes de la période : un mouvement nul n'existe pas, on fixe donc du / au
        entrepot.remplacer(articles, mouvements);
        return service.prevision(ParametresAnalyse.parDefaut().avecCalendrier(Calendrier.AUCUN)
                .avecPeriode(LocalDate.of(2023, 1, 1), LocalDate.of(2025, 12, 31)));
    }

    private static PrevisionArticle article(BilanPrevision b, String code) {
        return b.articles().stream().filter(a -> a.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void retient_la_methode_qui_bat_la_moyenne_et_garde_la_moyenne_sinon() {
        article("SAISON", i -> i % 12 >= 5 && i % 12 <= 7 ? 400 : 100);   // été chargé
        article("TENDANCE", i -> 50 + 10 * i);
        article("PLAT", i -> 100);   // rien à prévoir : la moyenne ne se trompe jamais

        BilanPrevision b = bilan();

        assertThat(b.mois()).hasSize(36).startsWith("2023-01").endsWith("2025-12");
        assertThat(b.moisPrevus()).containsExactly("2026-01", "2026-02", "2026-03");
        assertThat(b.saisonnaliteDisponible()).isTrue();
        assertThat(b.nbArticlesEvalues()).isEqualTo(3);
        PrevisionArticle saison = article(b, "SAISON");
        assertThat(saison.retenue()).isEqualTo(MethodePrevision.LISSAGE_SAISONNIER);
        assertThat(saison.gainSurMoyenne()).isGreaterThan(0.5);
        // les mois prévus (janvier à mars) sont des mois calmes
        assertThat(saison.methodes().stream().filter(m -> m.methode() == MethodePrevision.LISSAGE_SAISONNIER)
                .findFirst().orElseThrow().prochains()).allSatisfy(v -> assertThat(v).isCloseTo(100.0, within(1.0)));
        assertThat(article(b, "TENDANCE").retenue()).isIn(MethodePrevision.MOYENNE_MOBILE, MethodePrevision.LISSAGE);
        PrevisionArticle plat = article(b, "PLAT");
        assertThat(plat.retenue()).isEqualTo(MethodePrevision.MOYENNE);
        assertThat(plat.gainSurMoyenne()).isZero();
        assertThat(b.nbArticlesMieuxQueMoyenne()).isEqualTo(2);
        BilanPrevision.BilanMethode moyenne = b.methodes().getFirst();
        assertThat(moyenne.methode()).isEqualTo(MethodePrevision.MOYENNE);
        assertThat(moyenne.ratioMoyenne()).isCloseTo(1, within(1e-9));
        assertThat(moyenne.nbRetenue()).isEqualTo(1);
        assertThat(b.articles().getFirst().code()).as("plus gros consommateur d'abord").isEqualTo("TENDANCE");
    }

    @Test
    void sans_assez_de_mois_rien_n_est_controle() {
        articles.add(new Article("A", "1000", "A", "PC", "F", BigDecimal.TEN, BigDecimal.ONE, 10, null, null));
        for (int m = 1; m <= 6; m++) {
            mouvements.add(new MouvementStock("A", "1000", "MAG1", LocalDate.of(2025, m, 10),
                    TypeMouvement.CONSOMMATION, "x", BigDecimal.valueOf(-5)));
        }
        entrepot.remplacer(articles, mouvements);

        BilanPrevision b = service.prevision(ParametresAnalyse.parDefaut().avecCalendrier(Calendrier.AUCUN));

        assertThat(b.nbArticlesEvalues()).isZero();
        assertThat(b.methodes()).allSatisfy(m -> assertThat(m.disponible()).isFalse());
    }
}
