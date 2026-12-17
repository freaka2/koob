package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.estimation.EstimationExpress;
import com.koob.domaine.modele.estimation.SaisieEstimation;

/** Cas d'usage : donner un ordre de grandeur du potentiel avant toute extraction de données. */
public interface EstimerPotentiel {

    /** @throws IllegalArgumentException si la saisie manque */
    EstimationExpress estimer(SaisieEstimation saisie);
}
