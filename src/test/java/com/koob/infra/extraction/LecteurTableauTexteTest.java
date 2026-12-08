package com.koob.infra.extraction;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.Tableau;
import org.junit.jupiter.api.Test;

import com.koob.domaine.modele.ExtractionInvalideException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.zip.GZIPOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LecteurTableauTexteTest {

    private final LecteurTableauTexte lecteur = new LecteurTableauTexte();

    private static java.util.List<Tableau.Ligne> liste(Tableau t) {
        var lignes = new java.util.ArrayList<Tableau.Ligne>();
        t.lignes().forEach(lignes::add);
        return lignes;
    }

    private Tableau lire(String contenu, Charset encodage) {
        return lecteur.lire(new FichierExtraction(NatureFichier.MOUVEMENTS, "f", new ByteArrayInputStream(contenu.getBytes(encodage))));
    }

    @Test
    void detecte_le_point_virgule_et_le_windows_1252() {
        Tableau t = lire("Article;Quantité\r\nA;\"1,5\"\r\n", Charset.forName("windows-1252"));

        assertThat(t.entetes()).containsExactly("Article", "Quantité");
        assertThat(t.colonne("quantite")).isEqualTo(1);
        assertThat(liste(t)).singleElement().satisfies(l -> assertThat(l.valeur(1)).isEqualTo("1,5"));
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
        assertThat(liste(t)).singleElement().satisfies(l -> {
            assertThat(l.numero()).isEqualTo(4);
            assertThat(l.valeur(2)).isEqualTo("5,000-");
        });
    }

    @Test
    void gere_les_guillemets_et_la_virgule() {
        Tableau t = lire("﻿code,libelle\nA,\"Vis \"\"M6\"\", inox\"\n", StandardCharsets.UTF_8);

        assertThat(t.entetes()).containsExactly("code", "libelle");
        assertThat(t.lignes().iterator().next().valeur(1)).isEqualTo("Vis \"M6\", inox");
    }

    @Test
    void lit_un_fichier_compresse_en_gzip() throws Exception {
        var compresse = new ByteArrayOutputStream();
        try (var gz = new GZIPOutputStream(compresse)) {
            gz.write("Article;Quantité\nA;1\nB;2\n".getBytes(StandardCharsets.UTF_8));
        }
        Tableau t = lecteur.lire(new FichierExtraction(NatureFichier.MOUVEMENTS, "f.csv", new ByteArrayInputStream(compresse.toByteArray())));

        assertThat(t.entetes()).containsExactly("Article", "Quantité");
        assertThat(liste(t)).extracting(l -> l.valeur(0)).containsExactly("A", "B");
    }

    @Test
    void refuse_un_fichier_compresse_trop_gros_une_fois_decompresse() throws Exception {
        var compresse = new ByteArrayOutputStream();
        try (var gz = new GZIPOutputStream(compresse)) {
            gz.write("Article;Quantité\n".getBytes(StandardCharsets.UTF_8));
            gz.write("A;1\n".repeat(100_000).getBytes(StandardCharsets.UTF_8));
        }
        var petit = new LecteurTableauTexte(256 * 1024);

        assertThatThrownBy(() -> petit.lire(new FichierExtraction(NatureFichier.MOUVEMENTS, "f.csv",
                new ByteArrayInputStream(compresse.toByteArray()))).lignes().forEach(l -> { }))
                .isInstanceOf(ExtractionInvalideException.class).hasMessageContaining("décompressé");
    }

    @Test
    void passe_en_windows_1252_au_premier_accent_meme_loin_dans_le_fichier() {
        String debut = "Article;Libellé\n" + "A;texte ascii\n".repeat(20_000);
        byte[] octets = (debut + "Z;Pièce détachée\n").getBytes(Charset.forName("windows-1252"));
        Tableau t = lecteur.lire(new FichierExtraction(NatureFichier.ARTICLES, "f.csv", new ByteArrayInputStream(octets)));

        assertThat(t.entetes()).containsExactly("Article", "Libellé");
        Tableau.Ligne derniere = null;
        for (Tableau.Ligne l : t.lignes()) {
            derniere = l;
        }
        assertThat(derniere.valeur(1)).isEqualTo("Pièce détachée");
        assertThat(derniere.numero()).isEqualTo(20_002);
    }

    @Test
    void les_lignes_ne_se_lisent_qu_une_fois() {
        Tableau t = lire("a;b\n1;2\n", StandardCharsets.UTF_8);
        t.lignes().forEach(l -> { });

        assertThatThrownBy(() -> t.lignes().iterator()).isInstanceOf(IllegalStateException.class);
    }
}
