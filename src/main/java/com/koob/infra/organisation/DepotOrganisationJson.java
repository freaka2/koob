package com.koob.infra.organisation;

import com.koob.domaine.modele.organisation.Organisation;
import com.koob.domaine.port.sortant.DepotOrganisation;
import com.koob.infra.json.Chiffrement;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Référentiel de l'organisation dans un fichier JSON local, lisible et modifiable à la main (chiffré si hébergé). */
public final class DepotOrganisationJson implements DepotOrganisation {

    private final JsonMapper json;
    private final Path fichier;
    private final Chiffrement chiffrement;

    public DepotOrganisationJson(JsonMapper json, Path fichier) {
        this(json, fichier, Chiffrement.AUCUN);
    }

    public DepotOrganisationJson(JsonMapper json, Path fichier, Chiffrement chiffrement) {
        this.json = json;
        this.fichier = fichier;
        this.chiffrement = chiffrement;
    }

    @Override
    public synchronized Organisation charger() {
        if (!Files.exists(fichier)) {
            return Organisation.VIDE;
        }
        try {
            return json.readValue(chiffrement.dechiffrer(Files.readAllBytes(fichier)), Organisation.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture impossible : " + fichier, e);
        }
    }

    @Override
    public synchronized void enregistrer(Organisation organisation) {
        try {
            Files.createDirectories(fichier.toAbsolutePath().getParent());
            Path temporaire = fichier.resolveSibling(fichier.getFileName() + ".tmp");
            Files.write(temporaire, chiffrement.chiffrer(json.writerWithDefaultPrettyPrinter().writeValueAsBytes(organisation)));
            Files.move(temporaire, fichier, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture impossible : " + fichier, e);
        }
    }
}
