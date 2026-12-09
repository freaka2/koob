package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.appro.ChampCommande;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.appro.ResumeCommandes;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceCommandesOuvertesTest {

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final Doublures.CommandesOuvertes depot = new Doublures.CommandesOuvertes();
    private Tableau tableau;
    private final ServiceCommandesOuvertes service = new ServiceCommandesOuvertes(f -> tableau, entrepot, depot);

    private static final FichierExtraction FICHIER = new FichierExtraction(NatureFichier.COMMANDES_OUVERTES,
            "commandes.csv", new ByteArrayInputStream(new byte[0]));

    private static Article article(String code, String site) {
        return new Article(code, site, null, "PC", null, BigDecimal.TEN, null, 10, null, null);
    }

    @Test
    void reconnait_une_extraction_me2m_et_prefere_la_quantite_restant_a_livrer() {
        tableau = Doublures.tableau("c", List.of("Document d'achat", "Poste", "Fournisseur", "Nom du fournisseur", "Article",
                "Division", "Date du document", "Date de livraison", "Quantité commandée", "A livrer (quantité)"));

        Map<ChampCommande, String> proposition = ServiceCommandesOuvertes.proposer(tableau);

        assertThat(proposition).containsEntry(ChampCommande.ARTICLE, "Article")
                .containsEntry(ChampCommande.SITE, "Division")
                .containsEntry(ChampCommande.FOURNISSEUR, "Nom du fournisseur")
                .containsEntry(ChampCommande.COMMANDE, "Document d'achat")
                .containsEntry(ChampCommande.POSTE, "Poste")
                .containsEntry(ChampCommande.DATE_PREVUE, "Date de livraison")
                .containsEntry(ChampCommande.QUANTITE, "A livrer (quantité)")
                .containsEntry(ChampCommande.DATE_COMMANDE, "Date du document");
    }

    @Test
    void rattache_les_echeances_aux_articles_et_ignore_les_lignes_soldees() {
        entrepot.articles = List.of(article("100", "1000"), article("200", "1000"), article("200", "2000"));
        tableau = Doublures.tableau("c", List.of("Article", "Commande", "Date de livraison", "Reste à livrer"),
                List.of("000000000000000100", "4500", "20.01.2026", "48,000"),   // zéros SAP retirés
                List.of("100", "4501", "27.01.2026", "0"),                      // soldée : ignorée
                List.of("200", "4502", "20.01.2026", "10"),                     // deux sites possibles : rejet
                List.of("999", "4503", "20.01.2026", "10"),                     // article inconnu
                List.of("100", "4504", "", "10"));                              // sans date : rejet

        ResumeCommandes resume = service.importerCommandes(FICHIER, Map.of());

        assertThat(depot.commandes).containsExactly(new CommandeOuverte("100", "1000", null, "4500", null,
                new BigDecimal("48.000"), LocalDate.of(2026, 1, 20), null));
        assertThat(resume.nbLignes()).isEqualTo(1);
        assertThat(resume.valeur()).isEqualTo(480.0);
        assertThat(resume.nbRejets()).isEqualTo(4);
        assertThat(resume.rejets()).extracting(r -> r.motif()).anyMatch(m -> m.contains("plusieurs sites"))
                .anyMatch(m -> m.contains("999")).anyMatch(m -> m.contains("entièrement livrée"));
    }

    @Test
    void exige_les_articles_et_les_colonnes_obligatoires() {
        tableau = Doublures.tableau("c", List.of("Article", "Date de livraison"), List.of("100", "20.01.2026"));
        assertThatThrownBy(() -> service.importerCommandes(FICHIER, Map.of()))
                .isInstanceOf(ExtractionInvalideException.class).hasMessageContaining("Importez d'abord");

        entrepot.articles = List.of(article("100", "1000"));
        assertThatThrownBy(() -> service.importerCommandes(FICHIER, Map.of()))
                .isInstanceOf(ExtractionInvalideException.class).hasMessageContaining("Quantité restant à livrer");
    }
}
