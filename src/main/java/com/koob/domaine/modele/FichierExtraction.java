package com.koob.domaine.modele;

import java.io.InputStream;
import java.util.Objects;

/** Fichier brut issu d'un ERP. Le flux reste sous la responsabilité de l'appelant. */
public record FichierExtraction(NatureFichier nature, String nom, InputStream contenu) {

    public FichierExtraction {
        Objects.requireNonNull(nature, "nature du fichier");
        Objects.requireNonNull(contenu, "contenu du fichier");
        nom = nom == null || nom.isBlank() ? nature.name().toLowerCase() : nom;
    }
}
