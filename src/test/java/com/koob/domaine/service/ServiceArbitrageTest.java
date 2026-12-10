package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.Calendrier;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.arbitrage.ArbitrageService;
import com.koob.domaine.modele.arbitrage.ArbitrageService.CourbeArbitrage;
import com.koob.domaine.modele.arbitrage.ArbitrageService.PointArbitrage;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ServiceArbitrageTest {

    private static final LocalDate DU = LocalDate.of(2025, 1, 6);
    private static final LocalDate AU = LocalDate.of(2025, 6, 27);

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final ServiceAnalyse analyse = new ServiceAnalyse(entrepot);
    private final ServiceArbitrage service = new ServiceArbitrage(analyse);

    /** Trois articles de demande irrégulière (une semaine sur deux plus forte), de valeurs très différentes. */
    private ParametresAnalyse donnees() {
        List<Article> articles = new ArrayList<>();
        List<MouvementStock> mouvements = new ArrayList<>();
        String[][] defs = {{"GROS", "100"}, {"MOYEN", "10"}, {"PETIT", "1"}};
        for (String[] def : defs) {
            articles.add(new Article(def[0], "1000", def[0], "PC", "F", new BigDecimal(def[1]), BigDecimal.valueOf(100), 10,
                    null, null));
            int n = 0;
            for (LocalDate d = DU; !d.isAfter(AU); d = d.plusDays(1)) {
                if (d.getDayOfWeek().getValue() <= 5) {
                    int q = (n++ / 5) % 2 == 0 ? 4 : 16 + (n % 7);
                    mouvements.add(new MouvementStock(def[0], "1000", "MAG1", d, TypeMouvement.CONSOMMATION, "x",
                            BigDecimal.valueOf(-q)));
                }
            }
        }
        entrepot.remplacer(articles, mouvements);
        return ParametresAnalyse.parDefaut().avecCalendrier(Calendrier.AUCUN);
    }

    @Test
    void le_remplissage_suit_la_fonction_de_perte() {
        // z = 0 : G(0) = 1/√(2π) ≈ 0,398942 ; β = 1 − 10 × 0,398942 / 100
        assertThat(ServiceArbitrage.remplissage(0, 10, 100)).isCloseTo(0.960106, within(1e-5));
        assertThat(ServiceArbitrage.remplissage(1.5, 0, 100)).isEqualTo(1);
        assertThat(ServiceArbitrage.remplissage(1.5, 10, 0)).isZero();
        assertThat(ServiceArbitrage.remplissage(-3, 1000, 1)).isZero();
    }

    @Test
    void chaque_point_est_la_somme_des_stocks_de_securite_au_taux_essaye() {
        ParametresAnalyse p = donnees();
        List<AnalyseArticle> articles = analyse.analyser(p).articles();

        ArbitrageService a = service.arbitrage(p);

        assertThat(a.taux()).isEqualTo(ServiceArbitrage.TAUX);
        assertThat(a.classes()).extracting(CourbeArbitrage::classe).containsExactly("A", "B", "C");
        assertThat(a.tauxPossession()).isEqualTo(0.20);
        CourbeArbitrage ensemble = a.ensemble();
        assertThat(ensemble.classe()).isEqualTo(ServiceArbitrage.ENSEMBLE);
        assertThat(ensemble.nbArticles()).isEqualTo(3);
        assertThat(a.classes().stream().mapToInt(CourbeArbitrage::nbArticles).sum()).isEqualTo(3);

        PointArbitrage p95 = ensemble.points().get(ServiceArbitrage.TAUX.indexOf(0.95));
        assertThat(p95.z()).isCloseTo(1.6449, within(1e-3));
        double attendu = articles.stream().mapToDouble(x -> 1.6449 * x.ecartTypeDelai() * x.prix()).sum();
        assertThat(p95.valeurSecurite()).isCloseTo(attendu, within(attendu * 1e-3));
        double moyen = articles.stream()
                .mapToDouble(x -> (p95.z() * x.ecartTypeDelai() + x.cible().tailleLot() / 2) * x.prix()).sum();
        assertThat(p95.valeurStockMoyen()).isCloseTo(moyen, within(1e-6));
        assertThat(p95.coutPossessionAn()).isCloseTo(moyen * 0.20, within(1e-6));
        assertThat(p95.tauxRemplissage()).isBetween(0.0, 1.0);
    }

    @Test
    void chaque_point_de_service_coute_plus_cher_que_le_precedent() {
        CourbeArbitrage ensemble = service.arbitrage(donnees()).ensemble();
        List<PointArbitrage> points = ensemble.points();

        assertThat(points.getFirst().coutMarginalPoint()).isNull();
        for (int i = 1; i < points.size(); i++) {
            assertThat(points.get(i).valeurSecurite()).isGreaterThan(points.get(i - 1).valeurSecurite());
            assertThat(points.get(i).tauxRemplissage()).isGreaterThanOrEqualTo(points.get(i - 1).tauxRemplissage());
            if (i > 1) {
                assertThat(points.get(i).coutMarginalPoint()).isGreaterThan(points.get(i - 1).coutMarginalPoint());
            }
        }
        PointArbitrage p98 = points.get(ServiceArbitrage.TAUX.indexOf(0.98));
        PointArbitrage p97 = points.get(ServiceArbitrage.TAUX.indexOf(0.97));
        assertThat(p98.coutMarginalPoint()).isCloseTo(p98.valeurSecurite() - p97.valeurSecurite(), within(1e-6));
    }

    @Test
    void le_point_actuel_reprend_la_consigne_et_la_securite_de_l_analyse() {
        ParametresAnalyse p = donnees();
        List<AnalyseArticle> articles = analyse.analyser(p).articles();

        CourbeArbitrage a = service.arbitrage(p).classes().getFirst();

        List<AnalyseArticle> classeA = articles.stream().filter(x -> x.classeAbc().equals("A")).toList();
        assertThat(a.nbArticles()).isEqualTo(classeA.size());
        assertThat(a.tauxActuel()).isCloseTo(ServiceAnalyse.moyennePonderee(classeA, AnalyseArticle::tauxService), within(1e-9));
        assertThat(a.valeurSecuriteActuelle()).isCloseTo(
                classeA.stream().mapToDouble(x -> x.cible().stockSecurite() * x.prix()).sum(), within(1e-6));
        assertThat(a.valeurConsommation()).isPositive();
        assertThat(a.remplissageActuel()).isNotNull();
    }

    @Test
    void une_classe_vide_garde_ses_points_a_zero() {
        CourbeArbitrage vide = ServiceArbitrage.courbe("Z", List.of(), 0.2);

        assertThat(vide.nbArticles()).isZero();
        assertThat(vide.tauxActuel()).isNull();
        assertThat(vide.points()).allSatisfy(pt -> {
            assertThat(pt.valeurSecurite()).isZero();
            assertThat(pt.tauxRemplissage()).isNull();
        });
    }
}
