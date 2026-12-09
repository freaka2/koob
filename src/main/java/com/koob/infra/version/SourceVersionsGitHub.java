package com.koob.infra.version;

import com.koob.domaine.modele.version.VersionPubliee;
import com.koob.domaine.port.sortant.SourceVersions;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/**
 * Dernière « Release » GitHub de koob (API publique, sans jeton). Une seule requête, sans aucune donnée de
 * l'utilisateur : seule l'adresse IP du poste est vue par GitHub.
 */
public final class SourceVersionsGitHub implements SourceVersions {

    private static final Duration DELAI = Duration.ofSeconds(5);
    private static final String PAGES_GITHUB = "https://github.com/";

    private final HttpClient client;
    private final JsonMapper json;
    private final URI adresse;

    public SourceVersionsGitHub(HttpClient client, JsonMapper json, URI adresse) {
        this.client = client;
        this.json = json;
        this.adresse = adresse;
    }

    @Override
    public Optional<VersionPubliee> derniere() {
        try {
            HttpResponse<String> reponse = client.send(HttpRequest.newBuilder(adresse).timeout(DELAI)
                    .header("Accept", "application/vnd.github+json").header("User-Agent", "koob").GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (reponse.statusCode() != 200) {
                return Optional.empty();
            }
            return lire(json.readTree(reponse.body()));
        } catch (IOException | JacksonException | IllegalArgumentException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /** Étiquette « v0.4.0 » → « 0.4.0 » ; la page doit être sur github.com, elle est proposée telle quelle en lien. */
    static Optional<VersionPubliee> lire(JsonNode release) {
        String etiquette = release.path("tag_name").asString("");
        String page = release.path("html_url").asString("");
        if (etiquette.isBlank() || !page.startsWith(PAGES_GITHUB) || release.path("draft").asBoolean(false)
                || release.path("prerelease").asBoolean(false)) {
            return Optional.empty();
        }
        return Optional.of(new VersionPubliee(etiquette.startsWith("v") ? etiquette.substring(1) : etiquette, page));
    }
}
