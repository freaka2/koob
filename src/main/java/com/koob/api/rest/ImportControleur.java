package com.koob.api.rest;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.port.entrant.ImporterExtraction;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

@RestController
@RequestMapping("/api/imports")
public class ImportControleur {

    static final String MAPPING_EXEMPLE = "sap-mb51";
    private static final String EXEMPLE_ARTICLES = "exemples/sap/articles.csv";
    private static final String EXEMPLE_MOUVEMENTS = "exemples/sap/mouvements-mb51.csv";

    private final ImporterExtraction importerExtraction;

    public ImportControleur(ImporterExtraction importerExtraction) {
        this.importerExtraction = importerExtraction;
    }

    /** Import d'une extraction quelconque : fichier articles + fichier mouvements, traduits par le mapping choisi. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResumeImport importer(@RequestParam("mapping") String idMapping,
                                 @RequestPart("articles") MultipartFile articles,
                                 @RequestPart("mouvements") MultipartFile mouvements) throws IOException {
        try (InputStream a = articles.getInputStream(); InputStream m = mouvements.getInputStream()) {
            return importerExtraction.importer(idMapping, List.of(
                    new FichierExtraction(NatureFichier.ARTICLES, articles.getOriginalFilename(), a),
                    new FichierExtraction(NatureFichier.MOUVEMENTS, mouvements.getOriginalFilename(), m)));
        }
    }

    /** Charge le jeu SAP d'exemple fourni avec koob, pour découvrir l'outil sans extraction réelle. */
    @PostMapping("/exemple")
    public ResumeImport importerExemple() throws IOException {
        try (InputStream a = new ClassPathResource(EXEMPLE_ARTICLES).getInputStream();
             InputStream m = new ClassPathResource(EXEMPLE_MOUVEMENTS).getInputStream()) {
            return importerExtraction.importer(MAPPING_EXEMPLE, List.of(
                    new FichierExtraction(NatureFichier.ARTICLES, "articles.csv", a),
                    new FichierExtraction(NatureFichier.MOUVEMENTS, "mouvements-mb51.csv", m)));
        }
    }
}
