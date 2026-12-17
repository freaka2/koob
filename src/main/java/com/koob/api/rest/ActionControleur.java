package com.koob.api.rest;

import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.modele.plan.BilanActions;
import com.koob.domaine.modele.plan.SaisieAction;
import com.koob.domaine.modele.plan.StatutAction;
import com.koob.domaine.port.entrant.SuivrePlanActions;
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

/** Plan d'actions partagé par les rituels : quoi, qui, pour quand. */
@RestController
@RequestMapping("/api/actions")
public class ActionControleur {

    private final SuivrePlanActions actions;

    public ActionControleur(SuivrePlanActions actions) {
        this.actions = actions;
    }

    public record ChangementStatut(StatutAction statut) {
    }

    @GetMapping
    public List<ActionPlan> lister() {
        return actions.lister();
    }

    @GetMapping("/bilan")
    public BilanActions bilan() {
        return actions.bilan();
    }

    @PostMapping
    public ActionPlan ajouter(@RequestBody SaisieAction saisie) {
        return actions.ajouter(saisie);
    }

    @PutMapping("/{id}")
    public ActionPlan modifier(@PathVariable String id, @RequestBody SaisieAction saisie) {
        return actions.modifier(id, saisie);
    }

    @PostMapping("/{id}/statut")
    public ActionPlan changerStatut(@PathVariable String id, @RequestBody ChangementStatut changement) {
        return actions.changerStatut(id, changement.statut());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable String id) {
        actions.supprimer(id);
        return ResponseEntity.noContent().build();
    }
}
