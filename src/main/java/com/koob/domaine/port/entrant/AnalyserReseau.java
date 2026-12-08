package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.reseau.DiagnosticReseau;
import com.koob.domaine.modele.reseau.Dimensionnement;
import com.koob.domaine.modele.reseau.ParametresSurface;

/** Cas d'usage : diagnostiquer le réseau de sites, point de départ du schéma directeur logistique et industriel. */
public interface AnalyserReseau {

    DiagnosticReseau diagnostiquer(ParametresAnalyse parametres);

    /** Emplacements et surfaces nécessaires par site, aujourd'hui et avec les paramètres cibles. */
    Dimensionnement dimensionner(ParametresAnalyse parametres, ParametresSurface surfaces);
}
