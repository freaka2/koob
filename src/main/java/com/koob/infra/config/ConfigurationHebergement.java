package com.koob.infra.config;

import com.koob.domaine.modele.acces.ReglesHebergement;
import com.koob.domaine.port.entrant.GererAcces;
import com.koob.domaine.service.ServiceAcces;
import com.koob.infra.hebergement.CoffreEspacesFichiers;
import com.koob.infra.hebergement.RegistreAccesJson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

/**
 * Version hébergée : codes d'accès, espaces chiffrés, purge automatique. Inactive sur le poste de l'utilisateur
 * ({@code koob.hebergement.actif=false}) : un seul espace, sans clé, comme avant.
 */
@Configuration
@EnableScheduling
public class ConfigurationHebergement {

    private static final Logger LOG = LoggerFactory.getLogger(ConfigurationHebergement.class);

    @Bean
    public ReglesHebergement reglesHebergement(
            @Value("${koob.hebergement.actif:false}") boolean actif,
            @Value("${koob.hebergement.jeton-admin:}") String jetonAdmin,
            @Value("${koob.hebergement.demo-libre:true}") boolean demoLibre,
            @Value("${koob.hebergement.duree-demo-heures:24}") int dureeDemoHeures,
            @Value("${koob.hebergement.inactivite-max-jours:30}") int inactiviteJours,
            @Value("${koob.hebergement.espaces-max:200}") int espacesMax,
            @Value("${koob.hebergement.contact:}") String contact) {
        if (!actif) {
            return ReglesHebergement.LOCAL;
        }
        if (jetonAdmin != null && !jetonAdmin.isBlank() && jetonAdmin.length() < 24) {
            throw new IllegalStateException("Le jeton d'administration doit faire au moins 24 caractères");
        }
        return new ReglesHebergement(true, jetonAdmin, demoLibre, Duration.ofHours(dureeDemoHeures),
                Duration.ofDays(inactiviteJours), espacesMax, contact);
    }

    @Bean
    public RegistreAccesJson registreAcces(JsonMapper json, @Value("${koob.hebergement.repertoire}") Path repertoire) {
        return new RegistreAccesJson(json, repertoire.resolve("registre.json"));
    }

    @Bean
    public CoffreEspacesFichiers coffreEspaces(JsonMapper json, @Value("${koob.hebergement.repertoire}") Path repertoire,
                                               ConfigurationKoob.MappingsPredefinis predefinis,
                                               @Value("${koob.hebergement.memoire-espace-mo:512}") int memoireMo,
                                               Clock horloge) {
        return new CoffreEspacesFichiers(repertoire.resolve("espaces"), json, predefinis.liste(), memoireMo, horloge);
    }

    @Bean
    public ServiceAcces serviceAcces(RegistreAccesJson registre, CoffreEspacesFichiers coffre, ReglesHebergement regles,
                                     Clock horloge) {
        return new ServiceAcces(registre, coffre, regles, horloge);
    }

    @Bean
    public Entretien entretienHebergement(GererAcces acces, CoffreEspacesFichiers coffre, ReglesHebergement regles) {
        return new Entretien(acces, coffre, regles);
    }

    /** Purge des espaces expirés et libération de la mémoire des espaces inutilisés. */
    public static final class Entretien {
        private final GererAcces acces;
        private final CoffreEspacesFichiers coffre;
        private final ReglesHebergement regles;

        Entretien(GererAcces acces, CoffreEspacesFichiers coffre, ReglesHebergement regles) {
            this.acces = acces;
            this.coffre = coffre;
            this.regles = regles;
        }

        @Scheduled(fixedDelayString = "${koob.hebergement.entretien-ms:60000}", initialDelay = 30_000)
        public void entretenir() {
            if (!regles.actif()) {
                return;
            }
            coffre.fermerInactifs(Duration.ofMinutes(10));
            int purges = acces.purger();
            if (purges > 0) {
                LOG.info("{} espace(s) expiré(s) supprimé(s)", purges);
            }
        }
    }
}
