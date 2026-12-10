package com.koob.api.rest;

import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.appro.FiabiliteFournisseurs;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.MesurerFiabiliteFournisseurs;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/** Fiabilité des fournisseurs : délai réel face au délai ERP, et délais à corriger dans l'ERP. */
@RestController
public class FournisseurControleur {

    private static final String BOM = "﻿";

    private final MesurerFiabiliteFournisseurs fiabilite;
    private final AnalyserStocks analyse;

    public FournisseurControleur(MesurerFiabiliteFournisseurs fiabilite, AnalyserStocks analyse) {
        this.fiabilite = fiabilite;
        this.analyse = analyse;
    }

    @PostMapping("/api/fournisseurs/fiabilite")
    public FiabiliteFournisseurs fiabilite(@RequestBody(required = false) ParametresAnalyse parametres) {
        return fiabilite.fiabilite(parametres == null ? analyse.parametresParDefaut() : parametres);
    }

    /** Délais à corriger, colonnes nommées et nombres écrits comme dans le mapping ERP choisi. */
    @PostMapping("/api/fournisseurs/fiabilite/export")
    public ResponseEntity<byte[]> exporter(@RequestParam("mapping") String idMapping,
                                           @RequestBody(required = false) ParametresAnalyse parametres) {
        ExportErp export = fiabilite.exporterDelais(parametres == null ? analyse.parametresParDefaut() : parametres,
                idMapping);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(export.nomFichier()).build().toString())
                .body((BOM + export.contenu()).getBytes(StandardCharsets.UTF_8));
    }
}
