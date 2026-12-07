package com.koob.domaine.service;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.mapping.ApercuFichier;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.Mapping;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceMappingTest {

    private final Doublures.Depot depot = new Doublures.Depot(Doublures.mappingSimple().avecPredefini(true));

    @Test
    void propose_un_mapping_a_partir_des_entetes_et_liste_les_codes() {
        Tableau mb51 = Doublures.tableau("mb51",
                List.of("Article", "Division", "Magasin", "Type de mouvement", "Date comptable", "Quantité", "Texte"),
                List.of("1", "1000", "MAG1", "261", "02.01.2025", "1-", "a"),
                List.of("1", "1000", "MAG1", "101", "03.01.2025", "5", "b"));
        var service = new ServiceMapping(depot, fichier -> mb51);

        ApercuFichier apercu = service.apercu(
                new FichierExtraction(NatureFichier.MOUVEMENTS, "mb51", new ByteArrayInputStream(new byte[0])));

        assertThat(apercu.proposition()).containsEntry(ChampCible.MOUVEMENT_ARTICLE, "Article")
                .containsEntry(ChampCible.MOUVEMENT_SITE, "Division")
                .containsEntry(ChampCible.MOUVEMENT_TYPE, "Type de mouvement")
                .containsEntry(ChampCible.MOUVEMENT_DATE, "Date comptable")
                .containsEntry(ChampCible.MOUVEMENT_QUANTITE, "Quantité")
                .doesNotContainKey(ChampCible.MOUVEMENT_SENS);
        assertThat(apercu.valeursDistinctes()).containsEntry("Type de mouvement", List.of("101", "261"));
        assertThat(apercu.nbLignes()).isEqualTo(2);
    }

    @Test
    void protege_les_mappings_predefinis() {
        var service = new ServiceMapping(depot, fichier -> null);

        assertThatThrownBy(() -> service.enregistrer(Doublures.mappingSimple()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("prédéfini");
        assertThatThrownBy(() -> service.supprimer("simple"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void enregistre_un_mapping_utilisateur_complet_et_refuse_un_incomplet() {
        var service = new ServiceMapping(depot, fichier -> null);
        Mapping copie = new Mapping("ma-copie", "Ma copie", null, true, Doublures.mappingSimple().champs(), null,
                Map.of(), null, null, Set.of(), false, null);

        assertThat(service.enregistrer(copie).predefini()).isFalse();
        assertThat(depot.obtenir("ma-copie")).isPresent();
        assertThatThrownBy(() -> service.enregistrer(new Mapping("vide", null, null, false, Map.of(), null,
                Map.of(), null, null, Set.of(), false, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("incomplet");
    }

    @Test
    void reconnait_les_en_tetes_anglais_et_d_autres_erp() {
        Tableau bc = Doublures.tableau("bc", List.of("Posting Date", "Entry Type", "Item No.", "Location Code", "Quantity"));
        assertThat(ServiceMapping.proposer(bc, ChampCible.de(NatureFichier.MOUVEMENTS))).containsAllEntriesOf(Map.of(
                ChampCible.MOUVEMENT_ARTICLE, "Item No.", ChampCible.MOUVEMENT_DATE, "Posting Date",
                ChampCible.MOUVEMENT_TYPE, "Entry Type", ChampCible.MOUVEMENT_MAGASIN, "Location Code",
                ChampCible.MOUVEMENT_QUANTITE, "Quantity"));

        Tableau odoo = Doublures.tableau("odoo", List.of("Référence interne", "Nom", "Catégorie de produit", "Coût", "Quantité en stock"));
        assertThat(ServiceMapping.proposer(odoo, ChampCible.de(NatureFichier.ARTICLES))).containsAllEntriesOf(Map.of(
                ChampCible.ARTICLE_CODE, "Référence interne", ChampCible.ARTICLE_DESIGNATION, "Nom",
                ChampCible.ARTICLE_FAMILLE, "Catégorie de produit", ChampCible.ARTICLE_PRIX, "Coût",
                ChampCible.ARTICLE_STOCK, "Quantité en stock"));
    }
}
