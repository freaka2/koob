package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.domaine.port.entrant.ConsulterCube;
import com.koob.domaine.port.sortant.EntrepotCube;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class ServiceCube implements ConsulterCube {

    private final EntrepotCube entrepot;

    public ServiceCube(EntrepotCube entrepot) {
        this.entrepot = entrepot;
    }

    @Override
    public ResultatCube interroger(RequeteCube requete) {
        ResultatCube r = entrepot.interroger(requete);
        if (!r.dimensions().contains(Dimension.ARTICLE)) {
            return r;
        }
        Set<String> codes = new HashSet<>();
        r.cellules().forEach(c -> {
            String code = c.coordonnees().get(Dimension.ARTICLE);
            if (code != null) {
                codes.add(code);
            }
        });
        Map<String, String> libelles = new HashMap<>();
        for (Article a : entrepot.articles()) {
            if (a.designation() != null && codes.contains(a.code())) {
                libelles.putIfAbsent(a.code(), a.designation());
            }
        }
        return new ResultatCube(r.dimensions(), r.cellules(), libelles);
    }

    @Override
    public EtatEntrepot etat() {
        return entrepot.etat();
    }
}
