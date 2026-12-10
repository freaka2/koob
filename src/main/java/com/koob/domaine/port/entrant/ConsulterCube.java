package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.PageMouvements;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatRequete;
import com.koob.domaine.modele.cube.ResultatCube;

/** Cas d'usage : explorer les mouvements par axes d'analyse. */
public interface ConsulterCube {

    /** Plus grand nombre de mouvements rendus par page de détail. */
    int LIMITE_MOUVEMENTS = 500;

    /**
     * @param parametres paramètres de l'analyse qui classe les articles, pour les axes qui en sont issus (classe ABC,
     *                   XYZ…) ; null = paramètres par défaut
     */
    ResultatCube interroger(RequeteCube requete, ParametresAnalyse parametres);

    default ResultatCube interroger(RequeteCube requete) {
        return interroger(requete, null);
    }

    /** Mouvements qui composent une case : ceux qui passent les types, dates, filtres et exclusions de la requête. */
    PageMouvements mouvements(RequeteCube requete, ParametresAnalyse parametres, int debut, int limite);

    /** Plus grand nombre de lignes rendues par une requête SQL libre. */
    int LIMITE_SQL = 1000;

    /** Requête SQL libre, en lecture seule, sur les tables publiées ; au plus {@link #LIMITE_SQL} lignes. */
    ResultatRequete requeteLibre(String sql);

    EtatEntrepot etat();
}
