package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.Calendrier;
import com.koob.domaine.modele.analyse.Calendrier.Fermeture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JoursOuvresTest {

    private static final LocalDate DEBUT_2025 = LocalDate.of(2025, 1, 1);
    private static final LocalDate FIN_2025 = LocalDate.of(2025, 12, 31);

    @ParameterizedTest(name = "Pâques {0} : {1}")
    @CsvSource({"2024, 2024-03-31", "2025, 2025-04-20", "2026, 2026-04-05", "2027, 2027-03-28", "2038, 2038-04-25"})
    void calcule_le_dimanche_de_paques(int annee, LocalDate attendu) {
        assertThat(JoursOuvres.paques(annee)).isEqualTo(attendu);
    }

    @Test
    void jours_feries_francais_2025() {
        assertThat(JoursOuvres.feries("FR", 2025)).containsExactlyInAnyOrder(
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 4, 21), LocalDate.of(2025, 5, 1),
                LocalDate.of(2025, 5, 8), LocalDate.of(2025, 5, 29), LocalDate.of(2025, 6, 9),
                LocalDate.of(2025, 7, 14), LocalDate.of(2025, 8, 15), LocalDate.of(2025, 11, 1),
                LocalDate.of(2025, 11, 11), LocalDate.of(2025, 12, 25));
    }

    @ParameterizedTest(name = "{0} : {1} jours ouvrés en 2025")
    @CsvSource({"'', 261", "FR, 251", "BE, 252", "LU, 251", "DE, 252", "ES, 254", "IT, 251", "GB, 253"})
    void compte_les_jours_ouvres_d_une_annee(String pays, int attendu) {
        // 2025 compte 261 jours du lundi au vendredi ; on retire les fériés qui tombent en semaine.
        assertThat(JoursOuvres.de(new Calendrier(pays, List.of())).entre(DEBUT_2025, FIN_2025)).isEqualTo(attendu);
    }

    @Test
    void reporte_les_feries_britanniques_tombant_un_week_end() {
        // 2027 : 25 et 26 décembre tombent samedi et dimanche, reportés aux lundi 27 et mardi 28.
        assertThat(JoursOuvres.feries("GB", 2027))
                .contains(LocalDate.of(2027, 12, 27), LocalDate.of(2027, 12, 28))
                .doesNotContain(LocalDate.of(2027, 12, 25), LocalDate.of(2027, 12, 26));
    }

    @Test
    void retire_les_fermetures_de_l_entreprise() {
        var conges = new Fermeture(LocalDate.of(2025, 8, 4), LocalDate.of(2025, 8, 22), "Congés d'été");
        var calendrier = JoursOuvres.de(new Calendrier("FR", List.of(conges)));
        // 15 jours de semaine du 4 au 22 août, dont le 15 août déjà férié : 14 jours de plus.
        assertThat(calendrier.entre(DEBUT_2025, FIN_2025)).isEqualTo(251 - 14);
        assertThat(calendrier.ouvre(LocalDate.of(2025, 8, 4))).isFalse();
        assertThat(calendrier.ouvre(LocalDate.of(2025, 8, 25))).isTrue();
        // Vendredi 1er août + 1 jour ouvré : le lundi 25, après les congés.
        assertThat(calendrier.plus(LocalDate.of(2025, 8, 1), 1)).isEqualTo(LocalDate.of(2025, 8, 25));
    }

    @Test
    void saute_les_feries_pour_dater_une_projection() {
        var france = JoursOuvres.de(new Calendrier("FR", List.of()));
        // Mercredi 30 avril 2025 + 1 : jeudi 1er mai est férié, donc vendredi 2 mai.
        assertThat(france.plus(LocalDate.of(2025, 4, 30), 1)).isEqualTo(LocalDate.of(2025, 5, 2));
        assertThat(JoursOuvres.SEMAINE.plus(LocalDate.of(2025, 4, 30), 1)).isEqualTo(LocalDate.of(2025, 5, 1));
        assertThat(france.plus(LocalDate.of(2025, 4, 30), 0)).isEqualTo(LocalDate.of(2025, 4, 30));
    }

    @Test
    void sans_calendrier_seuls_les_week_ends_sont_chomes() {
        assertThat(JoursOuvres.de(null)).isSameAs(JoursOuvres.SEMAINE);
        assertThat(JoursOuvres.de(Calendrier.AUCUN)).isSameAs(JoursOuvres.SEMAINE);
        assertThat(JoursOuvres.SEMAINE.ouvre(LocalDate.of(2025, 12, 25))).isTrue();
        assertThat(JoursOuvres.SEMAINE.ouvre(LocalDate.of(2025, 12, 27))).isFalse();
    }

    @Test
    void refuse_un_pays_inconnu_et_une_fermeture_a_l_envers() {
        assertThatThrownBy(() -> new Calendrier("XX", List.of())).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("XX");
        assertThatThrownBy(() -> new Fermeture(LocalDate.of(2025, 8, 22), LocalDate.of(2025, 8, 4), "Été"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Été");
        assertThatThrownBy(() -> new Fermeture(null, LocalDate.of(2025, 8, 4), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new Calendrier(" fr ", null)).isEqualTo(new Calendrier("FR", List.of()));
    }
}
