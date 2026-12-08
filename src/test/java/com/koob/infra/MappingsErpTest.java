package com.koob.infra;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.port.sortant.EntrepotCube;
import com.koob.domaine.service.ServiceImport;
import com.koob.infra.extraction.LecteurTableauTexte;
import com.koob.infra.mapping.DepotMappingsJson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Chaque mapping prédéfini d'ERP est appliqué à un petit extrait au format de cet ERP :
 * aucune ligne rejetée, types traduits, quantités correctement signées.
 */
class MappingsErpTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final List<String> PREDEFINIS = List.of("sap-mb51", "sap-tables", "sap-business-one", "sage-x3",
            "sage-100", "dynamics-bc", "dynamics-fo", "oracle-ebs", "koob-standard");

    @TempDir
    Path repertoire;

    private static Mapping charger(String id) throws Exception {
        try (InputStream flux = MappingsErpTest.class.getResourceAsStream("/mappings/" + id + ".json")) {
            assertThat(flux).as("mapping " + id).isNotNull();
            return DepotMappingsJson.lire(JSON, flux);
        }
    }

    @Test
    void tous_les_mappings_predefinis_sont_valides() throws Exception {
        for (String id : PREDEFINIS) {
            Mapping mapping = charger(id);
            assertThat(mapping.id()).isEqualTo(id);
            assertThat(mapping.anomalies()).as(id).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            // id               | réceptions | consommations | ventes | ajustements | transferts
            "sage-x3            | 11000      | -2680         | -20    | 0           | 0",
            "sage-100           | 52000      | -8350         | -100   | 0           | 0",
            "dynamics-bc        | 70         | -12           | -4     | 3           | 0",
            "dynamics-fo        | 520        | -126          | 0      | -2          | 0",
            "oracle-ebs         | 140        | -40           | -25    | -1          | 0",
            "sap-business-one   | 150        | -12           | -30    | 0           | -5",
            "koob-standard      | 10500      | -1580         | 0      | -10         | 0",
    })
    void importe_un_extrait_de_l_erp(String id, int receptions, int consommations, int ventes, int ajustements,
                                     int transferts) throws Exception {
        List<MouvementStock> lus = new ArrayList<>();
        EntrepotCube entrepot = entrepot(lus);
        var depot = new DepotMappingsJson(JSON, repertoire, List.of(charger(id)));
        var service = new ServiceImport(depot, new LecteurTableauTexte(), entrepot);

        ResumeImport resume = service.importer(id, List.of(fichier(id, NatureFichier.ARTICLES, "articles.csv"),
                fichier(id, NatureFichier.MOUVEMENTS, "mouvements.csv")));

        assertThat(resume.rejets()).as("rejets").isEmpty();
        assertThat(resume.nbArticles()).isEqualTo(2);
        assertThat(resume.nbMouvements()).isEqualTo(5);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Article>> articles = ArgumentCaptor.forClass(List.class);
        verify(entrepot).remplacer(articles.capture(), any());

        assertThat(articles.getValue()).allSatisfy(a -> assertThat(a.prixUnitaire()).isPositive());
        Map<TypeMouvement, BigDecimal> parType = new EnumMap<>(TypeMouvement.class);
        lus.forEach(m -> parType.merge(m.type(), m.quantite(), BigDecimal::add));
        assertThat(parType.getOrDefault(TypeMouvement.AUTRE, BigDecimal.ZERO)).as("non traduits").isZero();
        assertThat(somme(parType, TypeMouvement.RECEPTION)).isEqualTo(receptions);
        assertThat(somme(parType, TypeMouvement.CONSOMMATION)).isEqualTo(consommations);
        assertThat(somme(parType, TypeMouvement.VENTE)).isEqualTo(ventes);
        assertThat(somme(parType, TypeMouvement.AJUSTEMENT)).isEqualTo(ajustements);
        assertThat(somme(parType, TypeMouvement.TRANSFERT)).isEqualTo(transferts);
    }

    @Test
    void le_prix_tient_compte_de_l_unite_de_prix() throws Exception {
        EntrepotCube entrepot = entrepot(new ArrayList<>());
        var service = new ServiceImport(new DepotMappingsJson(JSON, repertoire, List.of(charger("dynamics-fo"))),
                new LecteurTableauTexte(), entrepot);
        service.importer("dynamics-fo", List.of(fichier("dynamics-fo", NatureFichier.ARTICLES, "articles.csv"),
                fichier("dynamics-fo", NatureFichier.MOUVEMENTS, "mouvements.csv")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Article>> articles = ArgumentCaptor.forClass(List.class);
        verify(entrepot).remplacer(articles.capture(), any());
        List<Article> liste = new ArrayList<>(articles.getValue());
        assertThat(liste).filteredOn(a -> a.code().equals("M0002")).singleElement()
                .satisfies(a -> assertThat(a.prixUnitaire()).isEqualByComparingTo("12"));
    }

    /** Entrepôt simulé qui, comme un vrai, parcourt les mouvements pendant l'appel. */
    @SuppressWarnings("unchecked")
    private static EntrepotCube entrepot(List<MouvementStock> lus) {
        EntrepotCube entrepot = mock(EntrepotCube.class);
        doAnswer(appel -> {
            ((Iterable<MouvementStock>) appel.getArgument(1)).forEach(lus::add);
            return null;
        }).when(entrepot).remplacer(any(), any());
        return entrepot;
    }

    private static int somme(Map<TypeMouvement, BigDecimal> parType, TypeMouvement type) {
        return parType.getOrDefault(type, BigDecimal.ZERO).intValueExact();
    }

    private static FichierExtraction fichier(String id, NatureFichier nature, String nom) {
        InputStream flux = MappingsErpTest.class.getResourceAsStream("/erp/" + id + "/" + nom);
        assertThat(flux).as(id + "/" + nom).isNotNull();
        return new FichierExtraction(nature, nom, flux);
    }
}
