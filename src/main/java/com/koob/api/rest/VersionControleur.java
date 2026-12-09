package com.koob.api.rest;

import com.koob.domaine.modele.version.EtatVersion;
import com.koob.domaine.port.entrant.VerifierVersion;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/version")
public class VersionControleur {

    private final VerifierVersion version;

    public VersionControleur(VerifierVersion version) {
        this.version = version;
    }

    /** Version installée, sans rien demander à l'extérieur. */
    @GetMapping
    public EtatVersion etat() {
        return version.etat();
    }

    /** Compare à la dernière version publiée (une requête vers GitHub) : seulement si l'utilisateur l'a activé. */
    @PostMapping("/verifier")
    public EtatVersion verifier() {
        return version.verifier();
    }
}
