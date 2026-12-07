package com.koob.domaine.service;

import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.domaine.port.entrant.ConsulterCube;
import com.koob.domaine.port.sortant.EntrepotCube;

public final class ServiceCube implements ConsulterCube {

    private final EntrepotCube entrepot;

    public ServiceCube(EntrepotCube entrepot) {
        this.entrepot = entrepot;
    }

    @Override
    public ResultatCube interroger(RequeteCube requete) {
        return entrepot.interroger(requete);
    }

    @Override
    public EtatEntrepot etat() {
        return entrepot.etat();
    }
}
