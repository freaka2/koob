package com.koob.poste;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.IntPredicate;

/**
 * Où démarrer koob sur le poste : sur son port habituel s'il est libre ; si koob y tourne déjà (second double-clic),
 * on ne relance rien et on rouvre simplement le navigateur ; si une autre application occupe le port, sur un port
 * libre choisi par le système (0).
 *
 * @param dejaLance koob répond déjà sur le port habituel
 * @param port      port à demander au serveur (0 : au choix du système)
 */
public record Demarrage(boolean dejaLance, int port) {

    /** Adresse locale où koob écoute (application.properties : server.address=127.0.0.1). */
    public static final String HOTE = "127.0.0.1";

    static Demarrage choisir(int portHabituel, IntPredicate koobRepond, IntPredicate portLibre) {
        if (portLibre.test(portHabituel)) return new Demarrage(false, portHabituel);
        if (koobRepond.test(portHabituel)) return new Demarrage(true, portHabituel);
        return new Demarrage(false, 0);
    }

    public static Demarrage choisir(int portHabituel) {
        return choisir(portHabituel, Demarrage::koobRepond, Demarrage::portLibre);
    }

    public static URI adresse(int port) {
        return URI.create("http://" + HOTE + ":" + port + "/");
    }

    /** Le port est libre sur l'adresse locale. */
    static boolean portLibre(int port) {
        try (ServerSocket s = new ServerSocket(port, 1, InetAddress.getByName(HOTE))) {
            s.setReuseAddress(true);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Un koob répond sur ce port : son point d'API public d'état de l'hébergement renvoie du JSON. */
    static boolean koobRepond(int port) {
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
            HttpResponse<String> r = client.send(HttpRequest.newBuilder(adresse(port).resolve("api/hebergement"))
                    .timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
            return r.statusCode() == 200 && r.body().contains("\"actif\"");
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
