package com.koob.api.rest;

import com.koob.domaine.modele.estimation.EstimationExpress;
import com.koob.domaine.modele.estimation.SaisieEstimation;
import com.koob.domaine.port.entrant.EstimerPotentiel;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Estimation express du potentiel, sur quelques chiffres saisis, sans données importées. */
@RestController
@RequestMapping("/api/estimation")
public class EstimationControleur {

    private final EstimerPotentiel estimer;

    public EstimationControleur(EstimerPotentiel estimer) {
        this.estimer = estimer;
    }

    @PostMapping
    public EstimationExpress estimer(@RequestBody SaisieEstimation saisie) {
        return estimer.estimer(saisie);
    }
}
