package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.qualite.ControleQualite;
import com.koob.domaine.modele.qualite.Gravite;
import com.koob.domaine.modele.qualite.RapportQualite;
import com.koob.domaine.modele.qualite.RapportQualite.Niveau;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ServiceQualiteTest {

    private static final LocalDate DEBUT = LocalDate.of(2025, 1, 1);
    private static final LocalDate FIN = LocalDate.of(2025, 12, 31);

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final ServiceQualite service = new ServiceQualite(entrepot);
    private final List<Article> articles = new ArrayList<>();
    private final List<MouvementStock> mouvements = new ArrayList<>();

    /** Article complet et sain : prix, stock, délai, paramètres ERP, famille, désignation, unité. */
    private void sain(String code) {
        articles.add(new Article(code, "1000", "Article " + code, "PC", "F", new BigDecimal("10"), new BigDecimal("50"),
                20, new BigDecimal("5"), new BigDecimal("100")));
        annee(code);
    }

    /** Une réception de 100 en début d'année, puis 50 consommés en fin d'année : stock final 50 cohérent. */
    private void annee(String code) {
        mvt(code, DEBUT, TypeMouvement.RECEPTION, 100);
        mvt(code, FIN, TypeMouvement.CONSOMMATION, -50);
    }

    private void mvt(String code, LocalDate date, TypeMouvement type, double quantite) {
        mouvements.add(new MouvementStock(code, "1000", "MAG1", date, type, "x", BigDecimal.valueOf(quantite)));
    }

    private RapportQualite rapport() {
        entrepot.remplacer(articles, mouvements);
        return service.controler();
    }

    private static Map<String, ControleQualite> parCode(RapportQualite r) {
        return r.controles().stream().collect(Collectors.toMap(ControleQualite::code, c -> c));
    }

    @Test
    void sans_donnees_le_rapport_est_vide() {
        RapportQualite r = rapport();

        assertThat(r.niveau()).isEqualTo(Niveau.VIDE);
        assertThat(r.controles()).isEmpty();
        assertThat(r.nbControles()).isEqualTo(13);
    }

    @Test
    void des_donnees_completes_sont_fiables_sans_anomalie() {
        for (int i = 0; i < 10; i++) {
            sain("A" + i);
        }

        RapportQualite r = rapport();

        assertThat(r.controles()).isEmpty();
        assertThat(r.score()).isEqualTo(100);
        assertThat(r.niveau()).isEqualTo(Niveau.FIABLE);
        assertThat(r.nbArticlesSains()).isEqualTo(10);
        assertThat(r.valeurStock()).isEqualTo(5000);
        assertThat(r.du()).isEqualTo(DEBUT);
        assertThat(r.au()).isEqualTo(FIN);
    }

    @Test
    void repere_chaque_anomalie_d_article_avec_son_constat() {
        sain("SAIN");
        articles.add(new Article("PRIX", "1000", "Prix nul", "PC", "F", BigDecimal.ZERO, new BigDecimal("50"), 20,
                BigDecimal.ONE, BigDecimal.ONE));
        annee("PRIX");
        articles.add(new Article("NEG", "1000", "Négatif", "PC", "F", BigDecimal.ONE, new BigDecimal("-3"), 20,
                BigDecimal.ONE, BigDecimal.ONE));
        annee("NEG");
        // Stock final 10 après 50 consommés puis 50 reçus : il valait 10 au départ, donc −40 après la consommation.
        articles.add(new Article("INC", "1000", "Incohérent", "KG", "F", BigDecimal.ONE, new BigDecimal("10"), 20,
                BigDecimal.ONE, BigDecimal.ONE));
        mvt("INC", DEBUT, TypeMouvement.CONSOMMATION, -50);
        mvt("INC", FIN, TypeMouvement.RECEPTION, 50);
        articles.add(new Article("SANSSTOCK", "1000", "Sans stock", "PC", "F", BigDecimal.ONE, null, 20,
                BigDecimal.ONE, BigDecimal.ONE));
        annee("SANSSTOCK");
        articles.add(new Article("SANSDELAI", "1000", "Sans délai", "PC", "F", BigDecimal.ONE, new BigDecimal("50"),
                null, BigDecimal.ONE, BigDecimal.ONE));
        annee("SANSDELAI");
        articles.add(new Article("LONG", "1000", "Délai long", "PC", "F", BigDecimal.ONE, new BigDecimal("50"), 540,
                BigDecimal.ONE, BigDecimal.ONE));
        annee("LONG");
        articles.add(new Article("ZERO", "1000", "Délai nul", "PC", "F", BigDecimal.ONE, new BigDecimal("50"), 0,
                BigDecimal.ONE, BigDecimal.ONE));
        annee("ZERO");
        articles.add(new Article("DORT", "1000", "Dormant", "PC", "F", new BigDecimal("2"), new BigDecimal("7"), 20,
                BigDecimal.ONE, BigDecimal.ONE));
        articles.add(new Article("NUERP", "1000", "Sans paramètres", "PC", "F", BigDecimal.ONE, new BigDecimal("50"),
                20, null, null));
        annee("NUERP");
        articles.add(new Article("NUFAM", "1000", "Sans famille", "PC", " ", BigDecimal.ONE, new BigDecimal("50"), 20,
                BigDecimal.ONE, BigDecimal.ONE));
        annee("NUFAM");
        articles.add(new Article("NUDES", "1000", null, null, "F", BigDecimal.ONE, new BigDecimal("50"), 20,
                BigDecimal.ONE, BigDecimal.ONE));
        annee("NUDES");
        articles.add(new Article("NUUNI", "1000", "Sans unité", "", "F", BigDecimal.ONE, new BigDecimal("50"), 20,
                BigDecimal.ONE, BigDecimal.ONE));
        annee("NUUNI");

        RapportQualite r = rapport();
        Map<String, ControleQualite> c = parCode(r);

        assertThat(c.get("PRIX_NUL").articles()).extracting("code", "detail").containsExactly(
                org.assertj.core.groups.Tuple.tuple("PRIX", "prix 0 €"));
        assertThat(c.get("STOCK_NEGATIF").articles().getFirst().detail()).isEqualTo("stock de -3 PC");
        assertThat(c.get("HISTORIQUE_INCOHERENT").articles().getFirst().detail())
                .isEqualTo("stock reconstitué au plus bas : -40 KG");
        assertThat(c.get("STOCK_ABSENT").articles()).extracting("code").containsExactly("SANSSTOCK");
        assertThat(c.get("DELAI_ABSENT").articles()).extracting("code").containsExactly("SANSDELAI");
        assertThat(c.get("DELAI_ABERRANT").articles()).extracting("detail")
                .containsExactlyInAnyOrder("délai de 540 j", "délai de 0 j");
        assertThat(c.get("SANS_MOUVEMENT").articles().getFirst().detail()).isEqualTo("stock de 7 PC, aucun mouvement");
        assertThat(c.get("SANS_MOUVEMENT").valeurStock()).isEqualTo(14);
        assertThat(c.get("PARAMETRES_ERP_ABSENTS").articles()).extracting("code").containsExactly("NUERP");
        assertThat(c.get("FAMILLE_ABSENTE").articles()).extracting("code").containsExactly("NUFAM");
        assertThat(c.get("DESCRIPTION_ABSENTE").articles()).extracting("code", "detail").containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple("NUDES", "ni désignation, ni unité"),
                org.assertj.core.groups.Tuple.tuple("NUUNI", "unité absente"));

        // Sept articles ont une anomalie critique ou importante (PRIX, NEG, INC, SANSSTOCK, SANSDELAI, LONG, ZERO).
        assertThat(r.nbArticles()).isEqualTo(13);
        assertThat(r.nbArticlesSains()).isEqualTo(6);
        assertThat(r.score()).isEqualTo(46);
        assertThat(r.niveau()).isEqualTo(Niveau.INSUFFISANT);
        // Du plus grave au moins grave.
        assertThat(r.controles()).extracting(ControleQualite::gravite).isSortedAccordingTo(Enum::compareTo);
    }

    @Test
    void la_designation_seule_absente_est_signalee() {
        articles.add(new Article("X", "1000", "", "PC", "F", BigDecimal.ONE, new BigDecimal("50"), 20, BigDecimal.ONE,
                BigDecimal.ONE));
        annee("X");

        assertThat(parCode(rapport()).get("DESCRIPTION_ABSENTE").articles().getFirst().detail())
                .isEqualTo("désignation absente");
    }

    @Test
    void les_articles_d_une_anomalie_sont_tries_par_valeur_et_tronques() {
        for (int i = 0; i < 5; i++) {
            articles.add(new Article("D" + i, "1000", "Dormant", "PC", "F", BigDecimal.valueOf(i + 1L),
                    new BigDecimal("10"), 20, BigDecimal.ONE, BigDecimal.ONE));
        }
        sain("A");
        entrepot.remplacer(articles, mouvements);

        ControleQualite dormants = service.controler(2).controles().stream()
                .filter(c -> c.code().equals("SANS_MOUVEMENT")).findFirst().orElseThrow();

        assertThat(dormants.nbArticles()).isEqualTo(5);
        assertThat(dormants.valeurStock()).isEqualTo(150);
        assertThat(dormants.articles()).extracting("code").containsExactly("D4", "D3");
    }

    @Test
    void sans_aucun_mouvement_l_extraction_est_insuffisante() {
        articles.add(new Article("A", "1000", "A", "PC", "F", BigDecimal.ONE, new BigDecimal("5"), 20, BigDecimal.ONE,
                BigDecimal.ONE));

        RapportQualite r = rapport();

        assertThat(r.controles().getFirst().code()).isEqualTo("AUCUN_MOUVEMENT");
        assertThat(r.controles().getFirst().global()).isTrue();
        assertThat(r.niveau()).isEqualTo(Niveau.INSUFFISANT);
        assertThat(r.du()).isNull();
    }

    @Test
    void un_historique_court_rend_les_donnees_a_verifier() {
        for (int i = 0; i < 10; i++) {
            String code = "A" + i;
            articles.add(new Article(code, "1000", "A", "PC", "F", BigDecimal.ONE, new BigDecimal("50"), 20,
                    BigDecimal.ONE, BigDecimal.ONE));
            mvt(code, DEBUT, TypeMouvement.RECEPTION, 100);
            mvt(code, DEBUT.plusDays(89), TypeMouvement.CONSOMMATION, -50);
        }

        RapportQualite r = rapport();
        ControleQualite periode = parCode(r).get("PERIODE_COURTE");

        assertThat(periode.gravite()).isEqualTo(Gravite.IMPORTANTE);
        assertThat(periode.titre()).isEqualTo("Historique de 90 jours");
        assertThat(r.score()).isEqualTo(100);
        assertThat(r.niveau()).isEqualTo(Niveau.A_VERIFIER);
    }

    @Test
    void un_historique_de_neuf_mois_est_une_simple_information() {
        sain("A");
        mouvements.clear();
        mvt("A", DEBUT, TypeMouvement.RECEPTION, 100);
        mvt("A", DEBUT.plusDays(270), TypeMouvement.CONSOMMATION, -50);

        RapportQualite r = rapport();

        assertThat(parCode(r).get("PERIODE_COURTE").gravite()).isEqualTo(Gravite.INFORMATION);
        assertThat(r.niveau()).isEqualTo(Niveau.FIABLE);
    }

    @Test
    void sans_consommation_les_chiffres_sont_insuffisants() {
        articles.add(new Article("A", "1000", "A", "PC", "F", BigDecimal.ONE, new BigDecimal("100"), 20,
                BigDecimal.ONE, BigDecimal.ONE));
        mvt("A", DEBUT, TypeMouvement.RECEPTION, 100);
        mvt("A", FIN, TypeMouvement.RECEPTION, 0.5);
        mouvements.removeLast();
        mvt("A", FIN, TypeMouvement.AJUSTEMENT, 0);

        RapportQualite r = rapport();

        assertThat(parCode(r)).containsKey("SANS_CONSOMMATION").doesNotContainKey("SANS_RECEPTION");
        assertThat(r.niveau()).isEqualTo(Niveau.INSUFFISANT);
    }

    @Test
    void sans_reception_les_donnees_sont_a_verifier() {
        articles.add(new Article("A", "1000", "A", "PC", "F", BigDecimal.ONE, new BigDecimal("100"), 20,
                BigDecimal.ONE, BigDecimal.ONE));
        mvt("A", DEBUT, TypeMouvement.CONSOMMATION, -10);
        mvt("A", FIN, TypeMouvement.CONSOMMATION, -10);

        RapportQualite r = rapport();

        assertThat(parCode(r).get("SANS_RECEPTION").gravite()).isEqualTo(Gravite.IMPORTANTE);
        assertThat(r.niveau()).isEqualTo(Niveau.A_VERIFIER);
    }
}
