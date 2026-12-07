package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;

/** Cas d'usage : explorer les mouvements par axes d'analyse. */
public interface ConsulterCube {

    ResultatCube interroger(RequeteCube requete);

    EtatEntrepot etat();
}
