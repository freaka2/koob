package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.pilotage.PlanAppro;
import com.koob.domaine.modele.pilotage.PlanAtelier;

/** Cas d'usage : transformer l'analyse en actions concrètes pour chaque métier de la supply chain. */
public interface PiloterFlux {

    /** Commandes à passer, grouper ou reporter, par approvisionneur. */
    PlanAppro planAppro(ParametresAnalyse parametres, int horizonJours);

    /** Bord de ligne, tournées et goulots des postes de travail. */
    PlanAtelier planAtelier(ParametresAnalyse parametres);
}
