package com.koob.api.rest;

import com.koob.domaine.modele.exemple.SecteurExemple;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class HabillageExempleTest {

    private static String lire(String fichier) throws IOException {
        try (InputStream in = HabillageExempleTest.class.getResourceAsStream("/exemples/sap/" + fichier)) {
            return new String(in.readAllBytes(), HabillageExemple.encodage(fichier));
        }
    }

    private static String habiller(HabillageExemple h, String fichier) throws IOException {
        try (InputStream in = HabillageExempleTest.class.getResourceAsStream("/exemples/sap/" + fichier)) {
            return new String(h.habiller(fichier, in).readAllBytes(), HabillageExemple.encodage(fichier));
        }
    }

    private static List<String[]> lignes(String texte) {
        return texte.lines().skip(1).filter(l -> !l.isBlank()).map(l -> l.split(";", -1)).toList();
    }

    @Test
    void la_mecanique_reste_l_exemple_de_base() {
        assertThat(HabillageExemple.pour(SecteurExemple.MECANIQUE, "")).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = SecteurExemple.class, names = {"AGROALIMENTAIRE", "NEGOCE", "BTP"})
    void habille_les_articles_sans_toucher_aux_quantites_ni_aux_prix(SecteurExemple secteur) throws IOException {
        String base = lire(HabillageExemple.ARTICLES);
        HabillageExemple h = HabillageExemple.pour(secteur, base);
        String habille = habiller(h, HabillageExemple.ARTICLES);

        assertThat(habille.lines().findFirst()).isEqualTo(base.lines().findFirst());
        List<String[]> avant = lignes(base), apres = lignes(habille);
        assertThat(apres).hasSameSizeAs(avant);
        Map<String, String> designation = new HashMap<>();
        Set<String> familles = new HashSet<>();
        for (int i = 0; i < avant.size(); i++) {
            String[] a = avant.get(i), b = apres.get(i);
            assertThat(b).hasSameSizeAs(a);
            assertThat(b[0]).isEqualTo(a[0]);
            assertThat(b[1]).isNotEqualTo(a[1]);
            assertThat(b[4]).isNotEqualTo(a[4]);
            familles.add(b[4]);
            // Unité, prix, stock, délai et paramètres : inchangés.
            for (int c = 2; c < a.length; c++) {
                if (c != 4) {
                    assertThat(b[c]).as("colonne %d", c).isEqualTo(a[c]);
                }
            }
            // Un article garde la même désignation sur ses deux sites.
            assertThat(designation.putIfAbsent(b[0], b[1])).isIn(null, b[1]);
        }
        assertThat(familles).hasSize(6);
        // Deux articles différents n'ont jamais la même désignation.
        assertThat(new HashSet<>(designation.values())).hasSize(designation.size());
    }

    @ParameterizedTest
    @EnumSource(value = SecteurExemple.class, names = {"AGROALIMENTAIRE", "NEGOCE", "BTP"})
    void renomme_fournisseurs_et_postes_de_facon_coherente(SecteurExemple secteur) throws IOException {
        HabillageExemple h = HabillageExemple.pour(secteur, lire(HabillageExemple.ARTICLES));

        Set<String> fournisseurs = new HashSet<>();
        lignes(habiller(h, HabillageExemple.RECEPTIONS)).forEach(c -> fournisseurs.add(c[2] + "=" + c[3]));
        lignes(habiller(h, HabillageExemple.COMMANDES)).forEach(c -> fournisseurs.add(c[2] + "=" + c[3]));
        assertThat(fournisseurs).hasSize(6).noneMatch(f -> f.contains("Asie") || f.contains("Polymères"));

        Set<String> postes = new HashSet<>();
        lignes(habiller(h, HabillageExemple.POSTES)).forEach(c -> postes.add(c[0]));
        assertThat(postes).hasSize(6).doesNotContain("INJ", "DEC", "ASM1");
        assertThat(lignes(habiller(h, HabillageExemple.AFFECTATIONS))).allSatisfy(c -> assertThat(postes).contains(c[3]));
    }

    @Test
    void le_negoce_vend_ce_que_l_industrie_consomme() throws IOException {
        String base = lire(HabillageExemple.MOUVEMENTS);
        HabillageExemple h = HabillageExemple.pour(SecteurExemple.NEGOCE, lire(HabillageExemple.ARTICLES));
        List<String[]> avant = lignes(base), apres = lignes(habiller(h, HabillageExemple.MOUVEMENTS));

        assertThat(apres).hasSameSizeAs(avant).noneMatch(c -> c[3].equals("261") || c[3].equals("262"));
        long ventesAttendues = avant.stream().filter(c -> List.of("261", "601").contains(c[3])).count();
        assertThat(apres.stream().filter(c -> c[3].equals("601")).count()).isEqualTo(ventesAttendues);
        // L'agroalimentaire fabrique : ses mouvements ne changent pas.
        HabillageExemple agro = HabillageExemple.pour(SecteurExemple.AGROALIMENTAIRE, lire(HabillageExemple.ARTICLES));
        assertThat(habiller(agro, HabillageExemple.MOUVEMENTS)).isEqualTo(base);
    }

    @Test
    void retire_les_zeros_de_tete_des_codes_article() {
        assertThat(HabillageExemple.article("000000000000200000")).isEqualTo("200000");
        assertThat(HabillageExemple.article("0")).isEqualTo("0");
        assertThat(HabillageExemple.combiner(List.of("A", "B"), List.of("x", "y"))).containsExactly("A, x", "B, x", "A, y", "B, y");
    }
}
