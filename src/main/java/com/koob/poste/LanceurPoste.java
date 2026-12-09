package com.koob.poste;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Lancement de koob comme une application de bureau (installateurs construits par jpackage, qui passent
 * {@code -Dkoob.poste=true}) : petite fenêtre de contrôle, navigateur ouvert tout seul, journal dans
 * {@code ~/.koob/koob.log} puisqu'il n'y a pas de terminal. Sans écran (serveur, tests), tout passe par la console.
 */
public final class LanceurPoste {

    static final int PORT_HABITUEL = 8080;
    private static final String OPTION_PORT = "--server.port=";
    private static final Path XDG_OPEN = Path.of("/usr/bin/xdg-open");

    private LanceurPoste() {
    }

    public static void lancer(Class<?> application, String[] args) {
        // Avant tout usage d'AWT : Spring Boot passe sinon la JVM en mode sans écran.
        System.setProperty("java.awt.headless", Boolean.toString(GraphicsEnvironment.isHeadless()));
        boolean ecran = !GraphicsEnvironment.isHeadless();
        Demarrage demarrage = Demarrage.choisir(portDemande(args));
        if (demarrage.dejaLance()) {
            ouvrirNavigateur(Demarrage.adresse(demarrage.port()));
            return;
        }
        FenetrePoste fenetre = ecran ? FenetrePoste.afficher(dossierDonnees()) : null;
        try {
            SpringApplication app = new SpringApplication(application);
            app.setHeadless(!ecran);
            ConfigurableApplicationContext contexte = app.run(arguments(args, demarrage.port()));
            int port = contexte instanceof WebServerApplicationContext web ? web.getWebServer().getPort() : demarrage.port();
            URI adresse = Demarrage.adresse(port);
            if (fenetre != null) fenetre.pret(adresse, () -> ouvrirNavigateur(adresse), () -> arreter(contexte));
            else System.out.println("koob est prêt : " + adresse);
            ouvrirNavigateur(adresse);
        } catch (RuntimeException e) {
            if (fenetre == null) throw e;
            fenetre.echec(e);
        }
    }

    /** Port demandé en argument (--server.port=…), sinon (ou s'il n'est pas un nombre) le port habituel. */
    static int portDemande(String[] args) {
        return Arrays.stream(args).filter(a -> a.startsWith(OPTION_PORT)).reduce((a, b) -> b)
                .map(a -> {
                    try {
                        return Integer.parseInt(a.substring(OPTION_PORT.length()).trim());
                    } catch (NumberFormatException e) {
                        return PORT_HABITUEL;
                    }
                }).orElse(PORT_HABITUEL);
    }

    /** Arguments de l'utilisateur (sans son port, déjà pris en compte), puis ceux du poste : port et journal. */
    static String[] arguments(String[] args, int port) {
        return Stream.concat(Arrays.stream(args).filter(a -> !a.startsWith(OPTION_PORT)), Stream.of(OPTION_PORT + port,
                "--logging.file.name=" + dossierDonnees().resolve("koob.log"))).toArray(String[]::new);
    }

    static Path dossierDonnees() {
        return Path.of(System.getProperty("user.home"), ".koob");
    }

    private static void arreter(ConfigurableApplicationContext contexte) {
        System.exit(SpringApplication.exit(contexte));
    }

    /** Navigateur par défaut ; sous Linux sans intégration AWT, xdg-open. Échec silencieux : l'adresse reste affichée. */
    static void ouvrirNavigateur(URI adresse) {
        try {
            if (!GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(adresse);
            } else if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")
                    && !GraphicsEnvironment.isHeadless() && Files.isExecutable(XDG_OPEN)) {
                // Chemin absolu : pas de programme homonyme pris dans le PATH.
                new ProcessBuilder(XDG_OPEN.toString(), adresse.toString()).start();
            } else {
                System.out.println("Ouvrez " + adresse + " dans votre navigateur.");
            }
        } catch (IOException | UnsupportedOperationException e) {
            System.out.println("Ouvrez " + adresse + " dans votre navigateur.");
        }
    }
}
