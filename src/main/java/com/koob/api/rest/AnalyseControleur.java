package com.koob.api.rest;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.analyse.CourbeStock;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.analyse.ResultatAnalyse;
import com.koob.domaine.port.entrant.AnalyserStocks;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/analyse")
public class AnalyseControleur {

    private final AnalyserStocks analyserStocks;

    public AnalyseControleur(AnalyserStocks analyserStocks) {
        this.analyserStocks = analyserStocks;
    }

    /** Paramètres par défaut : classes 80/15/5, CV 0,5 / 1, matrice de politiques 3 × 3. */
    @GetMapping("/parametres")
    public ParametresAnalyse parametresParDefaut() {
        return analyserStocks.parametresParDefaut();
    }

    /** Analyse avec les paramètres par défaut. */
    @GetMapping
    public ResultatAnalyse analyserParDefaut() {
        return analyserStocks.analyser(analyserStocks.parametresParDefaut());
    }

    /** Analyse avec les classes, seuils et politiques de l'utilisateur. */
    @PostMapping
    public ResultatAnalyse analyser(@RequestBody ParametresAnalyse parametres) {
        return analyserStocks.analyser(parametres);
    }

    /** Stock jour par jour d'un article : réel et simulé avec la politique cible. */
    @PostMapping("/courbe")
    public CourbeStock courbe(@RequestParam String code, @RequestParam String site,
                              @RequestBody ParametresAnalyse parametres) {
        return analyserStocks.courbe(new CleArticle(code, site), parametres);
    }

    /**
     * Analyse article par article en CSV pour Excel, avec toutes les grandeurs intermédiaires (σ, z, délai,
     * quantité économique, simulation) pour refaire les calculs dans un tableur.
     */
    @PostMapping("/export")
    public ResponseEntity<byte[]> exporter(@RequestBody ParametresAnalyse parametres) {
        String csv = ExportAnalyseCsv.generer(analyserStocks.analyser(parametres));
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("koob-analyse.csv").build().toString())
                .body(("\uFEFF" + csv).getBytes(StandardCharsets.UTF_8));
    }
}
