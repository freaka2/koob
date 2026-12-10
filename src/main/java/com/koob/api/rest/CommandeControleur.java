package com.koob.api.rest;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.commande.AjustementProposition;
import com.koob.domaine.modele.commande.OptionsProposition;
import com.koob.domaine.modele.commande.PropositionCommandes;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.ProposerCommandes;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Proposition de commandes du jour et son fichier de chargement ERP. */
@RestController
public class CommandeControleur {

    private static final String BOM = "﻿";

    private final ProposerCommandes proposer;
    private final AnalyserStocks analyse;

    public CommandeControleur(ProposerCommandes proposer, AnalyserStocks analyse) {
        this.proposer = proposer;
        this.analyse = analyse;
    }

    public record DemandeProposition(ParametresAnalyse parametres, OptionsProposition options,
                                     List<AjustementProposition> ajustements) {
    }

    @PostMapping("/api/commandes/proposition")
    public PropositionCommandes proposition(@RequestBody(required = false) DemandeProposition demande) {
        return proposer.proposer(parametres(demande), demande == null ? null : demande.options());
    }

    /** Fichier CSV des commandes, colonnes nommées et nombres écrits comme dans le mapping ERP choisi. */
    @PostMapping("/api/commandes/proposition/export")
    public ResponseEntity<byte[]> exporter(@RequestParam("mapping") String idMapping,
                                           @RequestBody(required = false) DemandeProposition demande) {
        ExportErp export = proposer.exporter(parametres(demande), demande == null ? null : demande.options(), idMapping,
                demande == null ? List.of() : demande.ajustements());
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(export.nomFichier()).build().toString())
                .body((BOM + export.contenu()).getBytes(StandardCharsets.UTF_8));
    }

    private ParametresAnalyse parametres(DemandeProposition d) {
        return d == null || d.parametres() == null ? analyse.parametresParDefaut() : d.parametres();
    }
}
