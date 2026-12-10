package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.CourbeStock;
import com.koob.domaine.modele.analyse.Parametrage.CritereAbc;
import com.koob.domaine.modele.analyse.Parametrage.CritereXyz;
import com.koob.domaine.modele.analyse.Parametrage.Emplacement;
import com.koob.domaine.modele.analyse.Parametrage.MailleTemps;
import com.koob.domaine.modele.analyse.Parametrage.MethodeLot;
import com.koob.domaine.modele.analyse.Parametrage.PolitiqueCible;
import com.koob.domaine.modele.analyse.Parametrage.Seuil;
import com.koob.domaine.modele.analyse.Calendrier;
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
    private final Doublures.Receptions receptions = new Doublures.Receptions();
    private final ServiceAnalyse service = new ServiceAnalyse(entrepot, receptions);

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
                0.20, 50, 14, politiques, false, Map.of(), null);
    }

    private static AnalyseArticle article(ResultatAnalyse r, String code) {
        return r.articles().stream().filter(a -> a.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void le_dernier_calcul_sert_tant_que_donnees_et_parametres_sont_les_memes() {
        article("A1", "10", "100", 10);
        consommationReguliere("A1", 5);
        entrepot.remplacer(articles, mouvements);
        ParametresAnalyse p = parametres(MailleTemps.SEMAINE, Map.of());

        // Sans repère de contenu, chaque appel recalcule.
        service.analyser(p);
        service.analyser(p);
        assertThat(entrepot.parcours).isEqualTo(2);

        entrepot.version = "v1";
        receptions.version = "r1";
        ResultatAnalyse premier = service.analyser(p);
        assertThat(service.analyser(parametres(MailleTemps.SEMAINE, Map.of()))).isSameAs(premier);
        assertThat(entrepot.parcours).isEqualTo(3);

        // D'autres paramètres, de nouvelles données ou de nouvelles réceptions : nouveau calcul.
        assertThat(service.analyser(parametres(MailleTemps.MOIS, Map.of()))).isNotSameAs(premier);
        entrepot.version = "v2";
        ResultatAnalyse apresImport = service.analyser(p);
        assertThat(apresImport).isNotSameAs(premier);
        receptions.version = "r2";
        assertThat(service.analyser(p)).isNotSameAs(apresImport);
        // Les mouvements ne sont relus que lorsque l'entrepôt change, pas pour d'autres paramètres ou réceptions.
        assertThat(entrepot.parcours).isEqualTo(4);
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
    void protege_une_demande_intermittente_par_le_quantile_de_la_demande_observee() {
        // 600 pièces un mois sur deux : demande intermittente (ADI ≈ 2), mal décrite par une loi normale.
        article("INT", "1", "0", 14);
        for (LocalDate d : List.of(LocalDate.of(2025, 1, 15), LocalDate.of(2025, 3, 14), LocalDate.of(2025, 5, 15))) {
            mvt("INT", d, TypeMouvement.CONSOMMATION, -600);
        }
        ParametresAnalyse sans = parametres(MailleTemps.MOIS, Map.of());
        ParametresAnalyse avec = sans.avecSecuriteEmpirique(true);

        AnalyseArticle normale = article(analyser(sans), "INT");
        AnalyseArticle empirique = article(analyser(avec), "INT");

        assertThat(normale.demandeIrreguliere()).isTrue();
        assertThat(normale.intermediaires().securiteEmpirique()).isNull();
        assertThat(normale.cible().stockSecurite()).isEqualTo(Math.ceil(normale.intermediaires().securiteBrute()));
        // Sur 14 jours, la demande observée vaut 0 ou 600 : le quantile α est 600, la moyenne ≈ 3 × 600 × 14 / 182.
        double attendu = 600 - 3 * 600 * 14.0 / 182;
        assertThat(empirique.intermediaires().securiteEmpirique()).isCloseTo(attendu, within(15.0));
        assertThat(empirique.cible().stockSecurite()).isGreaterThan(normale.cible().stockSecurite())
                .isGreaterThanOrEqualTo(empirique.intermediaires().securiteEmpirique());
        assertThat(ParametresAnalyse.parDefaut().securiteEmpirique()).isTrue();
    }

    @Test
    void croise_l_abc_des_mouvements_avec_des_tranches_de_prix() {
        // Prix 0,50 / 8 / 120 € ; nombre de sorties 10 / 5 / 1.
        article("VIS", "0.5", null, null);
        article("MOTEUR", "120", null, null);
        article("CAPOT", "8", null, null);
        for (int i = 0; i < 10; i++) {
            mvt("VIS", LocalDate.of(2025, 1, 6).plusDays(i), TypeMouvement.CONSOMMATION, -1);
        }
        for (int i = 0; i < 5; i++) {
            mvt("CAPOT", LocalDate.of(2025, 2, 3).plusDays(i), TypeMouvement.CONSOMMATION, -1);
        }
        mvt("MOTEUR", LocalDate.of(2025, 3, 3), TypeMouvement.CONSOMMATION, -1);
        ParametresAnalyse d = parametres(MailleTemps.MOIS, Map.of());
        ParametresAnalyse p = new ParametresAnalyse(CritereAbc.NB_SORTIES,
                List.of(new Seuil("A", 60.0), new Seuil("B", 95.0), new Seuil("C", null)),
                List.of(new Seuil("P", 1.0), new Seuil("M", 50.0), new Seuil("G", null)), d.maille(), d.du(), d.au(),
                d.tauxPossession(), d.coutCommande(), d.delaiDefautJours(), d.politiques(), false, Map.of(), null,
                List.of(), Calendrier.AUCUN, false, CritereXyz.PRIX_UNITAIRE);

        ResultatAnalyse r = analyser(p);

        // 10 sorties sur 16 = 62,5 % > 60 % : VIS reste en A (premier article) ; CAPOT 15/16 = 93,75 % → B.
        assertThat(r.articles()).extracting(AnalyseArticle::code, AnalyseArticle::segment).contains(
                org.assertj.core.groups.Tuple.tuple("VIS", "AP"), org.assertj.core.groups.Tuple.tuple("CAPOT", "BM"),
                org.assertj.core.groups.Tuple.tuple("MOTEUR", "CG"));
        assertThat(r.parametres().critereXyz()).isEqualTo(CritereXyz.PRIX_UNITAIRE);
        assertThat(parametres(MailleTemps.MOIS, Map.of()).critereXyz()).isEqualTo(CritereXyz.REGULARITE);
    }

    @Test
    void calcule_un_quantile_empirique_par_interpolation() {
        double[] v = {5, 1, 4, 2, 3};
        assertThat(ServiceAnalyse.quantileEmpirique(v, 0.5)).isEqualTo(3);
        assertThat(ServiceAnalyse.quantileEmpirique(v, 0.9)).isCloseTo(4.6, within(1e-9));
        assertThat(ServiceAnalyse.quantileEmpirique(v, 1.0)).isEqualTo(5);
        assertThat(v).containsExactly(5, 1, 4, 2, 3);   // tableau d'origine intact
    }

    @Test
    void respecte_le_minimum_et_le_multiple_de_commande_du_fournisseur() {
        // 10 par jour ouvré, couverture 5 jours : lot de 50 selon la méthode.
        Map<String, PolitiqueCible> couverture = Map.of("AX",
                new PolitiqueCible("Kanban", MethodeLot.COUVERTURE, 5, 0.95, Emplacement.BORD_DE_LIGNE));
        for (String code : List.of("LIBRE", "MOQ", "MULT", "LES2")) {
            consommationReguliere(code, 10);
        }
        articles.add(new Article("LIBRE", "1000", "Libre", "PC", "F", BigDecimal.ONE, null, null, null, null));
        articles.add(new Article("MOQ", "1000", "Minimum", "PC", "F", BigDecimal.ONE, null, null, null, null, null,
                null, new BigDecimal("120"), null));
        articles.add(new Article("MULT", "1000", "Multiple", "PC", "F", BigDecimal.ONE, null, null, null, null, null,
                null, null, new BigDecimal("36")));
        articles.add(new Article("LES2", "1000", "Les deux", "PC", "F", BigDecimal.ONE, null, null, null, null, null,
                null, new BigDecimal("120"), new BigDecimal("36")));
        ParametresAnalyse p = parametres(MailleTemps.MOIS, Map.of());
        p = new ParametresAnalyse(p.critere(), p.classesAbc(), p.classesXyz(), p.maille(), p.du(), p.au(),
                p.tauxPossession(), p.coutCommande(), p.delaiDefautJours(),
                Map.of("AX", couverture.get("AX"), "BX", couverture.get("AX"), "CX", couverture.get("AX")),
                false, Map.of(), null);

        ResultatAnalyse r = analyser(p);

        assertThat(article(r, "LIBRE").cible().tailleLot()).isCloseTo(50, within(1e-9));
        assertThat(article(r, "MOQ").cible().tailleLot()).isCloseTo(120, within(1e-9));
        assertThat(article(r, "MULT").cible().tailleLot()).isCloseTo(72, within(1e-9));      // 2 × 36
        assertThat(article(r, "LES2").cible().tailleLot()).isCloseTo(144, within(1e-9));     // 120 → 4 × 36
        assertThat(article(r, "LES2").intermediaires().minimumCommande()).isEqualTo(120.0);
        assertThat(article(r, "LES2").intermediaires().multipleCommande()).isEqualTo(36.0);
        assertThat(article(r, "LIBRE").intermediaires().minimumCommande()).isNull();
    }

    @Test
    void retire_les_jours_feries_et_les_fermetures_des_jours_ouvres() {
        article("A1", "1", "500", null);
        mvt("A1", LocalDate.of(2025, 1, 6), TypeMouvement.CONSOMMATION, -124);
        ParametresAnalyse semaine = parametres(MailleTemps.MOIS, Map.of());
        // Du 30/12/2024 au 29/06/2025 : 130 jours de semaine, dont 6 fériés en France
        // (1er janvier, lundi de Pâques, 1er et 8 mai, Ascension, lundi de Pentecôte).
        ParametresAnalyse france = semaine.avecCalendrier(new Calendrier("FR", List.of()));
        ParametresAnalyse conges = semaine.avecCalendrier(new Calendrier("FR", List.of(
                new Calendrier.Fermeture(LocalDate.of(2025, 2, 17), LocalDate.of(2025, 2, 21), "Hiver"))));

        assertThat(analyser(semaine).synthese().joursOuvres()).isEqualTo(130);
        ResultatAnalyse r = analyser(france);
        assertThat(r.synthese().joursOuvres()).isEqualTo(124);
        assertThat(article(r, "A1").intermediaires().demandeJour()).isCloseTo(1.0, within(1e-9));
        assertThat(analyser(conges).synthese().joursOuvres()).isEqualTo(119);
        assertThat(ParametresAnalyse.parDefaut().calendrier().pays()).isEqualTo("FR");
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
                MailleTemps.SEMAINE, DU, AU, 0.2, 50, 14, Map.of(), false, null, null);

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
    void applique_un_taux_de_service_choisi_pour_un_article_et_recalcule_le_taux_global() {
        // Demande irrégulière (une semaine forte par mois) pour avoir un stock de sécurité non nul
        article("CHER", "10", null, 30);
        article("BON", "1", null, 30);
        for (LocalDate d = DU; !d.isAfter(AU); d = d.plusDays(1)) {
            if (d.getDayOfWeek().getValue() <= 5) {
                double q = d.getDayOfMonth() <= 7 ? 40 : 5;
                mvt("CHER", d, TypeMouvement.CONSOMMATION, -q);
                mvt("BON", d, TypeMouvement.CONSOMMATION, -q);
            }
        }
        ParametresAnalyse base = parametres(MailleTemps.SEMAINE, Map.of());
        ResultatAnalyse avant = analyser(base);
        ResultatAnalyse apres = service.analyser(
                base.avecTauxServiceArticles(Map.of(ParametresAnalyse.cleArticle("CHER", "1000"), 0.99)));

        assertThat(avant.synthese().tauxServiceGlobal()).isCloseTo(0.95, within(1e-9));
        AnalyseArticle cher = article(apres, "CHER");
        assertThat(cher.tauxService()).isEqualTo(0.99);
        assertThat(cher.tauxServicePersonnalise()).isTrue();
        assertThat(cher.cible().stockSecurite()).isGreaterThan(article(avant, "CHER").cible().stockSecurite());
        assertThat(article(apres, "BON").tauxServicePersonnalise()).isFalse();
        assertThat(article(apres, "BON").cible().stockSecurite()).isEqualTo(article(avant, "BON").cible().stockSecurite());
        // Même consommation, prix 10 contre 1 : CHER pèse 10/11 du taux global
        assertThat(apres.synthese().tauxServiceGlobal()).isCloseTo((0.99 * 10 + 0.95) / 11, within(1e-9));
        assertThat(apres.synthese().nbTauxPersonnalises()).isEqualTo(1);
        // β (taux de remplissage) : au moins α, et strictement sous 100 % puisque la demande varie
        assertThat(cher.tauxRemplissage()).isBetween(0.99, 1.0).isLessThan(1.0);
        double sigmaL = cher.cible().stockSecurite() / LoiNormale.quantile(0.99); // à l'arrondi du stock de sécurité près
        assertThat(cher.tauxRemplissage()).isCloseTo(
                1 - sigmaL * LoiNormale.perte(cher.cible().stockSecurite() / sigmaL) / cher.cible().tailleLot(), within(1e-3));
        assertThat(apres.synthese().tauxRemplissageGlobal()).isBetween(apres.synthese().tauxServiceGlobal(), 1.0);
        assertThatThrownBy(() -> base.avecTauxServiceArticles(Map.of("X@1000", 1.2)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("X@1000");
    }

    @Test
    void mesure_le_service_obtenu_avec_la_gestion_actuelle() {
        // Stock initial 30 ; réception le 6/1 (veille : 30, servie à temps), stock épuisé le 7/1,
        // réception le 9/1 sur un stock vide (cycle en rupture), stock final 80.
        for (String code : List.of("OBS", "EST")) {
            article(code, "1", code.equals("OBS") ? "80" : null, null);
            mvt(code, LocalDate.of(2025, 1, 6), TypeMouvement.RECEPTION, 100);
            mvt(code, LocalDate.of(2025, 1, 7), TypeMouvement.CONSOMMATION, -130);
            mvt(code, LocalDate.of(2025, 1, 9), TypeMouvement.RECEPTION, 100);
            mvt(code, LocalDate.of(2025, 1, 10), TypeMouvement.CONSOMMATION, -20);
        }

        ResultatAnalyse r = analyser(parametres(MailleTemps.MOIS, Map.of()));

        AnalyseArticle obs = article(r, "OBS");
        assertThat(obs.cyclesEnRupture()).isEqualTo(1);
        assertThat(obs.tauxServiceObserve()).isEqualTo(0.5);
        assertThat(obs.disponibiliteObservee()).isCloseTo(128.0 / 130, within(1e-9)); // 7 et 8 janvier à zéro
        // Stock reconstitué : son plus bas est nul par construction, la mesure n'aurait pas de sens
        assertThat(article(r, "EST").tauxServiceObserve()).isNull();
        assertThat(article(r, "EST").disponibiliteObservee()).isNull();
        assertThat(r.synthese().tauxServiceObserveGlobal()).isEqualTo(0.5);
    }

    private void reception(String code, String fournisseur) {
        receptions.receptions = new ArrayList<>(receptions.receptions);
        LocalDate recue = LocalDate.of(2025, 3, 10);
        receptions.receptions.add(new com.koob.domaine.modele.appro.ReceptionAchat(code, "1000", fournisseur,
                null, recue.minusDays(14), recue.minusDays(4), recue, null));
    }

    @Test
    void le_perimetre_fournisseurs_restreint_les_articles_sans_les_reclasser() {
        article("CHER", "100", "50", 10);
        consommationReguliere("CHER", 10);
        article("MOYEN", "10", "50", 10);
        consommationReguliere("MOYEN", 10);
        article("ORPHELIN", "1", "50", 10);
        consommationReguliere("ORPHELIN", 10);
        reception("CHER", "Acier SA");
        reception("CHER", "Acier SA");
        reception("CHER", "Autre");
        reception("MOYEN", "Visserie & Co");

        ParametresAnalyse d = parametres(MailleTemps.SEMAINE, Map.of());
        ResultatAnalyse tout = analyser(d);
        ParametresAnalyse acier = new ParametresAnalyse(d.critere(), d.classesAbc(), d.classesXyz(), d.maille(), d.du(),
                d.au(), d.tauxPossession(), d.coutCommande(), d.delaiDefautJours(), d.politiques(),
                d.plancherEconomique(), Map.of(), null, List.of("Acier SA", ParametresAnalyse.SANS_FOURNISSEUR));
        ResultatAnalyse filtre = service.analyser(acier);

        // Fournisseur principal = celui qui a livré le plus de lignes ; sans réception, le fournisseur « vide »
        assertThat(filtre.articles()).extracting(AnalyseArticle::code).containsExactlyInAnyOrder("CHER", "ORPHELIN");
        assertThat(filtre.synthese().nbArticles()).isEqualTo(2);
        assertThat(filtre.matrice().stream().mapToInt(ResultatAnalyse.CelluleMatrice::nbArticles).sum()).isEqualTo(2);
        assertThat(filtre.fournisseurs()).extracting(ResultatAnalyse.AnalyseFournisseur::fournisseur)
                .containsExactly("Acier SA");
        // Les classes restent celles du portefeuille entier
        assertThat(article(filtre, "ORPHELIN").classeAbc()).isEqualTo(article(tout, "ORPHELIN").classeAbc());
        // Le choix du périmètre voit tous les fournisseurs, du plus gros stock au plus petit
        assertThat(filtre.perimetre().retenus()).containsExactly("Acier SA", "");
        assertThat(filtre.perimetre().nbArticlesTotal()).isEqualTo(3);
        assertThat(filtre.perimetre().disponibles()).extracting(ResultatAnalyse.FournisseurPerimetre::fournisseur)
                .containsExactly("Acier SA", "Visserie & Co", "");
        assertThat(tout.perimetre().retenus()).isEmpty();
        assertThat(tout.articles()).hasSize(3);
    }

    @Test
    void utilise_le_delai_reellement_observe_et_sa_variabilite() {
        // Délai ERP 10 jours ; livraisons réelles en 14, 20 et 26 jours (moyenne 20, écart-type 6)
        article("LENT", "2", null, 10);
        consommationReguliere("LENT", 10);
        for (int i = 0; i < 3; i++) {
            LocalDate recue = LocalDate.of(2025, 2 + i, 10);
            receptions.receptions = new ArrayList<>(receptions.receptions);
            receptions.receptions.add(new com.koob.domaine.modele.appro.ReceptionAchat("LENT", "1000", "Lentissimo",
                    null, recue.minusDays(14 + 6L * i), recue.minusDays(14 + 6L * i).plusDays(10), recue, null));
        }
        ParametresAnalyse avec = parametres(MailleTemps.SEMAINE, Map.of());
        ParametresAnalyse sans = new ParametresAnalyse(avec.critere(), avec.classesAbc(), avec.classesXyz(), avec.maille(),
                avec.du(), avec.au(), avec.tauxPossession(), avec.coutCommande(), avec.delaiDefautJours(),
                avec.politiques(), avec.plancherEconomique(), Map.of(), false);

        AnalyseArticle a = article(analyser(avec), "LENT");
        AnalyseArticle erp = article(service.analyser(sans), "LENT");

        AnalyseArticle.Approvisionnement appro = a.appro();
        assertThat(appro.delaiErpJours()).isEqualTo(10);
        assertThat(appro.delaiObserveJours()).isEqualTo(20);
        assertThat(appro.ecartTypeDelaiJours()).isCloseTo(6, within(1e-9));
        assertThat(appro.tauxALHeure()).isZero(); // 4, 10 et 16 jours de retard
        assertThat(appro.retardMoyenJours()).isEqualTo(10);
        assertThat(appro.prisEnCompte()).isTrue();
        assertThat(a.delaiOuvres()).isCloseTo(20 * 5.0 / 7, within(1e-9));
        // Demande parfaitement régulière : tout le stock de sécurité vient de l'aléa fournisseur,
        // z(95 %) × demande/jour × σ délai (jours ouvrés) = 1,645 × 10 × 6 × 5/7 ≈ 70,5 → 71
        assertThat(a.cible().stockSecurite()).isEqualTo(71);
        assertThat(appro.stockSecuriteAlea()).isCloseTo(1.644854 * 10 * 6 * 5 / 7.0, within(1e-3));
        assertThat(erp.appro().prisEnCompte()).isFalse();
        assertThat(erp.cible().stockSecurite()).isZero();
        assertThat(erp.delaiOuvres()).isCloseTo(10 * 5.0 / 7, within(1e-9));

        var fournisseur = analyser(avec).fournisseurs().getFirst();
        assertThat(fournisseur.fournisseur()).isEqualTo("Lentissimo");
        assertThat(fournisseur.nbLivraisons()).isEqualTo(3);
        assertThat(fournisseur.delaiErpJours()).isEqualTo(10);
        assertThat(fournisseur.valeurStockSecuriteAlea()).isCloseTo(appro.stockSecuriteAlea() * 2, within(1e-6));
    }

    @Test
    void verifie_les_parametres() {
        assertThatThrownBy(() -> new ParametresAnalyse(null, List.of(new Seuil("A", 90.0), new Seuil("B", 80.0), new Seuil("C", null)),
                List.of(new Seuil("X", null)), null, null, null, 0.2, 50, 14, null, true, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("croissantes");
        assertThat(LoiNormale.quantile(0.95)).isCloseTo(1.644854, within(1e-6));
        assertThat(LoiNormale.quantile(0.5)).isCloseTo(0, within(1e-9));
        assertThat(LoiNormale.repartition(1.644854)).isCloseTo(0.95, within(1e-6));
        assertThat(LoiNormale.repartition(-1.0)).isCloseTo(0.158655, within(1e-6));
        assertThat(LoiNormale.perte(0)).isCloseTo(0.398942, within(1e-6));
        assertThat(LoiNormale.perte(2)).isCloseTo(0.008491, within(1e-6));
        assertThat(ServiceAnalyse.joursOuvres(DU, AU)).isEqualTo(130);
        assertThat(DU.getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
    }
}
