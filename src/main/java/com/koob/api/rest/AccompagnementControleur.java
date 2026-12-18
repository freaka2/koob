package com.koob.api.rest;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.koob.domaine.modele.suivi.SaisieCompteRendu;
import com.koob.domaine.modele.suivi.SaisieEngagement;
import com.koob.domaine.modele.suivi.SuiviAccompagnement;
import com.koob.domaine.port.entrant.SuivreAccompagnement;

/** Suivi mensuel d'un accompagnement : engagement, trajectoire, comptes rendus des revues. */
@RestController
@RequestMapping("/api/suivi")
public class AccompagnementControleur {

    private final SuivreAccompagnement suivi;

    public AccompagnementControleur(SuivreAccompagnement suivi) {
        this.suivi = suivi;
    }

    @GetMapping
    public SuiviAccompagnement suivre() {
        return suivi.suivre();
    }

    @PutMapping("/engagement")
    public SuiviAccompagnement engager(@RequestBody SaisieEngagement saisie) {
        return suivi.engager(saisie);
    }

    @DeleteMapping
    public ResponseEntity<Void> terminer() {
        suivi.terminer();
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/comptes-rendus/{mois}")
    public SuiviAccompagnement rendreCompte(@PathVariable String mois, @RequestBody SaisieCompteRendu saisie) {
        return suivi.rendreCompte(mois, saisie);
    }

    @DeleteMapping("/comptes-rendus/{mois}")
    public SuiviAccompagnement supprimerCompteRendu(@PathVariable String mois) {
        return suivi.supprimerCompteRendu(mois);
    }
}
