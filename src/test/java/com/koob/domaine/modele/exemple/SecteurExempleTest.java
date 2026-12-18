package com.koob.domaine.modele.exemple;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecteurExempleTest {

    @Test
    void reconnait_les_secteurs_sans_tenir_compte_de_la_casse() {
        assertThat(SecteurExemple.depuis(null)).isEqualTo(SecteurExemple.MECANIQUE);
        assertThat(SecteurExemple.depuis("  ")).isEqualTo(SecteurExemple.MECANIQUE);
        assertThat(SecteurExemple.depuis("agroalimentaire")).isEqualTo(SecteurExemple.AGROALIMENTAIRE);
        assertThat(SecteurExemple.depuis(" Negoce ")).isEqualTo(SecteurExemple.NEGOCE);
        assertThat(SecteurExemple.depuis("BTP")).isEqualTo(SecteurExemple.BTP);
        assertThat(SecteurExemple.MECANIQUE.entreprise()).isEqualTo("Exemple · Mécanique de précision");
    }

    @Test
    void refuse_un_secteur_inconnu() {
        assertThatThrownBy(() -> SecteurExemple.depuis("chimie")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Secteur d'exemple inconnu : chimie");
        assertThatThrownBy(() -> SecteurExemple.depuis("../sap")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SecteurExemple.depuis("négoce")).isInstanceOf(IllegalArgumentException.class);
    }
}
