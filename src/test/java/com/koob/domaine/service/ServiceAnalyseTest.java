package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.CourbeStock;
import com.koob.domaine.modele.analyse.Parametrage.CritereAbc;
import com.koob.domaine.modele.analyse.Parametrage.Emplacement;
import com.koob.domaine.modele.analyse.Parametrage.MailleTemps;
import com.koob.domaine.modele.analyse.Parametrage.MethodeLot;
import com.koob.domaine.modele.analyse.Parametrage.PolitiqueCible;
import com.koob.domaine.modele.analyse.Parametrage.Seuil;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ServiceAnalyseTest {

    /** Janvier à juin 2025 : 26 semaines, 130 jours ouvrés. */
    private static final LocalDate DU = LocalDate.of(2024, 12, 30);
    private static final LocalDate AU = LocalDate.of(2025, 6, 29);

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final ServiceAnalyse service = new ServiceAnalyse(entrepot);

    private final List<Article> articles = new ArrayList<>();
    private final List<MouvementStock> mouvements = new ArrayList<>();

    private void article(String code, String prix, String stock, Integer delai) {
        articles.add(new Article(code, "1000", "Article " + code, "PC", "F", new BigDecimal(prix),
                stock == null ? null : new BigDecimal(stock), delai, null, null));
    }

    private void mvt(String code, LocalDate date, TypeMouvement type, double quantite) {
        mouvements.add(new MouvementStock(code, "1000", "MAG1", date, type, "x", BigDecimal.valueOf(quantite)));
    }

    /** Consommation de {@code parJour} chaque jour ouvré. */
    private void consommationReguliere(String code, double parJour) {
        for (LocalDate d = DU; !d.isAfter(AU); d = d.plusDays(1)) {
            if (d.getDayOfWeek().getValue() <= 5) {
                mvt(code, d, TypeMouvement.CONSOMMATION, -parJour);
            }
        }
    }

    private ResultatAnalyse analyser(ParametresAnalyse p) {
        entrepot.remplacer(articles, mouvements);
        return service.analyser(p);
    }

    private static ParametresAnalyse parametres(MailleTemps maille, Map<String, PolitiqueCible> politiques) {
        ParametresAnalyse d = ParametresAnalyse.parDefaut();
        return new ParametresAnalyse(CritereAbc.VALEUR, d.classesAbc(), d.classesXyz(), maille, DU, AU,
                0.20, 50, 14, politiques, false);
    }

    private static AnalyseArticle article(ResultatAnalyse r, String code) {
        return r.articles().stream().filter(a -> a.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void classe_en_abc_sur_la_part_cumulee_de_la_valeur_consommee() {
        // Valeurs consommées : A1 = 700, B1 = 200, C1 = 60, C2 = 40 (total 1 000).
        article("A1", "7", null, null);
        article("B1", "2", null, null);
        article("C1", "0.6", null, null);
        article("C2", "0.4", null, null);
        for (String code : List.of("A1", "B1", "C1", "C2")) {
            mvt(code, LocalDate.of(2025, 1, 6), TypeMouvement.CONSOMMATION, -100);
        }

        ResultatAnalyse r = analyser(parametres(MailleTemps.MOIS, Map.of()));

        assertThat(r.articles()).extracting(AnalyseArticle::code, AnalyseArticle::classeAbc)
                .contains(org.assertj.core.groups.Tuple.tuple("A1", "A"), org.assertj.core.groups.Tuple.tuple("B1", "B"),
                        org.assertj.core.groups.Tuple.tuple("C1", "C"), org.assertj.core.groups.Tuple.tuple("C2", "C"));
        assertThat(article(r, "B1").partValeurCumulee()).isCloseTo(90, within(1e-6));
        assertThat(r.pareto().getLast().partValeur()).isCloseTo(100, within(1e-6));
    }

    @Test
    void classe_en_xyz_sur_le_coefficient_de_variation_et_respecte_des_classes_personnalisees() {
        article("REG", "1", null, null);
        article("ERR", "1", null, null);
        article("DOR", "1", "10", null);
        consommationReguliere("REG", 4);
        mvt("ERR", LocalDate.of(2025, 2, 3), TypeMouvement.CONSOMMATION, -500);
        mvt("DOR", LocalDate.of(2025, 1, 6), TypeMouvement.RECEPTION, 10);
        var p = new ParametresAnalyse(CritereAbc.QUANTITE,
                List.of(new Seuil("TOP", 50.0), new Seuil("RESTE", null)),
                List.of(new Seuil("STABLE", 0.3), new Seuil("CHAOS", null)),
                MailleTemps.SEMAINE, DU, AU, 0.2, 50, 14, Map.of(), false);

        ResultatAnalyse r = analyser(p);

        assertThat(article(r, "REG").classeXyz()).isEqualTo("STABLE");
        assertThat(article(r, "REG").coefficientVariation()).isCloseTo(0, within(1e-9));
        assertThat(article(r, "ERR").classeXyz()).isEqualTo("CHAOS");
        assertThat(article(r, "ERR").coefficientVariation()).isCloseTo(Math.sqrt(26), within(1e-9)); // une seule semaine sur 26
        assertThat(article(r, "DOR").sansConsommation()).isTrue();
        assertThat(article(r, "DOR").segment()).isEqualTo("RESTECHAOS");
        assertThat(r.matrice()).hasSize(4);
    }

    @Test
    void calcule_la_cible_par_quantite_economique_et_les_gains_face_au_surstock() {
        // 4 pièces par jour ouvré, 130 jours → demande annuelle 1 000 ; prix 10 €, coût de commande 50 €, possession 20 %.
        // EOQ = √(2 × 1 000 × 50 / (0,2 × 10)) = √50 000 ≈ 223,6 → 224 pièces.
        article("P1", "10", "1000", 7);
        consommationReguliere("P1", 4);
        mvt("P1", LocalDate.of(2025, 1, 6), TypeMouvement.RECEPTION, 520);
        var politique = new PolitiqueCible("EOQ", MethodeLot.EOQ, null, 0.95, Emplacement.MAGASIN);

        ResultatAnalyse r = analyser(parametres(MailleTemps.MOIS, Map.of("AX", politique)));
        AnalyseArticle a = article(r, "P1");

        assertThat(a.segment()).isEqualTo("AX");
        assertThat(a.consommationAnnuelle()).isCloseTo(1000, within(1e-6));
        assertThat(a.cible().tailleLot()).isEqualTo(224);
        assertThat(a.cible().frequenceAn()).isCloseTo(1000 / 224.0, within(1e-9));
        // Demande parfaitement régulière par mois ? Non : les mois n'ont pas le même nombre de jours ouvrés,
        // donc un petit stock de sécurité, arrondi à l'entier.
        assertThat(a.cible().stockSecurite()).isBetween(1.0, 40.0);
        assertThat(a.stockMaxCible()).isEqualTo(a.cible().stockSecurite() + 224);
        assertThat(a.stockFinal()).isEqualTo(1000);
        assertThat(a.stockEstime()).isFalse();
        assertThat(a.gains().surstockQuantite()).isCloseTo(1000 - a.stockMaxCible(), within(1e-9));
        assertThat(a.gains().surstockValeur()).isCloseTo(a.gains().surstockQuantite() * 10, within(1e-9));
        assertThat(a.gains().economieSurstockAn()).isCloseTo(a.gains().surstockValeur() * 0.2, within(1e-9));
        // Stock reconstitué : 1 000 − (520 − 520) au départ, il décroît de 4 par jour ouvré après la réception.
        assertThat(a.actuel().stockMoyen()).isGreaterThan(1000);
        assertThat(a.actuel().tailleLot()).isEqualTo(520);
        assertThat(a.sourceLotActuel()).isEqualTo("observé");
        assertThat(a.gains().gainAnnuel()).isCloseTo(a.gains().economiePossession() + a.gains().economiePassation(), within(1e-9));
        assertThat(r.synthese().surstockValeur()).isCloseTo(a.gains().surstockValeur(), within(1e-9));
    }

    @Test
    void estime_le_stock_sans_stock_actuel_en_supposant_un_plus_bas_nul() {
        article("E1", "1", null, null);
        mvt("E1", LocalDate.of(2025, 1, 6), TypeMouvement.RECEPTION, 100);
        mvt("E1", LocalDate.of(2025, 1, 7), TypeMouvement.CONSOMMATION, -30);
        mvt("E1", LocalDate.of(2025, 1, 8), TypeMouvement.CONSOMMATION, -70);

        ResultatAnalyse r = analyser(parametres(MailleTemps.MOIS, Map.of()));

        assertThat(article(r, "E1").stockEstime()).isTrue();
        assertThat(article(r, "E1").stockFinal()).isZero();
        assertThat(r.synthese().stocksEstimes()).isTrue();
    }

    @Test
    void signale_le_stock_dormant_comme_surstock_integral() {
        article("D1", "5", "40", null);
        article("V1", "1", "0", null);
        consommationReguliere("V1", 1);

        ResultatAnalyse r = analyser(parametres(MailleTemps.MOIS, Map.of()));
        AnalyseArticle d = article(r, "D1");

        assertThat(d.gains().dormant()).isTrue();
        assertThat(d.gains().surstockValeur()).isEqualTo(200);
        assertThat(r.synthese().stockDormantValeur()).isEqualTo(200);
        assertThat(r.articles().getFirst().code()).isEqualTo("D1"); // trié par surstock
    }

    @Test
    void simule_la_politique_cible_sur_la_consommation_reelle() {
        article("P1", "10", "500", 7);
        consommationReguliere("P1", 4);
        var politique = new PolitiqueCible("Couverture 10 j", MethodeLot.COUVERTURE, 10, 0.95, Emplacement.BORD_DE_LIGNE);
        entrepot.remplacer(articles, mouvements);
        var p = parametres(MailleTemps.MOIS, Map.of("AX", politique));

        CourbeStock courbe = service.courbe(new CleArticle("P1", "1000"), p);

        assertThat(courbe.points()).hasSize((int) (AU.toEpochDay() - DU.toEpochDay() + 1));
        assertThat(courbe.nbRupturesCible()).isZero();
        assertThat(courbe.points()).allSatisfy(pt -> assertThat(pt.cible()).isLessThanOrEqualTo(courbe.stockMaxCible() + 40 + 1e-9));
        assertThat(courbe.points().getLast().actuel()).isEqualTo(500);
    }

    @Test
    void les_grandeurs_intermediaires_redonnent_la_cible_a_la_main() {
        article("P1", "10", "1000", 7);
        consommationReguliere("P1", 4);
        mvt("P1", LocalDate.of(2025, 3, 12), TypeMouvement.CONSOMMATION, -60); // un peu de variabilité
        var politique = new PolitiqueCible("EOQ", MethodeLot.EOQ, null, 0.95, Emplacement.MAGASIN);

        AnalyseArticle a = article(analyser(parametres(MailleTemps.MOIS, Map.of("AX", politique))), "P1");
        AnalyseArticle.Intermediaires i = a.intermediaires();

        assertThat(i.joursOuvres()).isEqualTo(130);
        assertThat(i.demandeJour()).isCloseTo((4 * 130 + 60) / 130.0, within(1e-9));
        assertThat(i.z()).isCloseTo(1.6449, within(1e-4));
        assertThat(i.delaiJours()).isEqualTo(7);
        assertThat(i.delaiParDefaut()).isFalse();
        assertThat(i.delaiOuvres()).isCloseTo(5, within(1e-9));
        assertThat(i.ecartTypeJour()).isCloseTo(i.ecartTypeMaille() / Math.sqrt(130.0 / i.nbMailles()), within(1e-9));
        assertThat(i.securiteBrute()).isCloseTo(i.z() * i.ecartTypeJour() * Math.sqrt(i.delaiOuvres()), within(1e-9));
        assertThat(a.cible().stockSecurite()).isEqualTo(Math.ceil(i.securiteBrute()));
        assertThat(i.quantiteEconomique()).isCloseTo(Math.sqrt(2 * a.consommationAnnuelle() * 50 / (0.2 * 10)), within(1e-9));
        assertThat(a.cible().tailleLot()).isEqualTo(Math.ceil(i.quantiteEconomique()));
        assertThat(a.pointCommande()).isCloseTo(i.demandeJour() * i.delaiOuvres() + a.cible().stockSecurite(), within(1e-9));
        assertThat(i.intervalleMoyenDemande()).isEqualTo(1.0);
        assertThat(a.demandeIrreguliere()).isFalse();
    }

    @Test
    void les_gains_reposent_sur_le_stock_simule_et_non_sur_la_formule() {
        article("P1", "10", "1000", 7);
        consommationReguliere("P1", 4);
        mvt("P1", LocalDate.of(2025, 1, 6), TypeMouvement.RECEPTION, 520);
        var politique = new PolitiqueCible("EOQ", MethodeLot.EOQ, null, 0.95, Emplacement.MAGASIN);

        ResultatAnalyse r = analyser(parametres(MailleTemps.MOIS, Map.of("AX", politique)));
        AnalyseArticle a = article(r, "P1");
        AnalyseArticle.Simulation sim = a.simulation();

        // Demande régulière : la simulation sert tout et tourne autour du stock moyen théorique.
        assertThat(sim.tauxRemplissage()).isEqualTo(1.0);
        assertThat(sim.joursRupture()).isZero();
        assertThat(sim.stockMoyenTheorique()).isEqualTo(a.cible().stockSecurite() + 224 / 2.0);
        assertThat(sim.stockMoyen()).isCloseTo(sim.stockMoyenTheorique(), within(0.15 * sim.stockMoyenTheorique()));
        assertThat(sim.nbCommandes()).isBetween(1, 4);
        // Les gains comparent le stock réel au stock simulé.
        assertThat(a.cible().stockMoyen()).isEqualTo(sim.stockMoyen());
        assertThat(a.cible().coutPossession()).isCloseTo(sim.stockMoyen() * 10 * 0.2, within(1e-9));
        assertThat(a.gains().tresorerieLiberee()).isCloseTo((a.actuel().stockMoyen() - sim.stockMoyen()) * 10, within(1e-9));
        assertThat(r.synthese().valeurStockMoyenCible()).isCloseTo(sim.stockMoyen() * 10, within(1e-9));
        assertThat(r.synthese().valeurStockMoyenCibleTheorique()).isCloseTo(sim.stockMoyenTheorique() * 10, within(1e-9));
        assertThat(r.synthese().tauxRemplissageSimule()).isEqualTo(1.0);
    }

    @Test
    void la_simulation_revele_les_ruptures_quand_la_demande_n_est_pas_normale() {
        // Petite consommation régulière et un pic de 1 000 en un jour : au plus point de commande + lot en stock,
        // bien moins que le pic. La loi normale ne le protège pas, la simulation le montre.
        article("PIC", "10", "0", 14);
        consommationReguliere("PIC", 1);
        mvt("PIC", LocalDate.of(2025, 4, 15), TypeMouvement.CONSOMMATION, -1000);
        var politique = new PolitiqueCible("EOQ", MethodeLot.EOQ, null, 0.95, Emplacement.MAGASIN);

        ResultatAnalyse r = analyser(parametres(MailleTemps.MOIS, Map.of("AZ", politique)));
        AnalyseArticle a = article(r, "PIC");

        assertThat(a.classeXyz()).isEqualTo("Z");
        assertThat(a.demandeIrreguliere()).isTrue();
        assertThat(a.stockMaxCible()).isLessThan(1000);
        assertThat(a.simulation().joursRupture()).isPositive();
        assertThat(a.simulation().tauxRemplissage()).isLessThan(0.95);
        assertThat(r.synthese().nbArticlesAvecRupture()).isEqualTo(1);
        assertThat(r.synthese().nbArticlesIrreguliers()).isEqualTo(1);
        assertThat(r.synthese().tauxRemplissageSimule()).isLessThan(0.95);
    }

    @Test
    void refuse_d_analyser_un_entrepot_vide() {
        assertThatThrownBy(() -> analyser(ParametresAnalyse.parDefaut()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("importez");
    }

    @Test
    void verifie_les_parametres() {
        assertThatThrownBy(() -> new ParametresAnalyse(null, List.of(new Seuil("A", 90.0), new Seuil("B", 80.0), new Seuil("C", null)),
                List.of(new Seuil("X", null)), null, null, null, 0.2, 50, 14, null, true))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("croissantes");
        assertThat(LoiNormale.quantile(0.95)).isCloseTo(1.644854, within(1e-6));
        assertThat(LoiNormale.quantile(0.5)).isCloseTo(0, within(1e-9));
        assertThat(ServiceAnalyse.joursOuvres(DU, AU)).isEqualTo(130);
        assertThat(DU.getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
    }
}
