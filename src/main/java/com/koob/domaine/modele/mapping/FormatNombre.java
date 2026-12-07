package com.koob.domaine.modele.mapping;

/** Séparateur décimal des nombres du fichier source. */
public enum FormatNombre {
    /** Détection : « 1.234,5 » et « 1,234.5 » sont non ambigus ; « 2.552 » seul est lu 2,552. */
    AUTO,
    /** Format français / allemand : « 2.552,000 » ou « 2.552 » = deux mille cinq cent cinquante-deux. */
    VIRGULE_DECIMALE,
    /** Format anglais : « 2,552.000 » ou « 2,552 » = deux mille cinq cent cinquante-deux. */
    POINT_DECIMAL
}
