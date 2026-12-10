package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.analyse.Calendrier;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.appro.FiabiliteFournisseurs;
import com.koob.domaine.modele.appro.FiabiliteFournisseurs.ArticleFournisseur;
import com.koob.domaine.modele.appro.ReceptionAchat;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.ConventionSigne;
import com.koob.domaine.modele.mapping.FormatNombre;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.SourceChamp;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ServiceFiabiliteFournisseursTest {

    private static final LocalDate DU = LocalDate.of(2025, 1, 6);
    private static final LocalDate AU = LocalDate.of(2025, 6, 27);

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final Doublures.Receptions receptions = new Doublures.Receptions();
    private final ServiceAnalyse analyse = new ServiceAnalyse(entrepot, receptions);
    private final ServiceFiabiliteFournisseurs service =
            new ServiceFiabiliteFournisseurs(analyse, new Doublures.Depot(mappingSap()));
    private final List<Article> articles = new ArrayList<>();
    private final List<MouvementStock> mouvements = new ArrayList<>();
    private final List<ReceptionAchat> livraisons = new ArrayList<>();

    /** 10 consommés par jour ouvré ; {@code delais} : délai réel de chaque livraison, en jours calendaires. */
    private void article(String code, Integer delaiErp, String fournisseur, int... delais) {
        articles.add(new Article(code, "1000", "Article " + code, "PC", "F", BigDecimal.TEN, new BigDecimal("500"),
                delaiErp, null, null));
        for (LocalDate d = DU; !d.isAfter(AU); d = d.plusDays(1)) {
            if (d.getDayOfWeek().getValue() <= 5) {
                mouvements.add(new MouvementStock(code, "1000", "MAG1", d, TypeMouvement.CONSOMMATION, "x",
                        BigDecimal.valueOf(-10)));
            }
        }
        LocalDate commande = DU;
        for (int delai : delais) {
            livraisons.add(new ReceptionAchat(code, "1000", fournisseur, "PO-" + code + commande, commande,
                    delaiErp == null ? null : commande.plusDays(delaiErp), commande.plusDays(delai), BigDecimal.TEN));
            commande = commande.plusDays(30);
        }
    }

    private ParametresAnalyse parametres() {
        entrepot.remplacer(articles, mouvements);
        receptions.remplacer(livraisons);
        return ParametresAnalyse.parDefaut().avecCalendrier(Calendrier.AUCUN);
    }

    private static ArticleFournisseur article(FiabiliteFournisseurs f, String code) {
        return f.articles().stream().filter(a -> a.code().equals(code)).findFirst().orElseThrow();
    }

    private static Mapping mappingSap() {
        Map<ChampCible, SourceChamp> champs = new LinkedHashMap<>();
        champs.put(ChampCible.ARTICLE_CODE, SourceChamp.colonne("Article"));
        champs.put(ChampCible.ARTICLE_SITE, SourceChamp.colonne("Division"));
        champs.put(ChampCible.ARTICLE_DELAI, SourceChamp.colonne("Délai de livraison prévu"));
        return new Mapping("sap", "SAP", null, false, champs, "dd.MM.yyyy", Map.of(), null, ConventionSigne.SIGNEE,
                Set.of(), false, FormatNombre.VIRGULE_DECIMALE);
    }

    @Test
    void sans_reception_rien_n_est_mesure() {
        article("A", 7, "LENT");

        FiabiliteFournisseurs f = service.fiabilite(parametres());

        assertThat(f.receptionsChargees()).isFalse();
        assertThat(f.articles()).isEmpty();
        assertThat(f.nbACorriger()).isZero();
        assertThatThrownBy(() -> service.exporterDelais(parametres(), "sap"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Aucun délai à corriger");
    }

    @Test
    void compare_le_delai_reel_au_delai_erp_et_chiffre_le_stock_de_securite() {
        article("A", 7, "LENT", 12, 14, 16);       // 14 j ± 2 au lieu de 7
        article("B", 10, "PONCTUEL", 10, 10, 11);  // 10,3 j : écart sous le seuil
        article("C", 7, "PONCTUEL", 20, 22);        // deux livraisons : trop peu pour corriger
        ParametresAnalyse p = parametres();

        FiabiliteFournisseurs f = service.fiabilite(p);

        assertThat(f.receptionsChargees()).isTrue();
        assertThat(f.delaiReelPrisEnCompte()).isTrue();
        ArticleFournisseur a = article(f, "A");
        assertThat(a.delaiReelJours()).isEqualTo(14);
        assertThat(a.ecartTypeJours()).isEqualTo(2);
        assertThat(a.delaiPropose()).isEqualTo(14);
        assertThat(a.prisEnCompte()).isTrue();
        // Stock de sécurité refait à la main avec les grandeurs intermédiaires de l'analyse
        AnalyseArticle.Intermediaires i = analyse.analyser(p).articles().stream()
                .filter(x -> x.code().equals("A")).findFirst().orElseThrow().intermediaires();
        double prevue = i.z() * i.ecartTypeJour() * Math.sqrt(7 * 5.0 / 7);
        double reelle = i.z() * Math.sqrt(14 * 5.0 / 7 * Math.pow(i.ecartTypeJour(), 2)
                + Math.pow(i.demandeJour() * 2 * 5.0 / 7, 2));
        assertThat(a.securitePrevue()).isCloseTo(prevue, within(1e-9));
        assertThat(a.securiteReelle()).isCloseTo(reelle, within(1e-9));
        assertThat(a.impactValeur()).isCloseTo((reelle - prevue) * 10, within(1e-9)).isPositive();
        assertThat(article(f, "B").delaiPropose()).isNull();
        assertThat(article(f, "C").delaiPropose()).isNull();
        assertThat(article(f, "C").prisEnCompte()).isFalse();
        assertThat(f.nbACorriger()).isEqualTo(1);
        assertThat(f.articles().getFirst().code()).as("le plus gros surcoût d'abord").isEqualTo("A");
        FiabiliteFournisseurs.Fournisseur lent = f.fournisseurs().stream()
                .filter(x -> x.mesure().fournisseur().equals("LENT")).findFirst().orElseThrow();
        assertThat(lent.ecartMoyenJours()).isCloseTo(7, within(1e-9));
        assertThat(lent.nbArticlesACorriger()).isEqualTo(1);
        assertThat(f.impactSecuriteValeur()).isCloseTo(f.articles().stream()
                .mapToDouble(x -> x.impactValeur() == null ? 0 : x.impactValeur()).sum(), within(1e-9));
    }

    @Test
    void un_delai_absent_de_l_erp_est_a_renseigner() {
        article("N", null, "LENT", 9, 9, 10);

        ArticleFournisseur n = article(service.fiabilite(parametres()), "N");

        assertThat(n.delaiPropose()).isEqualTo(9);
        assertThat(n.securitePrevue()).isNull();
        assertThat(n.impactValeur()).isNull();
    }

    @Test
    void exporte_les_delais_a_corriger_au_format_du_mapping() {
        article("A", 7, "LENT", 12, 14, 16);
        article("B", 10, "PONCTUEL", 10, 10, 11);

        ExportErp export = service.exporterDelais(parametres(), "sap");

        assertThat(export.nomFichier()).isEqualTo("koob-delais-fournisseurs-sap.csv");
        assertThat(export.contenu().split("\r\n")).containsExactly(
                "Article;Division;Délai de livraison prévu;Délai actuel;Fournisseur;Livraisons;Écart-type du délai (jours)",
                "A;1000;14;7;LENT;3;2");
    }
}
