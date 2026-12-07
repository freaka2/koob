package com.koob.infra.extraction;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.Tableau;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class LecteurTableauTexteTest {

    private final LecteurTableauTexte lecteur = new LecteurTableauTexte();

    private Tableau lire(String contenu, Charset encodage) {
        return lecteur.lire(new FichierExtraction(NatureFichier.MOUVEMENTS, "f", new ByteArrayInputStream(contenu.getBytes(encodage))));
    }

    @Test
    void detecte_le_point_virgule_et_le_windows_1252() {
        Tableau t = lire("Article;Quantité\r\nA;\"1,5\"\r\n", Charset.forName("windows-1252"));

        assertThat(t.entetes()).containsExactly("Article", "Quantité");
        assertThat(t.colonne("quantite")).isEqualTo(1);
        assertThat(t.lignes()).singleElement().satisfies(l -> assertThat(l.valeur(1)).isEqualTo("1,5"));
    }

    @Test
    void lit_le_format_liste_sap_a_barres_verticales() {
        Tableau t = lire("""
                --------------------------
                | MATNR | BWART | MENGE  |
                --------------------------
                | A-1   | 261   | 5,000- |
                --------------------------
                """, StandardCharsets.UTF_8);

        assertThat(t.entetes()).containsExactly("MATNR", "BWART", "MENGE");
        assertThat(t.lignes()).singleElement().satisfies(l -> {
            assertThat(l.numero()).isEqualTo(4);
            assertThat(l.valeur(2)).isEqualTo("5,000-");
        });
    }

    @Test
    void gere_les_guillemets_et_la_virgule() {
        Tableau t = lire("﻿code,libelle\nA,\"Vis \"\"M6\"\", inox\"\n", StandardCharsets.UTF_8);

        assertThat(t.entetes()).containsExactly("code", "libelle");
        assertThat(t.lignes().getFirst().valeur(1)).isEqualTo("Vis \"M6\", inox");
    }
}
