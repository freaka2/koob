package com.koob.api.rest;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.koob.domaine.modele.plan.SaisieAction;
import com.koob.domaine.modele.probleme.SaisieA3;
import com.koob.domaine.modele.probleme.SuiviA3;
import com.koob.domaine.port.entrant.ResoudreProblemes;

/** Résolution de problème au format A3 : une feuille du contexte à la solution généralisée. */
@RestController
@RequestMapping("/api/a3")
public class ProblemeControleur {

    private final ResoudreProblemes problemes;

    public ProblemeControleur(ResoudreProblemes problemes) {
        this.problemes = problemes;
    }

    @GetMapping
    public List<SuiviA3> lister() {
        return problemes.lister();
    }

    @GetMapping("/{id}")
    public SuiviA3 obtenir(@PathVariable String id) {
        return problemes.obtenir(id);
    }

    @PostMapping
    public SuiviA3 creer(@RequestBody SaisieA3 saisie) {
        return problemes.creer(saisie);
    }

    @PutMapping("/{id}")
    public SuiviA3 modifier(@PathVariable String id, @RequestBody SaisieA3 saisie) {
        return problemes.modifier(id, saisie);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable String id) {
        problemes.supprimer(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/contre-mesures")
    public SuiviA3 ajouterContreMesure(@PathVariable String id, @RequestBody SaisieAction action) {
        return problemes.ajouterContreMesure(id, action);
    }

    @DeleteMapping("/{id}/contre-mesures/{action}")
    public SuiviA3 detacherContreMesure(@PathVariable String id, @PathVariable String action) {
        return problemes.detacherContreMesure(id, action);
    }
}
