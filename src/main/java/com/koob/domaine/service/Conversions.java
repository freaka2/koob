package com.koob.domaine.service;

import com.koob.domaine.modele.mapping.FormatNombre;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.stream.Stream;

/** Conversion des valeurs texte des exports ERP (formats français, anglais et SAP). */
public final class Conversions {

    /** Résolution stricte : un 31.02 est une erreur, pas un 28.02. */
    private static final List<DateTimeFormatter> FORMATS_DATE = Stream.of(
                    "d.M.uuuu", "d/M/uuuu", "d-M-uuuu", "uuuu-M-d", "uuuuMMdd")
            .map(motif -> DateTimeFormatter.ofPattern(motif).withResolverStyle(ResolverStyle.STRICT))
            .toList();

    private Conversions() {
    }

    /**
     * Accepte « 1.234,500 », « 1 234,5 », « 1,234.5 », « 12.5 », et le signe moins placé
     * après le nombre comme dans les listes SAP (« 12,000- »).
     *
     * @throws NumberFormatException si le texte n'est pas un nombre
     */
    public static BigDecimal nombre(String brut) {
        return nombre(brut, FormatNombre.AUTO);
    }

    /** Avec un séparateur décimal imposé par le mapping, qui lève l'ambiguïté de « 2.552 » ou « 2,552 ». */
    public static BigDecimal nombre(String brut, FormatNombre format) {
        if (format != null && format != FormatNombre.AUTO) {
            boolean virgule = format == FormatNombre.VIRGULE_DECIMALE;
            String s = brut.strip().replace(" ", "").replace(" ", "").replace(" ", "")
                    .replace(virgule ? "." : ",", "");
            return nombre(virgule ? s : s.replace('.', ','));
        }
        String s = brut.strip().replace(" ", "").replace(" ", "").replace(" ", "");
        boolean negatif = false;
        if (s.endsWith("-")) {
            negatif = true;
            s = s.substring(0, s.length() - 1);
        } else if (s.startsWith("-")) {
            negatif = true;
            s = s.substring(1);
        } else if (s.startsWith("+")) {
            s = s.substring(1);
        }
        if (s.isEmpty()) {
            throw new NumberFormatException("Nombre vide");
        }
        int virgule = s.lastIndexOf(',');
        int point = s.lastIndexOf('.');
        if (virgule >= 0 && point >= 0) {
            s = virgule > point ? s.replace(".", "").replace(',', '.') : s.replace(",", "");
        } else if (virgule >= 0) {
            s = compter(s, ',') > 1 ? s.replace(",", "") : s.replace(',', '.');
        } else if (point >= 0 && compter(s, '.') > 1) {
            s = s.replace(".", "");
        }
        BigDecimal valeur = new BigDecimal(s);
        return negatif ? valeur.negate() : valeur;
    }

    /**
     * Accepte JJ.MM.AAAA (SAP), JJ/MM/AAAA, JJ-MM-AAAA, AAAA-MM-JJ et AAAAMMJJ ; une heure éventuelle est ignorée.
     *
     * @throws DateTimeParseException si aucun format ne convient
     */
    public static LocalDate date(String brut) {
        String s = sansHeure(brut);
        for (DateTimeFormatter format : FORMATS_DATE) {
            try {
                return LocalDate.parse(s, format);
            } catch (DateTimeParseException ignoree) {
                // format suivant
            }
        }
        throw new DateTimeParseException("Date non reconnue : " + brut, brut, 0);
    }

    /** Avec un motif imposé par le mapping (ex. « dd.MM.yyyy ») ; motif nul = détection automatique. */
    public static LocalDate date(String brut, String motif) {
        if (motif == null) {
            return date(brut);
        }
        String format = motif.replace('y', 'u');
        String s = format.contains(" ") || format.contains("H") ? brut.strip() : sansHeure(brut);
        return LocalDate.parse(s, DateTimeFormatter.ofPattern(format).withResolverStyle(ResolverStyle.STRICT));
    }

    /** Retire une heure éventuelle : « 15/01/2025 08:30 », « 2025-01-15T08:30:00Z ». */
    private static String sansHeure(String brut) {
        String s = brut.strip();
        int t = s.indexOf('T');
        if (t == 10 && s.length() > 11 && Character.isDigit(s.charAt(11))) {
            s = s.substring(0, t);
        }
        int espace = s.indexOf(' ');
        return espace > 0 ? s.substring(0, espace) : s;
    }

    private static long compter(String texte, char caractere) {
        return texte.chars().filter(c -> c == caractere).count();
    }
}
