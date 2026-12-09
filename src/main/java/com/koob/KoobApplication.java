package com.koob;

import com.koob.poste.LanceurPoste;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Point d'entrée. Architecture hexagonale :
 * <ul>
 *   <li>{@code com.koob.domaine} : modèle, règles métier et ports — aucune dépendance technique ;</li>
 *   <li>{@code com.koob.api} : adaptateurs entrants (REST) qui appellent les ports entrants ;</li>
 *   <li>{@code com.koob.infra} : adaptateurs sortants (DuckDB, lecteurs ERP) et assemblage Spring.</li>
 * </ul>
 * Lancé par une application installée ({@code -Dkoob.poste=true}, voir {@link LanceurPoste}) : fenêtre de contrôle
 * et navigateur ouvert tout seul.
 */
@SpringBootApplication
public class KoobApplication {

    public static void main(String[] args) {
        if (Boolean.getBoolean("koob.poste")) {
            LanceurPoste.lancer(KoobApplication.class, args);
            return;
        }
        SpringApplication.run(KoobApplication.class, args);
    }
}
