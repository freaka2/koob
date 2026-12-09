package com.koob.api.rest;

import com.koob.domaine.modele.CelluleCsv;
import com.koob.domaine.modele.qualite.ArticleConcerne;
import com.koob.domaine.modele.qualite.ControleQualite;
import com.koob.domaine.modele.qualite.Gravite;
import com.koob.domaine.modele.qualite.RapportQualite;
import com.koob.domaine.port.entrant.ControlerQualite;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/api/qualite")
public class QualiteControleur {

    private static final Map<Gravite, String> GRAVITES = Map.of(
            Gravite.CRITIQUE, "Critique", Gravite.IMPORTANTE, "Importante", Gravite.INFORMATION, "Information");

    private final ControlerQualite controlerQualite;

    public QualiteControleur(ControlerQualite controlerQualite) {
        this.controlerQualite = controlerQualite;
    }

    /** Note de qualité des données chargées, avec les articles les plus importants de chaque anomalie. */
    @GetMapping
    public RapportQualite rapport() {
        return controlerQualite.controler();
    }

    /**
     * Toutes les anomalies article par article, en CSV pour Excel (séparateur « ; ») : la liste à corriger dans l'ERP.
     */
    @GetMapping("/export")
    public ResponseEntity<byte[]> exporter() {
        StringBuilder csv = new StringBuilder("Gravité;Anomalie;Code;Site;Désignation;Constat;Valeur du stock (€);"
                + "Correction\r\n");
        for (ControleQualite controle : controlerQualite.controler(Integer.MAX_VALUE).controles()) {
            if (controle.global()) {
                csv.append(String.join(";", GRAVITES.get(controle.gravite()), texte(controle.titre()), "", "", "",
                        texte(controle.effet()), "", texte(controle.correction()))).append("\r\n");
            }
            for (ArticleConcerne a : controle.articles()) {
                csv.append(String.join(";", GRAVITES.get(controle.gravite()), texte(controle.titre()), texte(a.code()),
                        texte(a.site()), texte(a.designation()), texte(a.detail()),
                        String.valueOf(Math.round(a.valeurStock())), texte(controle.correction()))).append("\r\n");
            }
        }
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("koob-qualite-donnees.csv").build().toString())
                .body(("﻿" + csv).getBytes(StandardCharsets.UTF_8));
    }

    private static String texte(String brut) {
        String s = CelluleCsv.neutraliser(brut == null ? "" : brut);
        if (s.contains(";") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return '"' + s.replace("\"", "\"\"") + '"';
        }
        return s;
    }
}
