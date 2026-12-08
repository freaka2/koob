package com.koob.infra.config;

import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.sortant.DepotDecisions;
import com.koob.domaine.port.sortant.DepotScenarios;
import com.koob.domaine.port.sortant.DepotMappings;
import com.koob.domaine.port.sortant.DepotOrganisation;
import com.koob.domaine.port.sortant.DepotReceptions;
import com.koob.domaine.port.sortant.EntrepotCube;
import com.koob.domaine.port.sortant.LecteurTableau;
import com.koob.domaine.service.ServiceAnalyse;
import com.koob.domaine.service.ServiceCube;
import com.koob.domaine.service.ServiceDecisions;
import com.koob.domaine.service.ServiceImport;
import com.koob.domaine.service.ServiceMapping;
import com.koob.domaine.service.ServiceOrganisation;
import com.koob.domaine.service.ServicePilotage;
import com.koob.infra.organisation.DepotOrganisationJson;
import com.koob.domaine.service.ServiceReceptions;
import com.koob.domaine.service.ServiceReseau;
import com.koob.domaine.service.ServiceScenarios;
import com.koob.infra.duckdb.EntrepotCubeDuckDb;
import com.koob.infra.extraction.LecteurTableauTexte;
import com.koob.infra.json.DepotDecisionsJson;
import com.koob.infra.json.DepotScenariosJson;
import com.koob.infra.mapping.DepotMappingsJson;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/** Assemblage de l'hexagone : branche les adaptateurs d'infrastructure sur les services du domaine. */
@Configuration
public class ConfigurationKoob {

    private static final String PREFIXE_DUCKDB = "jdbc:duckdb:";
    private static final String MAPPINGS_PREDEFINIS = "classpath*:mappings/*.json";

    @Bean
    public EntrepotCubeDuckDb entrepotCube(@Value("${koob.duckdb.url}") String url) {
        creerRepertoireSiFichier(url);
        return new EntrepotCubeDuckDb(url);
    }

    @Bean
    public LecteurTableauTexte lecteurTableau() {
        return new LecteurTableauTexte();
    }

    @Bean
    public DepotMappingsJson depotMappings(JsonMapper json, @Value("${koob.mappings.repertoire}") Path repertoire)
            throws IOException {
        List<Mapping> predefinis = new ArrayList<>();
        for (Resource ressource : new PathMatchingResourcePatternResolver().getResources(MAPPINGS_PREDEFINIS)) {
            try (InputStream flux = ressource.getInputStream()) {
                predefinis.add(DepotMappingsJson.lire(json, flux));
            }
        }
        return new DepotMappingsJson(json, repertoire, predefinis);
    }

    @Bean
    public ServiceMapping serviceMapping(DepotMappings depot, LecteurTableau lecteur) {
        return new ServiceMapping(depot, lecteur);
    }

    @Bean
    public ServiceImport serviceImport(DepotMappings depot, LecteurTableau lecteur, EntrepotCube entrepot) {
        return new ServiceImport(depot, lecteur, entrepot);
    }

    @Bean
    public ServiceCube serviceCube(EntrepotCube entrepot) {
        return new ServiceCube(entrepot);
    }

    @Bean
    public ServiceAnalyse serviceAnalyse(EntrepotCube entrepot, DepotReceptions receptions) {
        return new ServiceAnalyse(entrepot, receptions);
    }

    @Bean
    public ServiceReceptions serviceReceptions(LecteurTableau lecteur, EntrepotCube entrepot, DepotReceptions receptions) {
        return new ServiceReceptions(lecteur, entrepot, receptions);
    }

    @Bean
    public DepotOrganisationJson depotOrganisation(JsonMapper json, @Value("${koob.organisation.fichier}") Path fichier) {
        return new DepotOrganisationJson(json, fichier);
    }

    @Bean
    public ServiceOrganisation serviceOrganisation(LecteurTableau lecteur, EntrepotCube entrepot, DepotOrganisation depot) {
        return new ServiceOrganisation(lecteur, entrepot, depot);
    }

    @Bean
    public ServicePilotage servicePilotage(AnalyserStocks analyse, DepotOrganisation depot) {
        return new ServicePilotage(analyse, depot);
    }

    @Bean
    public ServiceReseau serviceReseau(ServiceAnalyse analyse, EntrepotCube entrepot) {
        return new ServiceReseau(analyse, entrepot);
    }

    @Bean
    public Clock horloge() {
        return Clock.systemDefaultZone();
    }

    @Bean
    public DepotScenariosJson depotScenarios(JsonMapper json, @Value("${koob.scenarios.repertoire}") Path repertoire) {
        return new DepotScenariosJson(json, repertoire);
    }

    @Bean
    public DepotDecisionsJson depotDecisions(JsonMapper json, @Value("${koob.decisions.repertoire}") Path repertoire) {
        return new DepotDecisionsJson(json, repertoire);
    }

    @Bean
    public ServiceScenarios serviceScenarios(DepotScenarios depot, ServiceAnalyse analyse, Clock horloge) {
        return new ServiceScenarios(depot, analyse, horloge);
    }

    @Bean
    public ServiceDecisions serviceDecisions(DepotDecisions depot, DepotScenarios scenarios, DepotMappings mappings,
                                             AnalyserStocks analyse, EntrepotCube entrepot, Clock horloge) {
        return new ServiceDecisions(depot, scenarios, mappings, analyse, entrepot, horloge);
    }

    private static void creerRepertoireSiFichier(String url) {
        if (!url.startsWith(PREFIXE_DUCKDB)) {
            return;
        }
        String chemin = url.substring(PREFIXE_DUCKDB.length());
        if (chemin.isBlank() || chemin.startsWith(":memory:")) {
            return;
        }
        Path parent = Path.of(chemin).toAbsolutePath().getParent();
        try {
            Files.createDirectories(parent);
        } catch (IOException e) {
            throw new UncheckedIOException("Création du répertoire de données impossible : " + parent, e);
        }
    }
}
