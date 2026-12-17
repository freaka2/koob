package com.koob.api.rest;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.proposition.ChiffrageProposition;
import com.koob.domaine.modele.proposition.HypothesesRetour;
import com.koob.domaine.modele.proposition.LigneOffre;
import com.koob.domaine.port.entrant.ChiffrerProposition;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Proposition d'accompagnement : coût de l'offre et retour sur investissement, sur les données du client. */
@RestController
@RequestMapping("/api/proposition")
public class PropositionControleur {

    private final ChiffrerProposition chiffrer;

    public PropositionControleur(ChiffrerProposition chiffrer) {
        this.chiffrer = chiffrer;
    }

    public record DemandeChiffrage(ParametresAnalyse parametres, List<LigneOffre> lignes, HypothesesRetour hypotheses) {
    }

    @PostMapping("/chiffrage")
    public ChiffrageProposition chiffrage(@RequestBody DemandeChiffrage demande) {
        return chiffrer.chiffrer(demande.parametres(), demande.lignes(), demande.hypotheses());
    }
}
