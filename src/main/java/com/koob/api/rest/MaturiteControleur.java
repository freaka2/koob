package com.koob.api.rest;

import com.koob.domaine.modele.maturite.ReferentielMaturite;
import com.koob.domaine.modele.maturite.ResultatMaturite;
import com.koob.domaine.modele.maturite.SaisieEvaluation;
import com.koob.domaine.port.entrant.EvaluerMaturite;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Auto-évaluation de maturité : questionnaire, évaluations remplies et leur lecture. */
@RestController
@RequestMapping("/api/maturite")
public class MaturiteControleur {

    private final EvaluerMaturite maturite;

    public MaturiteControleur(EvaluerMaturite maturite) {
        this.maturite = maturite;
    }

    @GetMapping("/referentiel")
    public ReferentielMaturite referentiel() {
        return maturite.referentiel();
    }

    @GetMapping
    public List<ResultatMaturite> lister() {
        return maturite.lister();
    }

    @GetMapping("/{id}")
    public ResultatMaturite obtenir(@PathVariable String id) {
        return maturite.obtenir(id);
    }

    @PostMapping
    public ResultatMaturite enregistrer(@RequestBody SaisieEvaluation saisie) {
        return maturite.enregistrer(saisie);
    }

    @PutMapping("/{id}")
    public ResultatMaturite modifier(@PathVariable String id, @RequestBody SaisieEvaluation saisie) {
        return maturite.modifier(id, saisie);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable String id) {
        maturite.supprimer(id);
        return ResponseEntity.noContent().build();
    }
}
