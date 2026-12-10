package com.koob.api.rest;

import com.koob.domaine.modele.historique.EvolutionAnalyse;
import com.koob.domaine.modele.historique.PointHistorique;
import com.koob.domaine.port.entrant.SuivreHistorique;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/historique")
public class HistoriqueControleur {

    private final SuivreHistorique historique;

    public HistoriqueControleur(SuivreHistorique historique) {
        this.historique = historique;
    }

    /** Indicateurs clés de chaque extraction importée, du plus ancien au plus récent. */
    @GetMapping
    public List<PointHistorique> lister() {
        return historique.lister();
    }

    /** Repart d'un historique vide. */
    /** Ce qui a changé article par article entre deux imports ; par défaut les deux derniers. */
    @GetMapping("/evolution")
    public EvolutionAnalyse evolution(@RequestParam(required = false) String avant,
                                      @RequestParam(required = false) String apres) {
        return historique.evolution(avant, apres);
    }

    @DeleteMapping
    public ResponseEntity<Void> effacer() {
        historique.effacer();
        return ResponseEntity.noContent().build();
    }
}
