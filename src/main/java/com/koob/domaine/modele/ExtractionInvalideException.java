package com.koob.domaine.modele;

/** L'extraction fournie ne peut pas être exploitée (fichier manquant, colonnes obligatoires absentes...). */
public class ExtractionInvalideException extends RuntimeException {

    public ExtractionInvalideException(String message) {
        super(message);
    }

    public ExtractionInvalideException(String message, Throwable cause) {
        super(message, cause);
    }
}
