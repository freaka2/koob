package com.koob.api.rest;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.arbitrage.ArbitrageService;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.ArbitrerServiceStock;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Arbitrage entre taux de service et stock, classe par classe. */
@RestController
public class ArbitrageControleur {

    private final ArbitrerServiceStock arbitrer;
    private final AnalyserStocks analyse;

    public ArbitrageControleur(ArbitrerServiceStock arbitrer, AnalyserStocks analyse) {
        this.arbitrer = arbitrer;
        this.analyse = analyse;
    }

    @PostMapping("/api/analyse/arbitrage")
    public ArbitrageService arbitrage(@RequestBody(required = false) ParametresAnalyse parametres) {
        return arbitrer.arbitrage(parametres == null ? analyse.parametresParDefaut() : parametres);
    }
}
