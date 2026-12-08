package com.koob.api.rest;

import com.koob.domaine.modele.decision.ChangementStatut;
import com.koob.domaine.modele.decision.Decision;
import com.koob.domaine.modele.decision.DemandeDecision;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.modele.decision.MesureDecision;
import com.koob.domaine.modele.decision.ProcessusDecisionnel;
import com.koob.domaine.port.entrant.PiloterDecisions;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api/decisions")
public class DecisionControleur {

    /** Marque d'ordre des octets : Excel ouvre alors le CSV en UTF-8 sans abîmer les accents. */
    private static final String BOM = "﻿";

    private final PiloterDecisions decisions;

    public DecisionControleur(PiloterDecisions decisions) {
        this.decisions = decisions;
    }

    public record Processus(ProcessusDecisionnel code, String libelle) {
    }

    @GetMapping("/processus")
    public List<Processus> processus() {
        return Arrays.stream(ProcessusDecisionnel.values()).map(p -> new Processus(p, p.libelle())).toList();
    }

    @GetMapping
    public List<Decision> lister() {
        return decisions.lister();
    }

    @GetMapping("/{id}")
    public Decision obtenir(@PathVariable String id) {
        return decisions.obtenir(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Decision proposer(@RequestBody DemandeDecision demande) {
        return decisions.proposer(demande);
    }

    @PostMapping("/{id}/statut")
    public Decision changerStatut(@PathVariable String id, @RequestBody ChangementStatut changement) {
        return decisions.changerStatut(id, changement);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable String id) {
        decisions.supprimer(id);
    }

    @GetMapping("/{id}/mesure")
    public MesureDecision mesurer(@PathVariable String id) {
        return decisions.mesurer(id);
    }

    /** Fichier CSV des nouveaux paramètres, colonnes nommées comme dans le mapping ERP choisi. */
    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> exporter(@PathVariable String id, @RequestParam("mapping") String idMapping) {
        ExportErp export = decisions.exporter(id, idMapping);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(export.nomFichier()).build().toString())
                .body((BOM + export.contenu()).getBytes(StandardCharsets.UTF_8));
    }
}
