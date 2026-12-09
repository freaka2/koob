package com.koob.poste;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LanceurPosteTest {

    @Test
    void ajoute_le_port_et_le_journal_aux_arguments_de_l_utilisateur() {
        String[] args = LanceurPoste.arguments(new String[]{"--debug"}, 0);

        assertThat(args).containsExactly("--debug", "--server.port=0",
                "--logging.file.name=" + Path.of(System.getProperty("user.home"), ".koob", "koob.log"));
    }

    @Test
    void respecte_le_port_demande_en_argument() {
        assertThat(LanceurPoste.portDemande(new String[]{})).isEqualTo(8080);
        assertThat(LanceurPoste.portDemande(new String[]{"--server.port=9000", "--debug"})).isEqualTo(9000);
        assertThat(LanceurPoste.portDemande(new String[]{"--server.port=abc"})).isEqualTo(8080);
        assertThat(LanceurPoste.arguments(new String[]{"--server.port=9000", "--debug"}, 9000))
                .startsWith("--debug", "--server.port=9000").hasSize(3);
    }

    @Test
    void sans_ecran_donne_l_adresse_a_ouvrir() {
        System.setProperty("java.awt.headless", "true");
        PrintStream console = System.out;
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        System.setOut(new PrintStream(sortie, true, StandardCharsets.UTF_8));
        try {
            LanceurPoste.ouvrirNavigateur(URI.create("http://127.0.0.1:8080/"));
        } finally {
            System.setOut(console);
        }
        assertThat(sortie.toString(StandardCharsets.UTF_8)).contains("http://127.0.0.1:8080/");
    }
}
