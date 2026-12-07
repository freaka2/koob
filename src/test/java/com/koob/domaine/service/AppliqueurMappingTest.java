package com.koob.domaine.service;

import com.koob.domaine.modele.Extraction;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.ConventionSigne;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.SourceChamp;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppliqueurMappingTest {

    private static final Tableau ARTICLES = Doublures.tableau("articles.csv",
            List.of("Article", "Division", "Désignation article", "Prix standard", "Unité de prix", "Groupe de marchandises"),
            List.of("000000000000100230", "1000", "Tôle 2 mm", "125,00", "100", "ACIER"));

    private static Mapping mapping(ConventionSigne convention, Map<ChampCible, SourceChamp> supplementaires,
                                   Set<String> sensEntree) {
        Map<ChampCible, SourceChamp> champs = new HashMap<>(Map.of(
                ChampCible.ARTICLE_CODE, SourceChamp.colonne("Article"),
                ChampCible.ARTICLE_SITE, SourceChamp.colonne("Division"),
                ChampCible.ARTICLE_DESIGNATION, SourceChamp.colonne("Désignation article"),
                ChampCible.ARTICLE_PRIX, SourceChamp.colonne("Prix standard"),
                ChampCible.ARTICLE_UNITE_PRIX, SourceChamp.colonne("Unité de prix"),
                ChampCible.ARTICLE_FAMILLE, SourceChamp.colonne("Groupe de marchandises"),
                ChampCible.MOUVEMENT_ARTICLE, SourceChamp.colonne("MATNR"),
                ChampCible.MOUVEMENT_SITE, SourceChamp.fixe("1000"),
                ChampCible.MOUVEMENT_DATE, SourceChamp.colonne("BUDAT"),
                ChampCible.MOUVEMENT_QUANTITE, SourceChamp.colonne("MENGE")));
        champs.put(ChampCible.MOUVEMENT_TYPE, SourceChamp.colonne("BWART"));
        champs.putAll(supplementaires);
        return new Mapping("test", "Test", null, false, champs, null,
                Map.of("261", TypeMouvement.CONSOMMATION, "101", TypeMouvement.RECEPTION), TypeMouvement.AUTRE,
                convention, sensEntree, true, null);
    }

    @Test
    void quantites_signees_codes_sans_zeros_prix_par_unite_et_site_fixe() {
        Tableau mouvements = Doublures.tableau("mb51", List.of("MATNR", "BWART", "BUDAT", "MENGE"),
                List.of("000000000000100230", "261", "02.01.2025", "1.250,500-"),
                List.of("100230", "999", "2025-01-03", "4"));

        Extraction e = new AppliqueurMapping(mapping(ConventionSigne.SIGNEE, Map.of(), Set.of())).appliquer(ARTICLES, mouvements);

        assertThat(e.rejets()).isEmpty();
        assertThat(e.articles()).singleElement().satisfies(a -> {
            assertThat(a.code()).isEqualTo("100230");
            assertThat(a.prixUnitaire()).isEqualByComparingTo("1.25");
            assertThat(a.famille()).isEqualTo("ACIER");
        });
        MouvementStock conso = e.mouvements().getFirst();
        assertThat(conso.codeArticle()).isEqualTo("100230");
        assertThat(conso.site()).isEqualTo("1000");
        assertThat(conso.type()).isEqualTo(TypeMouvement.CONSOMMATION);
        assertThat(conso.codeOrigine()).isEqualTo("261");
        assertThat(conso.quantite()).isEqualByComparingTo("-1250.5");
        assertThat(conso.date()).isEqualTo(LocalDate.of(2025, 1, 2));
        assertThat(e.mouvements().get(1).type()).isEqualTo(TypeMouvement.AUTRE);
    }

    @Test
    void signe_selon_une_colonne_sens_comme_shkzg() {
        Tableau mouvements = Doublures.tableau("mseg", List.of("MATNR", "BWART", "BUDAT", "MENGE", "SHKZG"),
                List.of("100230", "261", "20250102", "7", "H"),
                List.of("100230", "101", "20250103", "50", "S"));

        Extraction e = new AppliqueurMapping(mapping(ConventionSigne.SELON_SENS,
                Map.of(ChampCible.MOUVEMENT_SENS, SourceChamp.colonne("SHKZG")), Set.of("s"))).appliquer(ARTICLES, mouvements);

        assertThat(e.mouvements()).extracting(m -> m.quantite().intValue()).containsExactly(-7, 50);
    }

    @Test
    void signe_selon_le_type_de_mouvement() {
        Tableau mouvements = Doublures.tableau("m", List.of("MATNR", "BWART", "BUDAT", "MENGE"),
                List.of("100230", "261", "2025-01-02", "7"),
                List.of("100230", "101", "2025-01-03", "-50"),
                List.of("100230", "999", "2025-01-04", "-3"));

        Extraction e = new AppliqueurMapping(mapping(ConventionSigne.SELON_TYPE, Map.of(), Set.of())).appliquer(ARTICLES, mouvements);

        assertThat(e.mouvements()).extracting(m -> m.quantite().intValue()).containsExactly(-7, 50, -3);
    }

    @Test
    void rejette_les_lignes_illisibles_une_a_une() {
        Tableau mouvements = Doublures.tableau("m", List.of("MATNR", "BWART", "BUDAT", "MENGE"),
                List.of("100230", "261", "31.02.2025", "1"),
                List.of("100230", "261", "2025-01-02", "abc"),
                List.of("100230", "261", "2025-01-02", "2"));

        Extraction e = new AppliqueurMapping(mapping(ConventionSigne.SIGNEE, Map.of(), Set.of())).appliquer(ARTICLES, mouvements);

        assertThat(e.mouvements()).hasSize(1);
        assertThat(e.rejets()).extracting(r -> r.ligne()).containsExactly(2L, 3L);
        assertThat(e.rejets().get(1).motif()).startsWith("Nombre illisible");
    }

    @Test
    void signale_une_colonne_mappee_absente_du_fichier() {
        Tableau mouvements = Doublures.tableau("m", List.of("MATNR", "BUDAT", "MENGE"));

        assertThatThrownBy(() -> new AppliqueurMapping(mapping(ConventionSigne.SIGNEE, Map.of(), Set.of()))
                .appliquer(ARTICLES, mouvements))
                .isInstanceOf(ExtractionInvalideException.class)
                .hasMessageContaining("BWART")
                .hasMessageContaining("Colonnes présentes : MATNR, BUDAT, MENGE");
    }

    @Test
    void refuse_un_mapping_incomplet() {
        Mapping incomplet = new Mapping("x", "X", null, false, Map.of(), null, Map.of(), null, null, Set.of(), false, null);
        assertThatThrownBy(() -> new AppliqueurMapping(incomplet))
                .isInstanceOf(ExtractionInvalideException.class)
                .hasMessageContaining("Code article");
    }
}
