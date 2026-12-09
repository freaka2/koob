package com.koob.api.rest;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.appro.ApercuReceptions;
import com.koob.domaine.modele.appro.ChampReception;
import com.koob.domaine.modele.appro.ResumeReceptions;
import com.koob.domaine.port.entrant.ImporterReceptions;
import com.koob.domaine.port.entrant.SuivreHistorique;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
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

/** Réceptions de commandes d'achat : fichier facultatif qui révèle les délais réels et la ponctualité fournisseurs. */
@RestController
@RequestMapping("/api/receptions")
public class ReceptionControleur {

    private final ImporterReceptions importerReceptions;
    private final SuivreHistorique historique;

    public ReceptionControleur(ImporterReceptions importerReceptions, SuivreHistorique historique) {
        this.importerReceptions = importerReceptions;
        this.historique = historique;
    }

    public record Champ(ChampReception code, String libelle, boolean obligatoire, List<String> synonymes) {
    }

    @GetMapping("/champs")
    public List<Champ> champs() {
        return Arrays.stream(ChampReception.values())
                .map(c -> new Champ(c, c.libelle(), c.obligatoire(), c.synonymes()))
                .toList();
    }

    @PostMapping(path = "/apercu", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApercuReceptions apercu(@RequestPart("fichier") MultipartFile fichier) throws IOException {
        try (InputStream contenu = fichier.getInputStream()) {
            return importerReceptions.apercu(new FichierExtraction(NatureFichier.RECEPTIONS, fichier.getOriginalFilename(), contenu));
        }
    }

    /**
     * Import ; chaque paramètre portant le nom d'un champ (ARTICLE, FOURNISSEUR...) désigne sa colonne.
     * Sans ces paramètres, les colonnes sont reconnues d'après les en-têtes.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResumeReceptions importer(@RequestPart("fichier") MultipartFile fichier,
                                     @RequestParam Map<String, String> parametres) throws IOException {
        Map<ChampReception, String> colonnes = new EnumMap<>(ChampReception.class);
        for (ChampReception champ : ChampReception.values()) {
            String colonne = parametres.get(champ.name());
            if (colonne != null && !colonne.isBlank()) {
                colonnes.put(champ, colonne);
            }
        }
        ResumeReceptions resume;
        try (InputStream contenu = fichier.getInputStream()) {
            resume = importerReceptions.importer(
                    new FichierExtraction(NatureFichier.RECEPTIONS, fichier.getOriginalFilename(), contenu), colonnes);
        }
        // Les délais réels changent les cibles : le point de l'extraction en cours est mis à jour
        historique.photographier();
        return resume;
    }
}
