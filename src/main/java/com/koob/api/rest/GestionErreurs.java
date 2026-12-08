package com.koob.api.rest;

import com.koob.domaine.modele.acces.AccesRefuseException;

import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.mapping.MappingIntrouvableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Traduit les erreurs métier en réponses HTTP 400 lisibles (RFC 9457). */
@RestControllerAdvice
public class GestionErreurs {

    @ExceptionHandler(ExtractionInvalideException.class)
    public ProblemDetail extractionInvalide(ExtractionInvalideException e) {
        var probleme = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        probleme.setTitle("Extraction invalide");
        return probleme;
    }

    @ExceptionHandler(MappingIntrouvableException.class)
    public ProblemDetail mappingIntrouvable(MappingIntrouvableException e) {
        var probleme = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        probleme.setTitle("Mapping introuvable");
        return probleme;
    }

    @ExceptionHandler(AccesRefuseException.class)
    public ProblemDetail accesRefuse(AccesRefuseException e) {
        var probleme = ProblemDetail.forStatusAndDetail(
                e.authentification() ? HttpStatus.UNAUTHORIZED : HttpStatus.FORBIDDEN, e.getMessage());
        probleme.setTitle(e.authentification() ? "Accès refusé" : "Action non autorisée");
        return probleme;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail requeteInvalide(IllegalArgumentException e) {
        var probleme = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        probleme.setTitle("Requête invalide");
        return probleme;
    }
}
