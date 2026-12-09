package com.koob.api.rest;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.appro.ApercuCommandes;
import com.koob.domaine.modele.appro.ChampCommande;
import com.koob.domaine.modele.appro.ResumeCommandes;
import com.koob.domaine.modele.echelonnement.Ajustement;
import com.koob.domaine.modele.echelonnement.Echelonnement;
import com.koob.domaine.modele.echelonnement.OptionsEchelonnement;
import com.koob.domaine.modele.echelonnement.PlanEchelonnement;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.entrant.EchelonnerCommandes;
import com.koob.domaine.port.entrant.ImporterCommandesOuvertes;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Commandes d'achat ouvertes et assistant de rééchelonnement. */
@RestController
public class EchelonnementControleur {

    private final ImporterCommandesOuvertes importer;
    private final EchelonnerCommandes echelonner;
    private final AnalyserStocks analyse;

    public EchelonnementControleur(ImporterCommandesOuvertes importer, EchelonnerCommandes echelonner,
                                   AnalyserStocks analyse) {
        this.importer = importer;
        this.echelonner = echelonner;
        this.analyse = analyse;
    }

    public record Champ(ChampCommande code, String libelle, boolean obligatoire, List<String> synonymes) {
    }

    @GetMapping("/api/commandes-ouvertes/champs")
    public List<Champ> champs() {
        return Arrays.stream(ChampCommande.values())
                .map(c -> new Champ(c, c.libelle(), c.obligatoire(), c.synonymes()))
                .toList();
    }

    @PostMapping(path = "/api/commandes-ouvertes/apercu", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApercuCommandes apercu(@RequestPart("fichier") MultipartFile fichier) throws IOException {
        try (InputStream contenu = fichier.getInputStream()) {
            return importer.apercuCommandes(new FichierExtraction(NatureFichier.COMMANDES_OUVERTES,
                    fichier.getOriginalFilename(), contenu));
        }
    }

    /** Import ; chaque paramètre portant le nom d'un champ (ARTICLE, QUANTITE...) désigne sa colonne. */
    @PostMapping(path = "/api/commandes-ouvertes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResumeCommandes importer(@RequestPart("fichier") MultipartFile fichier,
                                    @RequestParam Map<String, String> parametres) throws IOException {
        Map<ChampCommande, String> colonnes = new EnumMap<>(ChampCommande.class);
        for (ChampCommande champ : ChampCommande.values()) {
            String colonne = parametres.get(champ.name());
            if (colonne != null && !colonne.isBlank()) {
                colonnes.put(champ, colonne);
            }
        }
        try (InputStream contenu = fichier.getInputStream()) {
            return importer.importerCommandes(new FichierExtraction(NatureFichier.COMMANDES_OUVERTES,
                    fichier.getOriginalFilename(), contenu), colonnes);
        }
    }

    public record DemandePlan(ParametresAnalyse parametres, OptionsEchelonnement options) {
    }

    public record DemandeArticle(String code, String site, ParametresAnalyse parametres, OptionsEchelonnement options,
                                 List<Ajustement> ajustements) {
    }

    @PostMapping("/api/echelonnement")
    public PlanEchelonnement plan(@RequestBody(required = false) DemandePlan demande) {
        return echelonner.plan(parametres(demande == null ? null : demande.parametres()),
                demande == null ? null : demande.options());
    }

    @PostMapping("/api/echelonnement/article")
    public Echelonnement article(@RequestBody DemandeArticle demande) {
        return echelonner.article(new CleArticle(demande.code(), demande.site()), parametres(demande.parametres()),
                demande.options(), demande.ajustements());
    }

    private ParametresAnalyse parametres(ParametresAnalyse p) {
        return p == null ? analyse.parametresParDefaut() : p;
    }
}
