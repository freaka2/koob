package com.koob.infra.version;

import com.koob.domaine.modele.version.VersionPubliee;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class SourceVersionsForgeTest {

    private static final String PAGES = "https://github.com/freaka2/koob/releases/";

    private final JsonMapper json = JsonMapper.builder().build();
    private HttpServer serveur;

    @AfterEach
    void arreter() {
        if (serveur != null) {
            serveur.stop(0);
        }
    }

    /** Serveur local qui répond comme l'API d'une forge : statut et corps donnés. */
    private SourceVersionsForge source(int statut, String corps) throws IOException {
        serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.createContext("/releases/latest", echange -> {
            byte[] octets = corps.getBytes(StandardCharsets.UTF_8);
            echange.sendResponseHeaders(statut, octets.length);
            try (OutputStream sortie = echange.getResponseBody()) {
                sortie.write(octets);
            }
        });
        serveur.start();
        URI adresse = URI.create("http://127.0.0.1:" + serveur.getAddress().getPort() + "/releases/latest");
        return new SourceVersionsForge(HttpClient.newHttpClient(), json, adresse, PAGES);
    }

    @Test
    void lit_la_derniere_release() throws IOException {
        Optional<VersionPubliee> v = source(200, """
                {"tag_name": "v0.4.0", "html_url": "https://github.com/freaka2/koob/releases/tag/v0.4.0",
                 "draft": false, "prerelease": false}""").derniere();

        assertThat(v).contains(new VersionPubliee("0.4.0", "https://github.com/freaka2/koob/releases/tag/v0.4.0"));
    }

    @Test
    void etiquette_sans_v_gardee_telle_quelle() throws IOException {
        assertThat(source(200, """
                {"tag_name": "1.0", "html_url": "https://github.com/freaka2/koob/releases/tag/1.0"}""").derniere())
                .map(VersionPubliee::numero).contains("1.0");
    }

    @Test
    void lit_la_derniere_version_d_une_forge_forgejo() throws IOException {
        serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.createContext("/api/v1/repos/koob/koob/releases/latest", echange -> {
            byte[] octets = """
                    {"id": 3, "tag_name": "v0.5.0", "name": "0.5.0", "draft": false, "prerelease": false,
                     "html_url": "https://git.koob.example/koob/koob/releases/tag/v0.5.0"}"""
                    .getBytes(StandardCharsets.UTF_8);
            echange.sendResponseHeaders(200, octets.length);
            try (OutputStream sortie = echange.getResponseBody()) {
                sortie.write(octets);
            }
        });
        serveur.start();
        URI adresse = URI.create("http://127.0.0.1:" + serveur.getAddress().getPort()
                + "/api/v1/repos/koob/koob/releases/latest");

        assertThat(new SourceVersionsForge(HttpClient.newHttpClient(), json, adresse,
                "https://git.koob.example/koob/koob/releases/").derniere())
                .contains(new VersionPubliee("0.5.0", "https://git.koob.example/koob/koob/releases/tag/v0.5.0"));
    }

    @Test
    void ignore_une_reponse_inattendue() throws IOException {
        assertThat(source(404, "{\"message\": \"Not Found\"}").derniere()).isEmpty();
    }

    @Test
    void ignore_un_corps_illisible() throws IOException {
        assertThat(source(200, "pas du json").derniere()).isEmpty();
    }

    @Test
    void ignore_une_page_hors_du_depot_ou_une_preversion() throws IOException {
        assertThat(source(200, """
                {"tag_name": "v9.0", "html_url": "https://ailleurs.example/koob"}""").derniere()).isEmpty();
        arreter();
        assertThat(source(200, """
                {"tag_name": "v9.0", "html_url": "https://github.com/autre/koob/releases/tag/v9.0"}""").derniere())
                .as("autre dépôt sur la même forge").isEmpty();
        arreter();
        assertThat(source(200, """
                {"tag_name": "v9.0", "html_url": "https://github.com/freaka2/koob/releases/x", "prerelease": true}""").derniere()).isEmpty();
        arreter();
        assertThat(source(200, """
                {"tag_name": "v9.0", "html_url": "https://github.com/freaka2/koob/releases/x", "draft": true}""").derniere()).isEmpty();
        arreter();
        assertThat(source(200, "{\"html_url\": \"https://github.com/freaka2/koob/releases/x\"}").derniere()).isEmpty();
    }

    @Test
    void ignore_une_source_injoignable() throws IOException {
        source(200, "{}");
        URI adresse = URI.create("http://127.0.0.1:" + serveur.getAddress().getPort() + "/releases/latest");
        arreter();
        serveur = null;

        assertThat(new SourceVersionsForge(HttpClient.newHttpClient(), json, adresse, PAGES).derniere()).isEmpty();
    }
}
