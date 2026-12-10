package com.koob.infra.duckdb;

import com.koob.domaine.port.sortant.DepotCommandesOuvertes;
import com.koob.domaine.port.sortant.DepotReceptions;
import com.koob.domaine.port.sortant.EntrepotCube;

/** Cube, réceptions et commandes ouvertes d'un même jeu de données : un seul composant, qu'il soit local, en mémoire ou chiffré. */
public interface StockageCube extends EntrepotCube, DepotReceptions, DepotCommandesOuvertes, AutoCloseable {

    /** Une seule version pour le cube, les réceptions et les commandes ouvertes : toute écriture la change. */
    @Override
    String version();

    @Override
    void close();
}
