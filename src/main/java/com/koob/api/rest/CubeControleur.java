package com.koob.api.rest;

import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.cube.Dimension;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.PageMouvements;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.domaine.modele.cube.ResultatRequete;
import com.koob.domaine.port.entrant.ConsulterCube;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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

    /** Même interrogation, avec filtres, exclusions et les paramètres de l'analyse pour les axes qui en sont issus. */
    @PostMapping("/cube")
    public ResultatCube interroger(@RequestBody DemandeCube demande) {
        return consulterCube.interroger(demande.requete(), demande.parametres());
    }

    /** Mouvements qui composent une case du cube : ses valeurs d'axes passent en filtres. */
    @PostMapping("/cube/mouvements")
    public PageMouvements mouvements(@RequestBody DemandeCube demande,
                                     @RequestParam(defaultValue = "0") int debut,
                                     @RequestParam(defaultValue = "100") int limite) {
        return consulterCube.mouvements(demande.requete(), demande.parametres(), debut, limite);
    }

    /** Requête SQL libre, en lecture seule, sur les tables publiées (articles, mouvements, receptions, commandes_ouvertes). */
    @PostMapping("/sql")
    public ResultatRequete sql(@RequestBody RequeteSql requete) {
        return consulterCube.requeteLibre(requete.sql());
    }

    public record RequeteSql(String sql) {
    }

    @GetMapping("/etat")
    public EtatEntrepot etat() {
        return consulterCube.etat();
    }

    /** Corps des interrogations : le classement des articles n'en fait pas partie, le domaine le calcule. */
    public record DemandeCube(List<Dimension> dimensions, Set<TypeMouvement> types, LocalDate du, LocalDate au,
                              boolean sousTotaux, Map<Dimension, Set<String>> filtres,
                              Map<Dimension, Set<String>> exclusions, ParametresAnalyse parametres) {

        RequeteCube requete() {
            return new RequeteCube(dimensions, types, du, au, sousTotaux, filtres, exclusions, null);
        }
    }
}
