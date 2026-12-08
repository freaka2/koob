package com.koob.infra.duckdb;

import com.koob.domaine.port.sortant.DepotReceptions;
import com.koob.domaine.port.sortant.EntrepotCube;

/** Cube et réceptions d'un même jeu de données : un seul composant, qu'il soit local, en mémoire ou chiffré. */
public interface StockageCube extends EntrepotCube, DepotReceptions, AutoCloseable {

    @Override
    void close();
}
