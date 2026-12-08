package com.koob.api.rest;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.reseau.DiagnosticReseau;
import com.koob.domaine.modele.reseau.Dimensionnement;
import com.koob.domaine.modele.reseau.ParametresSurface;
import com.koob.domaine.port.entrant.AnalyserReseau;
import com.koob.domaine.port.entrant.AnalyserStocks;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reseau")
public class ReseauControleur {

    private final AnalyserReseau reseau;
    private final AnalyserStocks analyse;

    public ReseauControleur(AnalyserReseau reseau, AnalyserStocks analyse) {
        this.reseau = reseau;
        this.analyse = analyse;
    }

    /** Indicateurs par site et potentiel de mutualisation ; sans corps, avec les réglages par défaut. */
    @PostMapping("/diagnostic")
    public DiagnosticReseau diagnostiquer(@RequestBody(required = false) ParametresAnalyse parametres) {
        return reseau.diagnostiquer(parametres != null ? parametres : analyse.parametresParDefaut());
    }

    /** @param surfaces hypothèses de conversion ; par défaut si absentes */
    public record DemandeSurfaces(ParametresAnalyse parametres, ParametresSurface surfaces) {
    }

    @GetMapping("/surfaces/parametres")
    public ParametresSurface parametresSurfaceParDefaut() {
        return ParametresSurface.parDefaut();
    }

    /** Emplacements et m² par site, actuels et cibles. */
    @PostMapping("/surfaces")
    public Dimensionnement dimensionner(@RequestBody DemandeSurfaces demande) {
        return reseau.dimensionner(demande.parametres() != null ? demande.parametres() : analyse.parametresParDefaut(),
                demande.surfaces());
    }
}
