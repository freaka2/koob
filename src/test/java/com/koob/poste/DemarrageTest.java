package com.koob.poste;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class DemarrageTest {

    @Test
    void demarre_sur_le_port_habituel_quand_il_est_libre() {
        assertThat(Demarrage.choisir(8080, p -> true, p -> true)).isEqualTo(new Demarrage(false, 8080));
    }

    @Test
    void ne_relance_pas_koob_s_il_tourne_deja() {
        assertThat(Demarrage.choisir(8080, p -> true, p -> false)).isEqualTo(new Demarrage(true, 8080));
    }

    @Test
    void prend_un_port_libre_quand_une_autre_application_occupe_le_port_habituel() {
        assertThat(Demarrage.choisir(8080, p -> false, p -> false)).isEqualTo(new Demarrage(false, 0));
    }

    @Test
    void adresse_locale() {
        assertThat(Demarrage.adresse(8080)).hasToString("http://127.0.0.1:8080/");
    }

    @Test
    void voit_si_un_port_est_occupe() throws Exception {
        try (ServerSocket occupe = new ServerSocket(0, 1, InetAddress.getByName(Demarrage.HOTE))) {
            assertThat(Demarrage.portLibre(occupe.getLocalPort())).isFalse();
            assertThat(Demarrage.koobRepond(occupe.getLocalPort())).isFalse();   // occupé, mais pas par koob
        }
    }

    @Test
    void reconnait_un_koob_qui_repond() throws Exception {
        HttpServer serveur = serveur("{\"actif\":false}");
        try {
            assertThat(Demarrage.koobRepond(serveur.getAddress().getPort())).isTrue();
        } finally {
            serveur.stop(0);
        }
    }

    @Test
    void ne_confond_pas_koob_avec_une_autre_application() throws Exception {
        HttpServer serveur = serveur("<html>autre</html>");
        try {
            assertThat(Demarrage.koobRepond(serveur.getAddress().getPort())).isFalse();
            assertThat(Demarrage.choisir(serveur.getAddress().getPort())).isEqualTo(new Demarrage(false, 0));
        } finally {
            serveur.stop(0);
        }
    }

    private static HttpServer serveur(String reponse) throws Exception {
        HttpServer serveur = HttpServer.create(new InetSocketAddress(InetAddress.getByName(Demarrage.HOTE), 0), 0);
        serveur.createContext("/api/hebergement", echange -> {
            byte[] corps = reponse.getBytes(StandardCharsets.UTF_8);
            echange.sendResponseHeaders(200, corps.length);
            try (var sortie = echange.getResponseBody()) {
                sortie.write(corps);
            }
        });
        serveur.start();
        return serveur;
    }
}
