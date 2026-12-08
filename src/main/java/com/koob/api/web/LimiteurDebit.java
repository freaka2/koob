package com.koob.api.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Compteurs par adresse IP sur des fenêtres fixes, en mémoire (un seul serveur). Suffisant contre l'essai de
 * codes ou de clés au hasard et l'abus d'une démonstration ; un pare-feu applicatif reste préférable en amont.
 */
@Component
public final class LimiteurDebit {

    private static final long MINUTE = 60_000;
    private static final long QUART_HEURE = 15 * MINUTE;
    private static final long HEURE = 60 * MINUTE;
    private static final int MAX_ENTREES = 50_000;

    private final int requetesParMinute;
    private final int creationsParHeure;
    private final int echecsParQuartHeure;
    private final Map<String, Fenetre> compteurs = new ConcurrentHashMap<>();

    private static final class Fenetre {
        final long debut;
        int n;

        Fenetre(long debut) {
            this.debut = debut;
        }
    }

    public LimiteurDebit(@Value("${koob.hebergement.requetes-par-minute:600}") int requetesParMinute,
                         @Value("${koob.hebergement.creations-par-heure:10}") int creationsParHeure,
                         @Value("${koob.hebergement.echecs-par-quart-heure:20}") int echecsParQuartHeure) {
        this.requetesParMinute = requetesParMinute;
        this.creationsParHeure = creationsParHeure;
        this.echecsParQuartHeure = echecsParQuartHeure;
    }

    /** Vrai si l'adresse a trop échoué à s'authentifier récemment. */
    public boolean bloque(String ip) {
        Fenetre f = compteurs.get("echec|" + ip);
        return f != null && System.currentTimeMillis() - f.debut < QUART_HEURE && f.n >= echecsParQuartHeure;
    }

    /** Compte une requête (et une ouverture d'espace si c'en est une) ; faux si une limite est dépassée. */
    public boolean autoriser(String ip, boolean creationEspace) {
        if (!incrementer("req|" + ip, MINUTE, requetesParMinute)) {
            return false;
        }
        return !creationEspace || incrementer("cre|" + ip, HEURE, creationsParHeure);
    }

    public void echec(String ip) {
        incrementer("echec|" + ip, QUART_HEURE, Integer.MAX_VALUE);
    }

    private boolean incrementer(String cle, long duree, int max) {
        long maintenant = System.currentTimeMillis();
        if (compteurs.size() > MAX_ENTREES) {
            compteurs.values().removeIf(f -> maintenant - f.debut > HEURE);
        }
        Fenetre f = compteurs.compute(cle, (k, ancienne) ->
                ancienne == null || maintenant - ancienne.debut >= duree ? new Fenetre(maintenant) : ancienne);
        synchronized (f) {
            if (f.n >= max) {
                return false;
            }
            f.n++;
            return true;
        }
    }
}
