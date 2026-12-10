package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.prevision.BilanPrevision;

/** Cas d'usage : prévoir la consommation mensuelle et vérifier sur le passé si la prévision bat la moyenne. */
public interface PrevoirConsommation {

    BilanPrevision prevision(ParametresAnalyse parametres);
}
