package com.koob.infra.duckdb;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.cube.ResultatRequete;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class RequetesLibresTest {

    private EntrepotCubeDuckDb entrepot;

    @BeforeEach
    void charger() {
        entrepot = new EntrepotCubeDuckDb("jdbc:duckdb:");
        entrepot.remplacer(
                List.of(new Article("A", "1000", "Vis", "PC", "VISSERIE", new BigDecimal("2")),
                        new Article("B", "1000", "Écrou", "PC", "VISSERIE", new BigDecimal("1"))),
                List.of(mvt("A", "-5"), mvt("A", "-3"), mvt("B", "-4")));
    }

    @AfterEach
    void fermer() throws Exception {
        entrepot.close();
    }

    private static MouvementStock mvt(String code, String quantite) {
        return new MouvementStock(code, "1000", "MAG1", LocalDate.parse("2025-01-10"), TypeMouvement.CONSOMMATION, "261",
                new BigDecimal(quantite));
    }

    @Test
    void lit_les_tables_publiees_avec_jointures_et_sous_requetes_nommees() {
        ResultatRequete r = entrepot.requeteLibre("""
                WITH conso AS (SELECT code_article, -sum(quantite) AS q FROM mouvements GROUP BY 1)
                SELECT a.code, a.designation, c.q, c.q * a.prix_unitaire AS valeur
                FROM conso c JOIN articles a ON a.code = c.code_article
                ORDER BY valeur DESC; -- les plus gros d'abord""", 100);

        assertThat(r.colonnes()).containsExactly("code", "designation", "q", "valeur");
        assertThat(r.lignes()).extracting(l -> l.get(0)).containsExactly("A", "B");
        assertThat(r.lignes().getFirst().get(3)).isEqualTo(new BigDecimal("16"));
        assertThat(r.tronque()).isFalse();
    }

    @Test
    void tronque_au_dela_de_la_limite() {
        ResultatRequete r = entrepot.requeteLibre("SELECT * FROM range(10)", 3);
        assertThat(r.lignes()).hasSize(3);
        assertThat(r.tronque()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DELETE FROM mouvements",
            "DROP TABLE fait_mouvement",
            "SELECT 1; DROP TABLE fait_mouvement",
            "SELECT 1; SELECT 2",
            "COPY fait_mouvement TO '/tmp/fuite.csv'",
            "ATTACH '/tmp/autre.db'",
            "INSTALL httpfs",
            "PRAGMA database_list",
            "SET enable_external_access = true",
            "CREATE TABLE t AS SELECT 1",
            "SELECT * FROM read_csv('/etc/passwd')",
            "SELECT * FROM read_text('/etc/passwd')",
            "SELECT * FROM '/etc/passwd'",
            "SELECT * FROM glob('/*')",
            "SELECT getenv('HOME')",
            "SELECT current_setting('temp_directory')",
            "SELECT * FROM duckdb_settings()",
            "SELECT * FROM duckdb_tables",
            "SELECT * FROM information_schema.tables",
            "SELECT * FROM main.dim_article",
            "SELECT * FROM dim_article",
            "SELECT * FROM fait_mouvement",
            "WITH dim_article AS (SELECT * FROM dim_article) SELECT * FROM dim_article",
            "WITH duckdb_settings AS (SELECT * FROM duckdb_settings) SELECT * FROM duckdb_settings",
            "SELECT * FROM query('SELECT * FROM fait_mouvement')",
            "SELECT * FROM (SELECT * FROM read_csv_auto('x.csv'))",
            "SELECT (SELECT count(*) FROM read_parquet('x.parquet'))",
            "SHOW TABLES",
            "SHOW ALL TABLES",
            "DESCRIBE dim_article",
            "SUMMARIZE fait_mouvement",
            "SUMMARIZE SELECT * FROM read_csv('x.csv')",
            "SELECT * FROM range(3), read_csv('x.csv')",
            "SELECT nextval('s')",
            "SELECT 1 FROM mouvements WHERE code_article IN (SELECT code FROM sqlite_master)",
            "EXPORT DATABASE '/tmp/x'",
            "CALL duckdb_settings()",
            "SELECT * FROM (",
    })
    void refuse_tout_ce_qui_n_est_pas_une_lecture_des_tables_publiees(String sql) {
        assertThatThrownBy(() -> entrepot.requeteLibre(sql, 100)).isInstanceOf(IllegalArgumentException.class);
        // La base est intacte.
        assertThat(entrepot.requeteLibre("SELECT count(*) AS n FROM mouvements", 10).lignes().getFirst().getFirst())
                .isEqualTo(3L);
    }

    @Test
    void decrit_et_resume_les_tables_publiees() {
        assertThat(entrepot.requeteLibre("DESCRIBE mouvements", 50).lignes()).extracting(l -> l.getFirst())
                .contains("code_article", "quantite");
        assertThat(entrepot.requeteLibre("SUMMARIZE mouvements", 50).lignes()).isNotEmpty();
    }

    @Test
    void explique_les_tables_disponibles() {
        assertThatThrownBy(() -> entrepot.requeteLibre("SELECT * FROM stocks", 10))
                .hasMessageContaining("articles, mouvements, receptions, commandes_ouvertes");
    }

    @Test
    void retire_les_points_virgules_et_commentaires_de_fin_en_temps_lineaire() {
        assertEquals("SELECT 1", RequetesLibres.sansFin("SELECT 1;"));
        assertEquals("SELECT 1", RequetesLibres.sansFin("SELECT 1; -- fin\n -- encore\n;"));
        assertEquals("SELECT ';' -- a;b", RequetesLibres.sansFin("SELECT ';' -- a;b"));
        assertEquals("SELECT 1 -- x", RequetesLibres.sansFin("SELECT 1 -- x"));
        String piege = ";" + "--".repeat(50_000);
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(1), () -> RequetesLibres.sansFin(piege));
    }
}
