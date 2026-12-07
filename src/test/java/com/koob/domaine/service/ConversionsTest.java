package com.koob.domaine.service;

import com.koob.domaine.modele.mapping.FormatNombre;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConversionsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1.234,500|1234.500",
            "12,000-|-12.000",
            "-3,5|-3.5",
            "1 234,5|1234.5",
            "1,234.5|1234.5",
            "12.5|12.5",
            "1.234.567|1234567",
            "+7|7",
            "0|0"})
    void lit_les_nombres_au_format_erp(String brut, String attendu) {
        assertThat(Conversions.nombre(brut)).isEqualByComparingTo(new BigDecimal(attendu));
    }

    @Test
    void leve_l_ambiguite_avec_un_format_impose() {
        assertThat(Conversions.nombre("2.552")).isEqualByComparingTo("2.552");
        assertThat(Conversions.nombre("2.552", FormatNombre.VIRGULE_DECIMALE)).isEqualByComparingTo("2552");
        assertThat(Conversions.nombre("2.552,5-", FormatNombre.VIRGULE_DECIMALE)).isEqualByComparingTo("-2552.5");
        assertThat(Conversions.nombre("2,552", FormatNombre.POINT_DECIMAL)).isEqualByComparingTo("2552");
        assertThat(Conversions.nombre("2,552.25", FormatNombre.POINT_DECIMAL)).isEqualByComparingTo("2552.25");
    }

    @Test
    void refuse_un_nombre_vide_ou_illisible() {
        assertThatThrownBy(() -> Conversions.nombre(" ")).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> Conversions.nombre("abc")).isInstanceOf(NumberFormatException.class);
    }

    @ParameterizedTest
    @CsvSource({"03.02.2025", "3.2.2025", "03/02/2025", "2025-02-03", "20250203", "2025-02-03 00:00:00"})
    void lit_les_dates_au_format_erp(String brut) {
        assertThat(Conversions.date(brut)).isEqualTo(LocalDate.of(2025, 2, 3));
    }

    @Test
    void applique_un_format_de_date_impose() {
        assertThat(Conversions.date("02/03/2025", "MM/dd/yyyy")).isEqualTo(LocalDate.of(2025, 2, 3));
        assertThatThrownBy(() -> Conversions.date("2025-02-03", "dd.MM.yyyy")).isInstanceOf(DateTimeParseException.class);
    }

    @Test
    void refuse_une_date_illisible() {
        assertThatThrownBy(() -> Conversions.date("31.02.2025")).isInstanceOf(DateTimeParseException.class);
    }

    @Test
    void ignore_l_heure_des_horodatages_iso_et_des_formats_imposes() {
        assertThat(Conversions.date("2025-03-03T00:00:00")).isEqualTo(LocalDate.of(2025, 3, 3));
        assertThat(Conversions.date("2025-04-01 09:12:00")).isEqualTo(LocalDate.of(2025, 4, 1));
        assertThat(Conversions.date("1/15/2025 10:00", "M/d/yyyy")).isEqualTo(LocalDate.of(2025, 1, 15));
    }
}
