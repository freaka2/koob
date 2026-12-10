package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ServiceCubeTest {

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final ServiceCube service = new ServiceCube(entrepot);

    private static Article article(String code, String site, String designation) {
        return new Article(code, site, designation, "PC", "F", BigDecimal.ONE);
    }

    private static MouvementStock sortie(String code, String site) {
        return new MouvementStock(code, site, "MAG1", LocalDate.of(2025, 1, 6), TypeMouvement.CONSOMMATION, "x",
                BigDecimal.valueOf(-2));
    }

    @Test
    void donne_la_designation_des_articles_presents_dans_le_resultat() {
        entrepot.remplacer(
                List.of(article("A", "1000", "Vis M6"), article("A", "2000", "Vis M6 (site 2)"),
                        article("B", "1000", "Écrou"), article("C", "1000", "Jamais mouvementé"),
                        article("D", "1000", null)),
                List.of(sortie("A", "1000"), sortie("A", "2000"), sortie("B", "1000"), sortie("D", "1000")));

        ResultatCube r = service.interroger(new RequeteCube(List.of(Dimension.ARTICLE), Set.of(), null, null, false));

        assertThat(r.cellules()).hasSize(3);
        assertThat(r.libellesArticles()).isEqualTo(Map.of("A", "Vis M6", "B", "Écrou"));
    }

    @Test
    void ne_cherche_pas_de_designation_sans_l_axe_article() {
        entrepot.remplacer(List.of(article("A", "1000", "Vis M6")), List.of(sortie("A", "1000")));

        ResultatCube r = service.interroger(new RequeteCube(List.of(Dimension.SITE), Set.of(), null, null, false));

        assertThat(r.libellesArticles()).isEmpty();
        assertThat(r.cellules()).singleElement().satisfies(c -> assertThat(c.nbMouvements()).isEqualTo(1));
    }
}
