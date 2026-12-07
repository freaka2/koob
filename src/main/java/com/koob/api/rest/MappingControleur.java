package com.koob.api.rest;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.mapping.ApercuFichier;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.ConventionSigne;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.port.entrant.GererMappings;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api")
public class MappingControleur {

    private final GererMappings gererMappings;

    public MappingControleur(GererMappings gererMappings) {
        this.gererMappings = gererMappings;
    }

    /** Description du modèle interne : ce que l'utilisateur doit mapper. */
    public record ModeleInterne(List<Champ> champs, List<TypeMouvement> typesMouvement,
                                List<ConventionSigne> conventionsSigne) {
    }

    public record Champ(ChampCible code, NatureFichier nature, String libelle, boolean obligatoire, String aide) {
    }

    @GetMapping("/modele-interne")
    public ModeleInterne modeleInterne() {
        List<Champ> champs = Arrays.stream(ChampCible.values())
                .map(c -> new Champ(c, c.nature(), c.libelle(), c.obligatoire(), c.aide()))
                .toList();
        return new ModeleInterne(champs, List.of(TypeMouvement.values()), List.of(ConventionSigne.values()));
    }

    @GetMapping("/mappings")
    public List<Mapping> lister() {
        return gererMappings.lister();
    }

    @GetMapping("/mappings/{id}")
    public Mapping obtenir(@PathVariable String id) {
        return gererMappings.obtenir(id);
    }

    @PutMapping("/mappings/{id}")
    public Mapping enregistrer(@PathVariable String id, @RequestBody Mapping mapping) {
        if (!id.equals(mapping.id())) {
            throw new IllegalArgumentException("L'identifiant de l'URL (" + id + ") diffère de celui du mapping (" + mapping.id() + ")");
        }
        return gererMappings.enregistrer(mapping);
    }

    @DeleteMapping("/mappings/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable String id) {
        gererMappings.supprimer(id);
    }

    /** Lit un fichier exemple : en-têtes, premières lignes, proposition de mapping, valeurs distinctes. */
    @PostMapping(path = "/mappings/apercu", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApercuFichier apercu(@RequestParam NatureFichier nature, @RequestPart("fichier") MultipartFile fichier)
            throws IOException {
        try (InputStream flux = fichier.getInputStream()) {
            return gererMappings.apercu(new FichierExtraction(nature, fichier.getOriginalFilename(), flux));
        }
    }
}
