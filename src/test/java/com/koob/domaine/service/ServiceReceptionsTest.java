package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.appro.ChampReception;
import com.koob.domaine.modele.appro.ReceptionAchat;
import com.koob.domaine.modele.appro.ResumeReceptions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceReceptionsTest {

    private static final List<String> ENTETES_SAP = List.of("Document d'achat", "Poste", "Fournisseur", "Nom du fournisseur",
            "Article", "Division", "Date du document", "Date de livraison", "Date comptable", "Quantité reçue");

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final Doublures.Receptions depot = new Doublures.Receptions();
    private Tableau tableau;
    private final ServiceReceptions service = new ServiceReceptions(f -> tableau, entrepot, depot);

    private static final FichierExtraction FICHIER =
            new FichierExtraction(NatureFichier.RECEPTIONS, "receptions.csv", new ByteArrayInputStream(new byte[0]));

    private static Article article(String code, String site) {
        return new Article(code, site, null, "PC", null, BigDecimal.ONE, null, 10, null, null);
    }

    @Test
    void reconnait_les_colonnes_d_une_extraction_sap() {
        tableau = Doublures.tableau("r", ENTETES_SAP);

        Map<ChampReception, String> proposition = ServiceReceptions.proposer(tableau);

        assertThat(proposition).containsEntry(ChampReception.ARTICLE, "Article")
                .containsEntry(ChampReception.SITE, "Division")
                .containsEntry(ChampReception.FOURNISSEUR, "Nom du fournisseur")
                .containsEntry(ChampReception.COMMANDE, "Document d'achat")
                .containsEntry(ChampReception.DATE_COMMANDE, "Date du document")
                .containsEntry(ChampReception.DATE_PREVUE, "Date de livraison")
                .containsEntry(ChampReception.DATE_RECEPTION, "Date comptable")
                .containsEntry(ChampReception.QUANTITE, "Quantité reçue");
    }

    @Test
    void rattache_les_receptions_aux_articles_et_rejette_l_inexploitable() {
        entrepot.articles = List.of(article("100", "1000"), article("200", "1000"), article("200", "2000"));
        tableau = Doublures.tableau("r", List.of("Article", "Fournisseur", "Date commande", "Date réception", "Date prévue"),
                List.of("000000000000000100", "ACME", "02.01.2025", "15.01.2025", "12.01.2025"), // zéros SAP retirés
                List.of("200", "ACME", "02.01.2025", "15.01.2025", ""),       // deux sites possibles : rejet
                List.of("999", "ACME", "02.01.2025", "15.01.2025", ""),       // article inconnu
                List.of("100", "ACME", "20.01.2025", "15.01.2025", ""),       // reçu avant d'être commandé
                List.of("100", "ACME", "pas une date", "15.01.2025", ""));

        ResumeReceptions resume = service.importer(FICHIER, Map.of());

        assertThat(resume.nbLignes()).isEqualTo(1);
        assertThat(resume.nbRejets()).isEqualTo(4);
        ReceptionAchat r = depot.receptions.getFirst();
        assertThat(r.codeArticle()).isEqualTo("100");
        assertThat(r.site()).isEqualTo("1000");
        assertThat(r.delaiJours()).isEqualTo(13);
        assertThat(r.retardJours()).isEqualTo(3);
        assertThat(r.datePrevue()).isEqualTo(LocalDate.of(2025, 1, 12));
    }

    @Test
    void exige_les_colonnes_obligatoires_et_des_articles_deja_importes() {
        tableau = Doublures.tableau("r", List.of("Article", "Date commande"));
        assertThatThrownBy(() -> service.importer(FICHIER, Map.of()))
                .isInstanceOf(ExtractionInvalideException.class).hasMessageContaining("articles");
        entrepot.articles = List.of(article("100", "1000"));
        assertThatThrownBy(() -> service.importer(FICHIER, Map.of()))
                .isInstanceOf(ExtractionInvalideException.class)
                .hasMessageContaining("Fournisseur").hasMessageContaining("Date de réception");
    }
}
