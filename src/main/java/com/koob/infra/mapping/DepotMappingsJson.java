package com.koob.infra.mapping;

import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.port.sortant.DepotMappings;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import com.koob.infra.json.Chiffrement;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Mappings prédéfinis (fournis à la construction, en lecture seule) et mappings utilisateur,
 * un fichier JSON par mapping dans un répertoire local, lisible et versionnable.
 */
public final class DepotMappingsJson implements DepotMappings {

    private static final Comparator<Mapping> PAR_LIBELLE = Comparator.comparing(m -> m.libelle().toLowerCase());

    private final JsonMapper json;
    private final Path repertoire;
    private final Map<String, Mapping> predefinis = new LinkedHashMap<>();
    private final Chiffrement chiffrement;

    public DepotMappingsJson(JsonMapper json, Path repertoire, List<Mapping> predefinis) {
        this(json, repertoire, predefinis, Chiffrement.AUCUN);
    }

    public DepotMappingsJson(JsonMapper json, Path repertoire, List<Mapping> predefinis, Chiffrement chiffrement) {
        this.json = tolerant(json);
        this.chiffrement = chiffrement;
        this.repertoire = repertoire;
        predefinis.stream().sorted(PAR_LIBELLE).forEach(m -> this.predefinis.put(m.id(), m.avecPredefini(true)));
    }

    /** Lit un mapping JSON (utilisé pour charger les mappings prédéfinis). */
    public static Mapping lire(JsonMapper json, InputStream flux) {
        return tolerant(json).readValue(flux, Mapping.class);
    }

    /** Un fichier écrit à la main peut omettre les options booléennes : elles valent alors false. */
    private static JsonMapper tolerant(JsonMapper json) {
        return json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
    }

    @Override
    public List<Mapping> lister() {
        List<Mapping> resultat = new ArrayList<>(predefinis.values());
        resultat.addAll(utilisateur().stream().sorted(PAR_LIBELLE).toList());
        return resultat;
    }

    @Override
    public Optional<Mapping> obtenir(String id) {
        Mapping predefini = predefinis.get(id);
        if (predefini != null) {
            return Optional.of(predefini);
        }
        Path fichier = fichier(id);
        return Files.isRegularFile(fichier) ? Optional.of(lireFichier(fichier)) : Optional.empty();
    }

    @Override
    public void enregistrer(Mapping mapping) {
        if (predefinis.containsKey(mapping.id())) {
            throw new IllegalArgumentException("Identifiant réservé à un mapping prédéfini : " + mapping.id());
        }
        try {
            Files.createDirectories(repertoire);
            Path temporaire = Files.createTempFile(repertoire, "mapping", ".tmp");
            byte[] clair = json.writer().withDefaultPrettyPrinter().writeValueAsBytes(mapping);
            try (OutputStream sortie = Files.newOutputStream(temporaire)) {
                sortie.write(chiffrement.chiffrer(clair));
            }
            Files.move(temporaire, fichier(mapping.id()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Enregistrement du mapping " + mapping.id() + " impossible", e);
        }
    }

    @Override
    public void supprimer(String id) {
        try {
            Files.deleteIfExists(fichier(id));
        } catch (IOException e) {
            throw new UncheckedIOException("Suppression du mapping " + id + " impossible", e);
        }
    }

    private List<Mapping> utilisateur() {
        if (!Files.isDirectory(repertoire)) {
            return List.of();
        }
        try (Stream<Path> fichiers = Files.list(repertoire)) {
            return fichiers.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .map(this::lireFichierSiValide)
                    .flatMap(Optional::stream)
                    .filter(m -> !predefinis.containsKey(m.id()))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture du répertoire des mappings impossible : " + repertoire, e);
        }
    }

    /** Un fichier abîmé ou modifié à la main de façon invalide ne doit pas empêcher de lister les autres. */
    private Optional<Mapping> lireFichierSiValide(Path fichier) {
        try {
            return Optional.of(lireFichier(fichier));
        } catch (JacksonException | IllegalArgumentException | IllegalStateException | UncheckedIOException e) {
            return Optional.empty();
        }
    }

    private Mapping lireFichier(Path fichier) {
        try (InputStream flux = new java.io.ByteArrayInputStream(chiffrement.dechiffrer(Files.readAllBytes(fichier)))) {
            return lire(json, flux).avecPredefini(false);
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture du mapping impossible : " + fichier, e);
        }
    }

    /** L'identifiant est déjà contraint par {@link Mapping} (minuscules, chiffres, tirets) : pas de traversée de chemin. */
    private Path fichier(String id) {
        if (id == null || !id.matches("[a-z0-9][a-z0-9-]{0,63}")) {
            throw new IllegalArgumentException("Identifiant de mapping invalide : " + id);
        }
        return repertoire.resolve(chiffrement.nomFichier(id) + ".json");
    }
}
