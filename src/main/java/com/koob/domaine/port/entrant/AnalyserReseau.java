package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.reseau.DiagnosticReseau;

/** Cas d'usage : diagnostiquer le réseau de sites, point de départ du schéma directeur logistique et industriel. */
public interface AnalyserReseau {

    DiagnosticReseau diagnostiquer(ParametresAnalyse parametres);
}
