package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.mapping.MappingIntrouvableException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceImportTest {

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final Doublures.Depot depot = new Doublures.Depot(Doublures.mappingSimple());

    private ServiceImport service(Tableau articles, Tableau mouvements) {
        return new ServiceImport(depot, fichier -> fichier.nature() == NatureFichier.ARTICLES ? articles : mouvements, entrepot);
    }

    private static List<FichierExtraction> deuxFichiers() {
        return List.of(new FichierExtraction(NatureFichier.ARTICLES, "a", new ByteArrayInputStream(new byte[0])),
                new FichierExtraction(NatureFichier.MOUVEMENTS, "m", new ByteArrayInputStream(new byte[0])));
    }

    @Test
    void ecarte_les_mouvements_d_articles_inconnus_et_les_doublons() {
        Tableau articles = Doublures.tableau("articles", List.of("Code", "Prix"),
                List.of("A", "1"), List.of("A", "2"), List.of("B", "3"));
        Tableau mouvements = Doublures.tableau("mouvements", List.of("Code", "Date", "Qte"),
                List.of("A", "2025-01-02", "-1"), List.of("B", "2025-01-02", "-1"),
                List.of("X", "2025-01-02", "-1"), List.of("X", "2025-01-03", "-1"));

        ResumeImport resume = service(articles, mouvements).importer("simple", deuxFichiers());

        assertThat(resume.nbArticles()).isEqualTo(2);
        assertThat(resume.nbMouvements()).isEqualTo(2);
        assertThat(resume.nbRejets()).isEqualTo(2);
        assertThat(resume.rejets()).extracting(r -> r.motif())
                .anySatisfy(m -> assertThat(m).contains("en double"))
                .anySatisfy(m -> assertThat(m).startsWith("2 mouvement(s) sur l'article X"));
        assertThat(entrepot.articles).extracting(Article::prixUnitaire)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("2"), new BigDecimal("3"));
        assertThat(entrepot.mouvements).extracting(MouvementStock::site).containsOnly("1000");
    }

    @Test
    void refuse_une_extraction_sans_article_sans_toucher_a_l_entrepot() {
        Tableau vide = Doublures.tableau("articles", List.of("Code", "Prix"));
        Tableau mouvements = Doublures.tableau("mouvements", List.of("Code", "Date", "Qte"), List.of("A", "2025-01-02", "1"));

        assertThatThrownBy(() -> service(vide, mouvements).importer("simple", deuxFichiers()))
                .isInstanceOf(ExtractionInvalideException.class);
        assertThat(entrepot.remplacements).isZero();
    }

    @Test
    void exige_un_fichier_de_chaque_nature() {
        Tableau t = Doublures.tableau("t", List.of("Code"));
        assertThatThrownBy(() -> service(t, t).importer("simple", deuxFichiers().subList(0, 1)))
                .isInstanceOf(ExtractionInvalideException.class)
                .hasMessageContaining("mouvements manquant");
    }

    @Test
    void refuse_un_mapping_inconnu() {
        Tableau t = Doublures.tableau("t", List.of("Code"));
        assertThatThrownBy(() -> service(t, t).importer("inconnu", deuxFichiers()))
                .isInstanceOf(MappingIntrouvableException.class);
    }
}
