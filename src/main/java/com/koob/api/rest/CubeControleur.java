package com.koob.api.rest;

import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.domaine.port.entrant.ConsulterCube;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api")
public class CubeControleur {

    private final ConsulterCube consulterCube;

    public CubeControleur(ConsulterCube consulterCube) {
        this.consulterCube = consulterCube;
    }

    /**
     * Exemple : {@code GET /api/cube?dimensions=FAMILLE,MOIS&types=CONSOMMATION&du=2025-01-01&sousTotaux=true}
     */
    @GetMapping("/cube")
    public ResultatCube interroger(
            @RequestParam(required = false) List<Dimension> dimensions,
            @RequestParam(required = false) Set<TypeMouvement> types,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
            @RequestParam(defaultValue = "false") boolean sousTotaux) {
        return consulterCube.interroger(new RequeteCube(dimensions, types, du, au, sousTotaux));
    }

    @GetMapping("/etat")
    public EtatEntrepot etat() {
        return consulterCube.etat();
    }
}
