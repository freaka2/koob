package com.koob.api.rest;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.organisation.AffectationArticle;
import com.koob.domaine.modele.organisation.Organisation;
import com.koob.domaine.modele.organisation.PosteTravail;
import com.koob.domaine.modele.organisation.ResumeOrganisation;
import com.koob.domaine.modele.pilotage.PlanAppro;
import com.koob.domaine.modele.pilotage.PlanAtelier;
import com.koob.domaine.port.entrant.GererOrganisation;
import com.koob.domaine.port.entrant.PiloterFlux;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;

/** Organisation (portefeuilles, postes) et plans d'action par métier. */
@RestController
public class OrganisationControleur {

    private final GererOrganisation organisation;
    private final PiloterFlux pilotage;

    public OrganisationControleur(GererOrganisation organisation, PiloterFlux pilotage) {
        this.organisation = organisation;
        this.pilotage = pilotage;
    }

    @GetMapping("/api/organisation")
    public Organisation organisation() {
        return organisation.organisation();
    }

    @PostMapping(path = "/api/organisation/affectations", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResumeOrganisation importerAffectations(@RequestPart("fichier") MultipartFile fichier) throws IOException {
        try (InputStream contenu = fichier.getInputStream()) {
            return organisation.importerAffectations(new FichierExtraction(NatureFichier.ORGANISATION,
                    fichier.getOriginalFilename(), contenu));
        }
    }

    @PostMapping(path = "/api/organisation/postes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResumeOrganisation importerPostes(@RequestPart("fichier") MultipartFile fichier) throws IOException {
        try (InputStream contenu = fichier.getInputStream()) {
            return organisation.importerPostes(new FichierExtraction(NatureFichier.ORGANISATION,
                    fichier.getOriginalFilename(), contenu));
        }
    }

    /** Ajuste un poste depuis l'atelier : place en bord de ligne, fréquence des tournées, capacité, encours. */
    @PutMapping("/api/organisation/poste")
    public Organisation enregistrerPoste(@RequestBody PosteTravail poste) {
        return organisation.enregistrerPoste(poste);
    }

    /** Change l'approvisionneur, le poste, le conditionnement ou l'emplacement d'un article. */
    @PutMapping("/api/organisation/affectation")
    public Organisation enregistrerAffectation(@RequestBody AffectationArticle affectation) {
        return organisation.enregistrerAffectation(affectation);
    }

    /** Commandes suggérées et portefeuilles, avec les paramètres d'analyse de l'utilisateur. */
    @PostMapping("/api/pilotage/appro")
    public PlanAppro planAppro(@RequestBody ParametresAnalyse parametres,
                               @RequestParam(defaultValue = "10") int horizon) {
        return pilotage.planAppro(parametres, horizon);
    }

    @PostMapping("/api/pilotage/atelier")
    public PlanAtelier planAtelier(@RequestBody ParametresAnalyse parametres) {
        return pilotage.planAtelier(parametres);
    }
}
