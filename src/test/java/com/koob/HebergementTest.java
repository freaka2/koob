package com.koob;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** Version hébergée de bout en bout, par HTTP : codes, espaces isolés, clés, quotas, administration. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "koob.hebergement.actif=true",
        "koob.hebergement.repertoire=target/test-hebergement",
        "koob.hebergement.jeton-admin=jeton-admin-de-test-assez-long",
        "koob.hebergement.contact=essai@koob.example",
        "koob.securite.contact=securite@koob.example",
        "koob.code-source=https://git.koob.example/koob/koob",
        "koob.hebergement.creations-par-heure=1000",
        "koob.hebergement.echecs-par-quart-heure=1000",
        "koob.mappings.repertoire=target/test-mappings-h", "koob.organisation.fichier=target/test-organisation-h.json",
        "koob.scenarios.repertoire=target/test-scenarios-h", "koob.decisions.repertoire=target/test-decisions-h",
        "koob.historique.repertoire=target/test-historique-h",
        "koob.notes.repertoire=target/test-notes-h", "koob.actions.repertoire=target/test-actions-h",
        "koob.maturite.repertoire=target/test-maturite-h", "koob.a3.repertoire=target/test-a3-h",
        "koob.accompagnement.repertoire=target/test-accompagnement-h"})
class HebergementTest {

    static final String ADMIN = "jeton-admin-de-test-assez-long";
    static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort
    int port;

    final HttpClient client = HttpClient.newHttpClient();

    HttpResponse<String> appel(String methode, String chemin, String corps, String... entetes) throws Exception {
        var requete = HttpRequest.newBuilder(URI.create("http://localhost:" + port + chemin))
                .method(methode, corps == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(corps));
        if (corps != null && !java.util.List.of(entetes).contains("Content-Type")) {
            requete.header("Content-Type", "application/json");
        }
        for (int i = 0; i < entetes.length; i += 2) {
            requete.header(entetes[i], entetes[i + 1]);
        }
        return client.send(requete.build(), HttpResponse.BodyHandlers.ofString());
    }

    JsonNode json(HttpResponse<String> r) {
        return JSON.readTree(r.body());
    }

    @Test
    void security_txt_et_adresse_du_code_source_sans_cle() throws Exception {
        var securite = appel("GET", "/.well-known/security.txt", null);
        assertThat(securite.statusCode()).isEqualTo(200);
        assertThat(securite.headers().firstValue("Content-Type")).hasValueSatisfying(t -> assertThat(t).startsWith("text/plain"));
        assertThat(securite.body()).startsWith("Contact: mailto:securite@koob.example\nExpires: ");

        // Le lien « Code source (AGPL) » doit être donné à tout visiteur, avant même d'ouvrir un espace.
        var version = appel("GET", "/api/version", null);
        assertThat(version.statusCode()).isEqualTo(200);
        assertThat(json(version).get("codeSource").asString()).isEqualTo("https://git.koob.example/koob/koob");
        assertThat(appel("POST", "/api/version/verifier", null).statusCode()).as("seule la lecture est ouverte").isEqualTo(401);
    }

    @Test
    void parcours_complet_avec_isolement_des_espaces() throws Exception {
        var etat = json(appel("GET", "/api/hebergement", null));
        assertThat(etat.get("actif").asBoolean()).isTrue();
        assertThat(etat.get("contact").asString()).isEqualTo("essai@koob.example");

        // Sans clé : refusé, avec les en-têtes de sécurité
        var sansCle = appel("GET", "/api/etat", null);
        assertThat(sansCle.statusCode()).isEqualTo(401);
        assertThat(sansCle.headers().firstValue("Content-Security-Policy")).isPresent();
        assertThat(sansCle.headers().firstValue("Cache-Control")).hasValue("no-store");
        assertThat(appel("GET", "/espace.js", null).headers().firstValue("Cache-Control"))
                .as("scripts revalidés à chaque chargement").hasValue("no-cache");

        // Administration : jeton exigé, puis création d'un code
        assertThat(appel("GET", "/api/admin/codes", null).statusCode()).isEqualTo(401);
        assertThat(appel("GET", "/api/admin/codes", null, "X-Koob-Admin", "faux").statusCode()).isEqualTo(401);
        var code = appel("POST", "/api/admin/codes", "{\"libelle\":\"Test\",\"dureeJours\":10,\"espacesMax\":1,\"importMaxMo\":5}",
                "X-Koob-Admin", ADMIN);
        assertThat(code.statusCode()).isEqualTo(201);
        String leCode = json(code).get("code").asString();

        // Un espace avec le code, un espace de démonstration
        var a = appel("POST", "/api/espaces", "{\"code\":\"" + leCode + "\"}");
        assertThat(a.statusCode()).isEqualTo(201);
        String cleA = json(a).get("jeton").asString();
        assertThat(appel("POST", "/api/espaces", "{\"code\":\"" + leCode + "\"}").statusCode())
                .as("quota d'un espace atteint").isEqualTo(403);
        assertThat(json(a).get("espace").get("demonstration").asBoolean()).isFalse();
        var b = json(appel("POST", "/api/espaces", "{}"));
        assertThat(b.get("espace").get("demonstration").asBoolean())
                .as("la page charge l'exemple et affiche le bandeau d'essai d'après ce champ").isTrue();
        String cleB = b.get("jeton").asString();
        assertThat(json(appel("GET", "/api/espace", null, "X-Koob-Acces", cleB)).get("demonstration").asBoolean()).isTrue();

        // A charge l'exemple ; B ne voit rien de A
        assertThat(appel("POST", "/api/imports/exemple", null, "X-Koob-Acces", cleA).statusCode()).isEqualTo(200);
        assertThat(json(appel("GET", "/api/etat", null, "X-Koob-Acces", cleA)).get("nbArticles").asLong()).isEqualTo(180);
        assertThat(json(appel("GET", "/api/etat", null, "X-Koob-Acces", cleB)).get("nbArticles").asLong()).isZero();

        // Table de correspondance des pseudonymes : gardée telle quelle pour A, chiffrée en plus sur le disque
        assertThat(appel("GET", "/api/espace/correspondances", null, "X-Koob-Acces", cleA).statusCode()).isEqualTo(204);
        String table = "TABLE-CHIFFREE-PAR-LE-NAVIGATEUR";
        assertThat(appel("PUT", "/api/espace/correspondances", table, "X-Koob-Acces", cleA,
                "Content-Type", "application/octet-stream").statusCode()).isEqualTo(204);
        var lue = appel("GET", "/api/espace/correspondances", null, "X-Koob-Acces", cleA);
        assertThat(lue.statusCode()).isEqualTo(200);
        assertThat(lue.body()).isEqualTo(table);
        assertThat(appel("GET", "/api/espace/correspondances", null, "X-Koob-Acces", cleB).statusCode())
                .as("B ne voit pas la table de A").isEqualTo(204);
        assertThat(appel("GET", "/api/espace/correspondances", null).statusCode()).isEqualTo(401);
        try (var fichiers = java.nio.file.Files.walk(java.nio.file.Path.of("target/test-hebergement"))) {
            // La base DuckDB, verrouillée tant que l'espace est ouvert, est vérifiée par CoffreEspacesFichiersTest.
            assertThat(fichiers.filter(java.nio.file.Files::isRegularFile)
                    .filter(f -> !f.getFileName().toString().startsWith("cube.duckdb")).noneMatch(f -> {
                try {
                    return new String(java.nio.file.Files.readAllBytes(f), java.nio.charset.StandardCharsets.ISO_8859_1).contains(table);
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            })).as("table illisible sur le disque").isTrue();
        }

        // Clé de B sur l'identifiant de A : refusé
        String melange = cleA.split("\\.")[0] + "." + cleB.split("\\.")[1];
        assertThat(appel("GET", "/api/etat", null, "X-Koob-Acces", melange).statusCode()).isEqualTo(401);

        // Démonstration : pas d'envoi de fichiers
        var envoi = appel("POST", "/api/imports", "x", "X-Koob-Acces", cleB, "Content-Type", "multipart/form-data; boundary=x");
        assertThat(envoi.statusCode()).isEqualTo(403);
        assertThat(json(envoi).get("detail").asString()).as("le refus dit où demander un code").contains("essai@koob.example");

        // L'utilisateur supprime son espace : la clé ne sert plus
        assertThat(appel("DELETE", "/api/espace", null, "X-Koob-Acces", cleA).statusCode()).isEqualTo(204);
        assertThat(appel("GET", "/api/etat", null, "X-Koob-Acces", cleA).statusCode()).isEqualTo(401);

        var espaces = json(appel("GET", "/api/admin/espaces", null, "X-Koob-Admin", ADMIN));
        assertThat(espaces.size()).isGreaterThanOrEqualTo(1);
    }
}
