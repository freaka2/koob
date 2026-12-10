package com.koob.infra.duckdb;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.cube.CelluleCube;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.cube.LigneMouvement;
import com.koob.domaine.modele.cube.PageMouvements;
import com.koob.domaine.modele.cube.RequeteCube;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EntrepotCubeDuckDbTest {

    private EntrepotCubeDuckDb entrepot;

    @BeforeEach
    void charger() {
        entrepot = new EntrepotCubeDuckDb("jdbc:duckdb:");
        entrepot.remplacer(
                List.of(article("A", "ACIER", "2"), article("B", "ACIER", "10"), article("C", null, "1")),
                List.of(
                        mvt("A", "2025-01-10", TypeMouvement.CONSOMMATION, "-5"),
                        mvt("A", "2025-02-10", TypeMouvement.CONSOMMATION, "-3"),
                        mvt("B", "2025-01-15", TypeMouvement.CONSOMMATION, "-1"),
                        mvt("C", "2025-01-20", TypeMouvement.CONSOMMATION, "-4"),
                        mvt("A", "2025-01-05", TypeMouvement.RECEPTION, "20")));
    }

    @AfterEach
    void fermer() throws Exception {
        entrepot.close();
    }

    @Test
    void conserve_le_minimum_et_le_multiple_de_commande() {
        entrepot.remplacer(List.of(new Article("M", "1000", "Vis", "PC", "F", BigDecimal.ONE, null, null, null, null,
                null, null, new BigDecimal("500"), new BigDecimal("250"))), List.of(mvt("M", "2025-01-10",
                TypeMouvement.CONSOMMATION, "-5")));

        Article lu = entrepot.articles().getFirst();

        assertThat(lu.minimumCommande()).isEqualByComparingTo("500");
        assertThat(lu.multipleCommande()).isEqualByComparingTo("250");
    }

    @Test
    void agrege_par_famille_et_mois_en_filtrant_les_consommations() {
        var requete = new RequeteCube(List.of(Dimension.FAMILLE, Dimension.MOIS), Set.of(TypeMouvement.CONSOMMATION),
                null, null, false);

        List<CelluleCube> cellules = entrepot.interroger(requete).cellules();

        assertThat(cellules).extracting(c -> c.coordonnees().get(Dimension.FAMILLE) + "/" + c.coordonnees().get(Dimension.MOIS))
                .containsExactly("(sans famille)/2025-01", "ACIER/2025-01", "ACIER/2025-02");
        CelluleCube acierJanvier = cellules.get(1);
        assertThat(acierJanvier.quantite()).isEqualByComparingTo("-6");
        assertThat(acierJanvier.valeur()).isEqualByComparingTo("-20"); // 5 × 2 + 1 × 10
        assertThat(acierJanvier.nbMouvements()).isEqualTo(2);
    }

    @Test
    void ajoute_sous_totaux_et_total_general_avec_rollup() {
        var requete = new RequeteCube(List.of(Dimension.FAMILLE, Dimension.ARTICLE), Set.of(TypeMouvement.CONSOMMATION),
                null, null, true);

        List<CelluleCube> cellules = entrepot.interroger(requete).cellules();

        assertThat(cellules).extracting(c -> c.coordonnees().get(Dimension.FAMILLE) + "/" + c.coordonnees().get(Dimension.ARTICLE))
                .containsExactly("(sans famille)/C", "(sans famille)/null", "ACIER/A", "ACIER/B", "ACIER/null", "null/null");
        CelluleCube totalGeneral = cellules.getLast();
        assertThat(totalGeneral.coordonnees().values()).containsOnlyNulls();
        assertThat(totalGeneral.quantite()).isEqualByComparingTo("-13");
        CelluleCube sousTotalAcier = cellules.get(4);
        assertThat(sousTotalAcier.estSousTotal()).isTrue();
        assertThat(sousTotalAcier.quantite()).isEqualByComparingTo("-9");
    }

    @Test
    void filtre_par_periode_et_donne_un_total_sans_dimension() {
        var requete = new RequeteCube(List.of(), Set.of(), LocalDate.of(2025, 1, 6), LocalDate.of(2025, 1, 31), false);

        CelluleCube total = entrepot.interroger(requete).cellules().getFirst();

        assertThat(total.nbMouvements()).isEqualTo(3);
        assertThat(total.quantite()).isEqualByComparingTo("-10");
    }

    @Test
    void decrit_son_contenu_et_se_remplace_entierement() {
        assertThat(entrepot.etat().nbArticles()).isEqualTo(3);
        assertThat(entrepot.etat().premiereDate()).isEqualTo(LocalDate.of(2025, 1, 5));

        entrepot.remplacer(List.of(article("Z", "X", "1")), List.of());

        assertThat(entrepot.etat().nbArticles()).isEqualTo(1);
        assertThat(entrepot.etat().nbMouvements()).isZero();
        assertThat(entrepot.etat().derniereDate()).isNull();
    }

    @Test
    void sa_version_change_a_chaque_ecriture_validee_et_n_appartient_qu_a_lui() throws Exception {
        String initiale = entrepot.version();
        try (EntrepotCubeDuckDb autre = new EntrepotCubeDuckDb("jdbc:duckdb:")) {
            assertThat(autre.version()).as("deux espaces n'ont jamais la même version").isNotEqualTo(initiale);
        }
        assertThat(entrepot.version()).as("une lecture ne change rien").isEqualTo(initiale);

        entrepot.remplacer(List.of());
        String apresReceptions = entrepot.version();
        entrepot.remplacerCommandesOuvertes(List.of());
        String apresCommandes = entrepot.version();
        Iterable<MouvementStock> interrompu = () -> Stream.<MouvementStock>generate(() -> {
            throw new ExtractionInvalideException("Fichier tronqué");
        }).iterator();
        assertThatThrownBy(() -> entrepot.remplacer(List.of(article("Z", "X", "1")), interrompu));

        assertThat(List.of(initiale, apresReceptions, apresCommandes)).doesNotHaveDuplicates();
        assertThat(entrepot.version()).as("un import annulé laisse la version").isEqualTo(apresCommandes);
    }

    @Test
    void un_fichier_illisible_en_cours_de_lecture_laisse_le_contenu_precedent() {
        Iterable<MouvementStock> interrompu = () -> Stream.iterate(0, i -> i + 1)
                .map(i -> {
                    if (i == 3) {
                        throw new ExtractionInvalideException("Fichier tronqué");
                    }
                    return mvt("Z", "2025-03-01", TypeMouvement.CONSOMMATION, "-1");
                }).iterator();

        assertThatThrownBy(() -> entrepot.remplacer(List.of(article("Z", "X", "1")), interrompu))
                .hasMessage("Fichier tronqué");

        assertThat(entrepot.etat().nbArticles()).isEqualTo(3);
        assertThat(entrepot.etat().nbMouvements()).isEqualTo(5);
        entrepot.remplacer(List.of(article("Z", "X", "1")), List.of());
        assertThat(entrepot.etat().nbArticles()).as("l'entrepôt reste utilisable").isEqualTo(1);
    }

    @Test
    void garde_les_commandes_ouvertes_jusqu_au_prochain_import_d_articles() {
        CommandeOuverte c1 = new CommandeOuverte("A", "1000", "ACME", "4500", "10", new BigDecimal("12.500"),
                LocalDate.of(2026, 1, 20), LocalDate.of(2025, 12, 1));
        CommandeOuverte c2 = new CommandeOuverte("B", "1000", null, null, null, new BigDecimal("3.000"),
                LocalDate.of(2026, 1, 5), null);

        entrepot.remplacerCommandesOuvertes(List.of(c1, c2));

        assertThat(entrepot.commandesOuvertes()).containsExactly(c1, c2);
        entrepot.remplacer(List.of(article("Z", "X", "1")), List.of());
        assertThat(entrepot.commandesOuvertes()).isEmpty();
    }

    private static RequeteCube requete(List<Dimension> axes, Map<Dimension, Set<String>> filtres,
                                       Map<Dimension, Set<String>> exclusions) {
        return new RequeteCube(axes, Set.of(), null, null, false, filtres, exclusions, null);
    }

    @Test
    void filtre_et_exclut_des_valeurs_d_axe() {
        var seulementAcier = requete(List.of(Dimension.ARTICLE), Map.of(Dimension.FAMILLE, Set.of("ACIER")),
                Map.of(Dimension.TYPE_MOUVEMENT, Set.of("RECEPTION")));

        assertThat(entrepot.interroger(seulementAcier).cellules())
                .extracting(c -> c.coordonnees().get(Dimension.ARTICLE) + "=" + c.quantite().stripTrailingZeros().toPlainString())
                .containsExactly("A=-8", "B=-1");
        // La valeur affichée pour une famille absente se filtre comme les autres.
        var sansFamille = requete(List.of(), Map.of(Dimension.FAMILLE, Set.of("(sans famille)")), null);
        assertThat(entrepot.interroger(sansFamille).cellules().getFirst().nbMouvements()).isEqualTo(1);
    }

    @Test
    void detaille_les_mouvements_d_une_case_du_plus_recent_au_plus_ancien() {
        var janvierA = requete(List.of(), Map.of(Dimension.ARTICLE, Set.of("A"), Dimension.MOIS, Set.of("2025-01")), null);

        PageMouvements page = entrepot.mouvements(janvierA, 0, 1);

        assertThat(page.total()).isEqualTo(2);
        assertThat(page.lignes()).singleElement().satisfies(l -> {
            assertThat(l.date()).isEqualTo(LocalDate.parse("2025-01-10"));
            assertThat(l.designation()).isEqualTo("Article A");
            assertThat(l.type()).isEqualTo(TypeMouvement.CONSOMMATION);
            assertThat(l.valeur()).isEqualByComparingTo("-10");
        });
        assertThat(entrepot.mouvements(janvierA, 1, 10).lignes()).extracting(LigneMouvement::type)
                .containsExactly(TypeMouvement.RECEPTION);
    }

    @Test
    void regroupe_par_classe_issue_de_l_analyse_sans_rien_ecrire() {
        var classes = Map.of(
                new CleArticle("A", "1000"), Map.of(Dimension.CLASSE_ABC, "A", Dimension.SEGMENT, "AX"),
                new CleArticle("B", "1000"), Map.of(Dimension.CLASSE_ABC, "B", Dimension.SEGMENT, "BZ"));
        var parClasse = new RequeteCube(List.of(Dimension.CLASSE_ABC), Set.of(TypeMouvement.CONSOMMATION), null, null,
                false, null, Map.of(Dimension.SEGMENT, Set.of("BZ")), classes);

        assertThat(entrepot.interroger(parClasse).cellules())
                .extracting(c -> c.coordonnees().get(Dimension.CLASSE_ABC) + "=" + c.nbMouvements())
                .containsExactly("(non classé)=1", "A=2");
    }

    private static Article article(String code, String famille, String prix) {
        return new Article(code, "1000", "Article " + code, "PC", famille, new BigDecimal(prix));
    }

    private static MouvementStock mvt(String code, String date, TypeMouvement type, String quantite) {
        return new MouvementStock(code, "1000", "MAG1", LocalDate.parse(date), type, "x", new BigDecimal(quantite));
    }
}
