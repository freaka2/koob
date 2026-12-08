package com.koob.infra.hebergement;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.acces.AccesRefuseException;
import com.koob.domaine.modele.organisation.Organisation;
import com.koob.domaine.modele.organisation.PosteTravail;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Chiffrement réel sur disque : rien de lisible sans la clé, et tout se relit avec elle. */
class CoffreEspacesFichiersTest {

    static final String SECRET = "Turbine-confidentielle-X42";
    static final String ID = "ABCDEFGHJKMNPQRSTVWX";

    @TempDir
    Path racine;

    CoffreEspacesFichiers coffre() {
        return new CoffreEspacesFichiers(racine, JsonMapper.builder().build(), List.of(), 128, Clock.systemUTC());
    }

    static Article article() {
        return new Article("P-001", "1000", SECRET, "PC", "SOUS-ENS", new BigDecimal("12.50"), new BigDecimal("40"),
                10, null, null, null, null);
    }

    static MouvementStock sortie(int jour) {
        return new MouvementStock("P-001", "1000", "MAG", LocalDate.of(2026, 1, jour), TypeMouvement.CONSOMMATION,
                "261", new BigDecimal("-3"));
    }

    @Test
    void les_donnees_sont_chiffrees_sur_disque_et_se_relisent_avec_la_cle() throws IOException {
        var coffre = coffre();
        String cle = coffre.creer(ID);

        try (var ouverture = coffre.ouvrir(ID, cle)) {
            var depots = EspaceCourant.exiger();
            depots.cube().remplacer(List.of(article()), List.of(sortie(5), sortie(6)));
            depots.organisation().enregistrer(Organisation.VIDE.avecPoste(PosteTravail.simple("POSTE-" + SECRET)));
        }

        // Aucun fichier de l'espace ne contient le secret en clair (désignation, nom de poste)
        try (Stream<Path> fichiers = Files.walk(racine)) {
            for (Path f : fichiers.filter(Files::isRegularFile).toList()) {
                assertThat(new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1))
                        .as(f.toString()).doesNotContain(SECRET).doesNotContain("P-001");
            }
        }

        // Le coffre est vidé de la mémoire puis rouvert depuis le disque
        coffre.fermerInactifs(Duration.ZERO);
        assertThat(coffre.nbOuverts()).isZero();
        try (var ouverture = coffre.ouvrir(ID, cle)) {
            var depots = EspaceCourant.exiger();
            assertThat(depots.cube().articles()).extracting(Article::designation).containsExactly(SECRET);
            assertThat(depots.cube().etat().nbMouvements()).isEqualTo(2);
            assertThat(depots.organisation().charger().postes()).hasSize(1);
        }
        assertThatThrownBy(EspaceCourant::exiger).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void une_autre_cle_est_refusee_meme_si_l_espace_est_deja_ouvert() {
        var coffre = coffre();
        String cle = coffre.creer(ID);
        String autre = coffre.creer("ZYXWVTSRQPNMKJHGFEDC");

        assertThatThrownBy(() -> coffre.ouvrir(ID, autre)).isInstanceOf(AccesRefuseException.class);
        try (var ouverture = coffre.ouvrir(ID, cle)) {
            assertThatThrownBy(() -> coffre.ouvrir(ID, autre)).isInstanceOf(AccesRefuseException.class);
        }
        assertThatThrownBy(() -> coffre.ouvrir(ID, "pas-une-cle")).isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void detruire_efface_tout() {
        var coffre = coffre();
        String cle = coffre.creer(ID);
        try (var ouverture = coffre.ouvrir(ID, cle)) {
            EspaceCourant.exiger().cube().remplacer(List.of(article()), List.of(sortie(5)));
        }
        assertThat(coffre.taille(ID)).isPositive();
        coffre.detruire(ID);
        assertThat(racine.resolve(ID)).doesNotExist();
        assertThatThrownBy(() -> coffre.ouvrir(ID, cle)).hasMessageContaining("inconnu");
    }
}
