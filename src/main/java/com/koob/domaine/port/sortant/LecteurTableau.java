package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.Tableau;

/** Lit un fichier brut (CSV, texte...) en lignes et colonnes, sans l'interpréter. */
public interface LecteurTableau {

    /** @throws com.koob.domaine.modele.ExtractionInvalideException si le fichier est illisible ou vide */
    Tableau lire(FichierExtraction fichier);
}
