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
 * Dernière version publiée de koob sur sa forge (API publique, sans jeton) : GitHub
 * ({@code https://api.github.com/repos/<propriétaire>/<dépôt>/releases/latest}) ou Forgejo / Gitea
 * ({@code https://<forge>/api/v1/repos/<propriétaire>/<dépôt>/releases/latest}), qui répondent avec les mêmes champs.
 * Une seule requête, sans aucune donnée de l'utilisateur : seule l'adresse IP du poste est vue par la forge.
 */
public final class SourceVersionsForge implements SourceVersions {

    private static final Duration DELAI = Duration.ofSeconds(5);

    private final HttpClient client;
    private final JsonMapper json;
    private final URI adresse;
    private final String pages;

    /**
     * @param adresse API de la dernière version publiée
     * @param pages   début obligatoire de la page proposée en lien (pages des versions du dépôt, ex.
     *                {@code https://github.com/freaka2/koob/releases/}) : une réponse qui renverrait ailleurs est ignorée
     */
    public SourceVersionsForge(HttpClient client, JsonMapper json, URI adresse, String pages) {
        this.client = client;
        this.json = json;
        this.adresse = adresse;
        this.pages = pages;
    }

    @Override
    public Optional<VersionPubliee> derniere() {
        try {
            HttpResponse<String> reponse = client.send(HttpRequest.newBuilder(adresse).timeout(DELAI)
                    .header("Accept", "application/json").header("User-Agent", "koob").GET().build(),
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

    /** Étiquette « v0.4.0 » → « 0.4.0 » ; la page doit être celle du dépôt, elle est proposée telle quelle en lien. */
    Optional<VersionPubliee> lire(JsonNode release) {
        String etiquette = release.path("tag_name").asString("");
        String page = release.path("html_url").asString("");
        if (etiquette.isBlank() || !page.startsWith(pages) || release.path("draft").asBoolean(false)
                || release.path("prerelease").asBoolean(false)) {
            return Optional.empty();
        }
        return Optional.of(new VersionPubliee(etiquette.startsWith("v") ? etiquette.substring(1) : etiquette, page));
    }
}
