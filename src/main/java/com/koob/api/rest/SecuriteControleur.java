package com.koob.api.rest;

import com.koob.domaine.port.entrant.PublierSecurite;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/** Où signaler une faille de sécurité ({@code /.well-known/security.txt}, RFC 9116). */
@RestController
public class SecuriteControleur {

    private static final MediaType TEXTE = new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);

    private final PublierSecurite securite;

    public SecuriteControleur(PublierSecurite securite) {
        this.securite = securite;
    }

    @GetMapping("/.well-known/security.txt")
    public ResponseEntity<String> securiteTxt() {
        return securite.securiteTxt().map(t -> ResponseEntity.ok().contentType(TEXTE).body(t))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
