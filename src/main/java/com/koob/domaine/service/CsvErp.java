package com.koob.domaine.service;

import com.koob.domaine.modele.CelluleCsv;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.FormatNombre;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.SourceChamp;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Écriture des fichiers de chargement ERP : noms de colonnes, nombres et dates au format du mapping de l'extraction,
 * pour que le fichier se recharge avec les mêmes outils que l'extraction.
 */
final class CsvErp {

    static final String SEPARATEUR = ";";
    static final String FIN_LIGNE = "\r\n";

    private CsvErp() {
    }

    /** Nom de colonne du mapping pour ce champ, sinon le libellé par défaut. */
    static String colonne(Mapping mapping, ChampCible champ, String defaut) {
        return mapping.source(champ).filter(s -> !s.estFixe()).map(SourceChamp::colonne).orElse(defaut);
    }

    /** Nombre sans zéro superflu, trois décimales au plus, avec le séparateur décimal du mapping. */
    static String nombre(double valeur, FormatNombre format) {
        String texte = BigDecimal.valueOf(valeur).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        return format == FormatNombre.VIRGULE_DECIMALE ? texte.replace('.', ',') : texte;
    }

    /** Date au motif du mapping (ex. dd.MM.yyyy pour SAP), sinon au format ISO. */
    static String date(LocalDate date, Mapping mapping) {
        if (date == null) {
            return "";
        }
        if (mapping.formatDate() == null) {
            return date.toString();
        }
        try {
            return date.format(DateTimeFormatter.ofPattern(mapping.formatDate()));
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            return date.toString();
        }
    }

    /** Texte protégé contre l'injection de formule et mis entre guillemets si besoin. */
    static String cellule(String valeur) {
        if (valeur == null) {
            return "";
        }
        valeur = CelluleCsv.neutraliser(valeur);
        return valeur.contains(SEPARATEUR) || valeur.contains("\"") || valeur.contains("\n")
                ? "\"" + valeur.replace("\"", "\"\"") + "\"" : valeur;
    }
}
