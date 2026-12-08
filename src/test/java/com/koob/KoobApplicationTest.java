package com.koob;

import com.koob.api.rest.AnalyseControleur;
import com.koob.api.rest.CubeControleur;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse.Synthese;
import com.koob.api.rest.ImportControleur;
import com.koob.api.rest.MappingControleur;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.cube.CelluleCube;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.mapping.Mapping;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** De bout en bout : jeu SAP d'exemple → mapping prédéfini → domaine → DuckDB → cube. */
@SpringBootTest(properties = {"koob.duckdb.url=jdbc:duckdb:", "koob.mappings.repertoire=target/test-mappings",
        "koob.organisation.fichier=target/test-organisation.json"})
class KoobApplicationTest {

    @Autowired
    ImportControleur imports;

    @Autowired
    CubeControleur cube;

    @Autowired
    MappingControleur mappings;

    @Autowired
    AnalyseControleur analyseControleur;

    @Test
    void livre_les_mappings_sap_predefinis() {
        assertThat(mappings.lister()).filteredOn(Mapping::predefini).extracting(Mapping::id)
                .contains("sap-mb51", "sap-tables");
        assertThat(mappings.lister()).allSatisfy(m -> assertThat(m.anomalies()).isEmpty());
    }

    @Test
    void importe_l_exemple_sap_et_interroge_le_cube() throws Exception {
        ResumeImport resume = imports.importerExemple();

        assertThat(resume.nbArticles()).isEqualTo(180); // 150 articles, dont 30 sur deux sites
        assertThat(resume.nbRejets()).isEqualTo(1); // l'article 999999 absent du fichier articles
        assertThat(cube.etat().nbMouvements()).isEqualTo(resume.nbMouvements());

        List<CelluleCube> parFamille = cube.interroger(List.of(Dimension.FAMILLE), Set.of(TypeMouvement.CONSOMMATION),
                null, null, true).cellules();
        assertThat(parFamille).hasSize(7); // 6 familles + total
        assertThat(parFamille.getLast().quantite()).isNegative();
        assertThat(parFamille.getLast().valeur()).isNegative();

        // Analyse ABC/XYZ par défaut sur l'extraction SAP.
        ResultatAnalyse analyse = analyseControleur.analyserParDefaut();
        Synthese s = analyse.synthese();
        assertThat(analyse.articles()).hasSize(180);
        assertThat(s.stocksEstimes()).isFalse(); // le stock vient de la colonne « Stock utilisable »
        assertThat(s.surstockValeur()).isPositive();
        assertThat(s.nbArticlesDormants()).isPositive();
        assertThat(analyse.matrice()).hasSize(9);
        assertThat(analyse.matrice().stream().mapToInt(c -> c.nbArticles()).sum()).isEqualTo(180);
        // Les classes A pèsent environ 80 % de la valeur consommée.
        double partA = analyse.matrice().stream().filter(c -> c.classeAbc().equals("A"))
                .mapToDouble(c -> c.partValeurConsommee()).sum();
        assertThat(partA).isBetween(75.0, 81.0);
        assertThat(analyse.articles()).allSatisfy(a -> {
            assertThat(a.cible().stockMoyen()).isFinite();
            assertThat(a.gains().gainAnnuel()).isFinite();
        });
    }
}
