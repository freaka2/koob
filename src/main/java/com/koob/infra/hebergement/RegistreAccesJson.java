package com.koob.infra.hebergement;

import com.koob.domaine.modele.acces.CodeAcces;
import com.koob.domaine.modele.acces.Espace;
import com.koob.domaine.port.sortant.RegistreAcces;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Codes d'accès et métadonnées des espaces dans un fichier JSON. Ni donnée de stock, ni clé, ni code en clair :
 * seulement des empreintes, des dates et des quotas.
 */
public final class RegistreAccesJson implements RegistreAcces {

    record Contenu(List<CodeAcces> codes, List<Espace> espaces) {
        Contenu {
            codes = codes == null ? new ArrayList<>() : new ArrayList<>(codes);
            espaces = espaces == null ? new ArrayList<>() : new ArrayList<>(espaces);
        }
    }

    private final JsonMapper json;
    private final Path fichier;
    private Contenu contenu;

    public RegistreAccesJson(JsonMapper json, Path fichier) {
        this.json = json;
        this.fichier = fichier;
    }

    @Override
    public synchronized List<CodeAcces> codes() {
        return List.copyOf(contenu().codes());
    }

    @Override
    public synchronized void enregistrer(CodeAcces code) {
        Contenu c = contenu();
        c.codes().removeIf(x -> x.id().equals(code.id()));
        c.codes().add(code);
        ecrire();
    }

    @Override
    public synchronized List<Espace> espaces() {
        return List.copyOf(contenu().espaces());
    }

    @Override
    public synchronized void enregistrer(Espace espace) {
        Contenu c = contenu();
        c.espaces().removeIf(x -> x.id().equals(espace.id()));
        c.espaces().add(espace);
        ecrire();
    }

    @Override
    public synchronized void supprimerEspace(String id) {
        if (contenu().espaces().removeIf(x -> x.id().equals(id))) {
            ecrire();
        }
    }

    private Contenu contenu() {
        if (contenu == null) {
            try {
                contenu = Files.exists(fichier) ? json.readValue(Files.readAllBytes(fichier), Contenu.class)
                        : new Contenu(null, null);
            } catch (IOException e) {
                throw new UncheckedIOException("Lecture du registre des accès impossible", e);
            }
        }
        return contenu;
    }

    private void ecrire() {
        try {
            Files.createDirectories(fichier.toAbsolutePath().getParent());
            Path temporaire = fichier.resolveSibling(fichier.getFileName() + ".tmp");
            Files.write(temporaire, json.writerWithDefaultPrettyPrinter().writeValueAsBytes(contenu));
            Files.move(temporaire, fichier, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture du registre des accès impossible", e);
        }
    }
}
