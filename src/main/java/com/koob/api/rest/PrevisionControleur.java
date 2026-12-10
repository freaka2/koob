package com.koob.api.rest;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.prevision.BilanPrevision;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.PrevoirConsommation;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Prévision de la consommation mensuelle et son contrôle sur le passé. */
@RestController
public class PrevisionControleur {

    private final PrevoirConsommation prevision;
    private final AnalyserStocks analyse;

    public PrevisionControleur(PrevoirConsommation prevision, AnalyserStocks analyse) {
        this.prevision = prevision;
        this.analyse = analyse;
    }

    @PostMapping("/api/prevision")
    public BilanPrevision prevision(@RequestBody(required = false) ParametresAnalyse parametres) {
        return prevision.prevision(parametres == null ? analyse.parametresParDefaut() : parametres);
    }
}
