package com.koob.infra.hebergement;

import com.koob.infra.json.Chiffrement;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * Table de correspondance des pseudonymes d'un espace, déjà chiffrée par le navigateur : le serveur ne sait pas la
 * lire et la chiffre une seconde fois avec la clé de l'espace.
 */
final class Correspondances {

    private final Path fichier;
    private final Chiffrement chiffrement;

    Correspondances(Path fichier, Chiffrement chiffrement) {
        this.fichier = fichier;
        this.chiffrement = chiffrement;
    }

    synchronized Optional<byte[]> lire() {
        if (!Files.exists(fichier)) {
            return Optional.empty();
        }
        try {
            return Optional.of(chiffrement.dechiffrer(Files.readAllBytes(fichier)));
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture de la table de correspondance impossible", e);
        }
    }

    synchronized void enregistrer(byte[] contenu) {
        try {
            Path temporaire = Files.createTempFile(fichier.getParent(), "objet", ".tmp");
            Files.write(temporaire, chiffrement.chiffrer(contenu));
            Files.move(temporaire, fichier, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Enregistrement de la table de correspondance impossible", e);
        }
    }
}
