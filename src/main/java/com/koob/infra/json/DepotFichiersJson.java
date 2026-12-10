package com.koob.infra.json;

import com.koob.domaine.modele.Identifiants;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Un objet par fichier JSON dans un répertoire local : lisible, sauvegardable et versionnable
 * avec les outils habituels. L'écriture passe par un fichier temporaire pour rester atomique.
 */
public class DepotFichiersJson<T> {

    private final JsonMapper json;
    private final Path repertoire;
    private final Class<T> type;
    private final Function<T, String> identifiant;
    private final String nature;
    private final Chiffrement chiffrement;

    public DepotFichiersJson(JsonMapper json, Path repertoire, Class<T> type, Function<T, String> identifiant,
                             String nature) {
        this(json, repertoire, type, identifiant, nature, Chiffrement.AUCUN);
    }

    public DepotFichiersJson(JsonMapper json, Path repertoire, Class<T> type, Function<T, String> identifiant,
                             String nature, Chiffrement chiffrement) {
        this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        this.repertoire = repertoire;
        this.type = type;
        this.identifiant = identifiant;
        this.nature = nature;
        this.chiffrement = chiffrement;
    }

    public List<T> lister() {
        if (!Files.isDirectory(repertoire)) {
            return List.of();
        }
        try (Stream<Path> fichiers = Files.list(repertoire)) {
            return fichiers.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .map(this::lireSiValide)
                    .flatMap(Optional::stream)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture du répertoire impossible : " + repertoire, e);
        }
    }

    public Optional<T> obtenir(String id) {
        Path fichier = fichier(id);
        return Files.isRegularFile(fichier) ? Optional.of(lire(fichier)) : Optional.empty();
    }

    public void enregistrer(T objet) {
        String id = identifiant.apply(objet);
        try {
            Files.createDirectories(repertoire);
            Path temporaire = Files.createTempFile(repertoire, "objet", ".tmp");
            byte[] clair = json.writer().withDefaultPrettyPrinter().writeValueAsBytes(objet);
            try (OutputStream sortie = Files.newOutputStream(temporaire)) {
                sortie.write(chiffrement.chiffrer(clair));
            }
            Files.move(temporaire, fichier(id), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Enregistrement impossible (" + nature + " " + id + ")", e);
        }
    }

    public void supprimer(String id) {
        try {
            Files.deleteIfExists(fichier(id));
        } catch (IOException e) {
            throw new UncheckedIOException("Suppression impossible (" + nature + " " + id + ")", e);
        }
    }

    /** Un fichier abîmé ou modifié à la main de façon invalide ne doit pas empêcher de lister les autres. */
    private Optional<T> lireSiValide(Path fichier) {
        try {
            return Optional.of(lire(fichier));
        } catch (JacksonException | IllegalArgumentException | IllegalStateException | UncheckedIOException e) {
            return Optional.empty();
        }
    }

    private T lire(Path fichier) {
        try {
            return json.readValue(chiffrement.dechiffrer(Files.readAllBytes(fichier)), type);
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture impossible : " + fichier, e);
        }
    }

    /**
     * Identifiant contraint (minuscules, chiffres, tirets) : pas de traversée de chemin possible. Le chemin obtenu
     * est en plus vérifié : il doit rester dans le répertoire du dépôt.
     */
    private Path fichier(String id) {
        Path base = repertoire.toAbsolutePath().normalize();
        Path fichier = base.resolve(chiffrement.nomFichier(Identifiants.exiger(id, nature)) + ".json").normalize();
        if (!fichier.startsWith(base) || fichier.equals(base)) {
            throw new IllegalArgumentException("Identifiant de " + nature + " invalide : " + id);
        }
        return fichier;
    }
}
