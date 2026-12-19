package com.koob.infra.config;

import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.port.entrant.AnalyserStocks;
import com.koob.domaine.port.sortant.DepotDecisions;
import com.koob.domaine.port.sortant.DepotNotes;
import com.koob.domaine.port.sortant.DepotActions;
import com.koob.domaine.port.sortant.DepotEvaluations;
import com.koob.domaine.port.sortant.DepotFichesA3;
import com.koob.domaine.port.sortant.DepotAccompagnement;
import com.koob.domaine.port.sortant.DepotHistorique;
import com.koob.domaine.port.sortant.DepotScenarios;
import com.koob.domaine.port.sortant.DepotMappings;
import com.koob.domaine.port.sortant.DepotOrganisation;
import com.koob.domaine.port.sortant.DepotCommandesOuvertes;
import com.koob.domaine.port.sortant.DepotReceptions;
import com.koob.domaine.port.sortant.EntrepotCube;
import com.koob.domaine.port.sortant.LecteurTableau;
import com.koob.domaine.service.ServiceAnalyse;
import com.koob.domaine.service.ServiceHistorique;
import com.koob.domaine.service.ServiceSecurite;
import com.koob.domaine.service.ServiceSuiviAccompagnement;
import com.koob.domaine.service.ServiceQualite;
import com.koob.domaine.service.ServiceCommandesOuvertes;
import com.koob.domaine.service.ServiceCube;
import com.koob.domaine.service.ServiceDecisions;
import com.koob.domaine.service.ServiceNotes;
import com.koob.domaine.service.ServicePlanActions;
import com.koob.domaine.service.ServiceResolutionProblemes;
import com.koob.domaine.service.ServiceMaturite;
import com.koob.domaine.service.ServiceEchelonnement;
import com.koob.domaine.service.ServiceImport;
import com.koob.domaine.service.ServiceMapping;
import com.koob.domaine.service.ServiceOrganisation;
import com.koob.domaine.service.ServiceArbitrage;
import com.koob.domaine.service.ServiceFiabiliteFournisseurs;
import com.koob.domaine.service.ServicePilotage;
import com.koob.domaine.service.ServiceEstimation;
import com.koob.domaine.service.ServiceProposition;
import com.koob.domaine.service.ServicePropositionCommandes;
import com.koob.infra.organisation.DepotOrganisationJson;
import com.koob.domaine.service.ServiceReceptions;
import com.koob.domaine.service.ServicePrevision;
import com.koob.domaine.service.ServiceReseau;
import com.koob.domaine.service.ServiceScenarios;
import com.koob.domaine.service.ServiceVersion;
import com.koob.infra.duckdb.EntrepotCubeDuckDb;
import com.koob.infra.duckdb.StockageCube;
import com.koob.infra.hebergement.DepotsRoutes;
import com.koob.infra.extraction.LecteurTableauTexte;
import com.koob.infra.json.DepotDecisionsJson;
import com.koob.infra.json.DepotNotesJson;
import com.koob.infra.json.DepotActionsJson;
import com.koob.infra.json.DepotEvaluationsJson;
import com.koob.infra.json.DepotFichesA3Json;
import com.koob.infra.json.DepotAccompagnementJson;
import com.koob.infra.json.DepotHistoriqueJson;
import com.koob.infra.json.DepotScenariosJson;
import com.koob.infra.mapping.DepotMappingsJson;
import com.koob.infra.version.SourceVersionsForge;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Assemblage de l'hexagone : branche les adaptateurs d'infrastructure sur les services du domaine. */
@Configuration
public class ConfigurationKoob {

    private static final String PREFIXE_DUCKDB = "jdbc:duckdb:";
    private static final String MAPPINGS_PREDEFINIS = "classpath*:mappings/*.json";

    /** Sur le poste : la base DuckDB locale. Hébergé : le cube de l'espace ouvert par la requête. */
    @Bean
    public StockageCube entrepotCube(@Value("${koob.duckdb.url}") String url,
                                     @Value("${koob.hebergement.actif:false}") boolean heberge) {
        if (heberge) {
            return new DepotsRoutes.Cube();
        }
        creerRepertoireSiFichier(url);
        return new EntrepotCubeDuckDb(url);
    }

    @Bean
    public MappingsPredefinis mappingsPredefinis(JsonMapper json) throws IOException {
        List<Mapping> predefinis = new ArrayList<>();
        for (Resource ressource : new PathMatchingResourcePatternResolver().getResources(MAPPINGS_PREDEFINIS)) {
            try (InputStream flux = ressource.getInputStream()) {
                predefinis.add(DepotMappingsJson.lire(json, flux));
            }
        }
        return new MappingsPredefinis(List.copyOf(predefinis));
    }

    /** Mappings livrés avec koob (SAP, Dynamics...), communs à tous les espaces. */
    public record MappingsPredefinis(List<Mapping> liste) {
    }

    @Bean
    public LecteurTableauTexte lecteurTableau(@Value("${koob.import.decompresse-max-mo:4096}") long decompresseMaxMo) {
        return new LecteurTableauTexte(decompresseMaxMo * 1024 * 1024);
    }

    @Bean
    public DepotMappings depotMappings(JsonMapper json, @Value("${koob.mappings.repertoire}") Path repertoire,
                                       MappingsPredefinis predefinis,
                                       @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.Mappings() : new DepotMappingsJson(json, repertoire, predefinis.liste());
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
    public ServiceCube serviceCube(EntrepotCube entrepot, ServiceAnalyse analyse) {
        return new ServiceCube(entrepot, analyse);
    }

    @Bean
    public ServiceAnalyse serviceAnalyse(EntrepotCube entrepot, DepotReceptions receptions) {
        return new ServiceAnalyse(entrepot, receptions);
    }

    @Bean
    public ServiceQualite serviceQualite(EntrepotCube entrepot) {
        return new ServiceQualite(entrepot);
    }

    @Bean
    public ServiceReceptions serviceReceptions(LecteurTableau lecteur, EntrepotCube entrepot, DepotReceptions receptions) {
        return new ServiceReceptions(lecteur, entrepot, receptions);
    }

    @Bean
    public ServiceCommandesOuvertes serviceCommandesOuvertes(LecteurTableau lecteur, EntrepotCube entrepot,
                                                             DepotCommandesOuvertes commandes) {
        return new ServiceCommandesOuvertes(lecteur, entrepot, commandes);
    }

    @Bean
    public ServiceEchelonnement serviceEchelonnement(ServiceAnalyse analyse, DepotCommandesOuvertes commandes) {
        return new ServiceEchelonnement(analyse, commandes);
    }

    @Bean
    public DepotOrganisation depotOrganisation(JsonMapper json, @Value("${koob.organisation.fichier}") Path fichier,
                                               @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.Organisations() : new DepotOrganisationJson(json, fichier);
    }

    @Bean
    public ServiceOrganisation serviceOrganisation(LecteurTableau lecteur, EntrepotCube entrepot, DepotOrganisation depot) {
        return new ServiceOrganisation(lecteur, entrepot, depot);
    }

    @Bean
    public ServicePilotage servicePilotage(AnalyserStocks analyse, DepotOrganisation depot,
                                           DepotCommandesOuvertes commandes) {
        return new ServicePilotage(analyse, depot, commandes);
    }

    @Bean
    public ServicePropositionCommandes servicePropositionCommandes(AnalyserStocks analyse, EntrepotCube entrepot,
                                                                   DepotCommandesOuvertes commandes,
                                                                   DepotOrganisation organisation,
                                                                   DepotMappings mappings) {
        return new ServicePropositionCommandes(analyse, entrepot, commandes, organisation, mappings);
    }

    @Bean
    public ServiceArbitrage serviceArbitrage(AnalyserStocks analyse) {
        return new ServiceArbitrage(analyse);
    }

    @Bean
    public ServiceProposition serviceProposition(AnalyserStocks analyse) {
        return new ServiceProposition(analyse);
    }

    @Bean
    public ServiceEstimation serviceEstimation() {
        return new ServiceEstimation();
    }

    @Bean
    public ServiceFiabiliteFournisseurs serviceFiabiliteFournisseurs(AnalyserStocks analyse, DepotMappings mappings) {
        return new ServiceFiabiliteFournisseurs(analyse, mappings);
    }

    @Bean
    public ServicePrevision servicePrevision(ServiceAnalyse analyse) {
        return new ServicePrevision(analyse);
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
    public DepotScenarios depotScenarios(JsonMapper json, @Value("${koob.scenarios.repertoire}") Path repertoire,
                                         @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.Scenarios() : new DepotScenariosJson(json, repertoire);
    }

    @Bean
    public DepotDecisions depotDecisions(JsonMapper json, @Value("${koob.decisions.repertoire}") Path repertoire,
                                         @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.Decisions() : new DepotDecisionsJson(json, repertoire);
    }

    @Bean
    public DepotNotes depotNotes(JsonMapper json, @Value("${koob.notes.repertoire}") Path repertoire,
                                 @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.Notes() : new DepotNotesJson(json, repertoire);
    }

    @Bean
    public ServiceNotes serviceNotes(DepotNotes depot, Clock horloge) {
        return new ServiceNotes(depot, horloge);
    }

    @Bean
    public DepotActions depotActions(JsonMapper json, @Value("${koob.actions.repertoire}") Path repertoire,
                                     @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.Actions() : new DepotActionsJson(json, repertoire);
    }

    @Bean
    public ServicePlanActions servicePlanActions(DepotActions depot, Clock horloge) {
        return new ServicePlanActions(depot, horloge);
    }

    @Bean
    public DepotEvaluations depotEvaluations(JsonMapper json, @Value("${koob.maturite.repertoire}") Path repertoire,
                                             @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.Evaluations() : new DepotEvaluationsJson(json, repertoire);
    }

    @Bean
    public DepotFichesA3 depotFichesA3(JsonMapper json, @Value("${koob.a3.repertoire}") Path repertoire,
                                       @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.FichesA3() : new DepotFichesA3Json(json, repertoire);
    }

    @Bean
    public ServiceResolutionProblemes serviceResolutionProblemes(DepotFichesA3 depot, ServicePlanActions plan,
                                                                 Clock horloge) {
        return new ServiceResolutionProblemes(depot, plan, horloge);
    }

    @Bean
    public DepotAccompagnement depotAccompagnement(JsonMapper json,
                                                   @Value("${koob.accompagnement.repertoire}") Path repertoire,
                                                   @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.Accompagnements() : new DepotAccompagnementJson(json, repertoire);
    }

    @Bean
    public ServiceSuiviAccompagnement serviceSuiviAccompagnement(DepotAccompagnement depot, ServiceHistorique historique,
                                                                 Clock horloge) {
        return new ServiceSuiviAccompagnement(depot, historique, horloge);
    }

    @Bean
    public ServiceMaturite serviceMaturite(DepotEvaluations depot, Clock horloge) {
        return new ServiceMaturite(depot, horloge);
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

    @Bean
    public DepotHistorique depotHistorique(JsonMapper json, @Value("${koob.historique.repertoire}") Path repertoire,
                                           @Value("${koob.hebergement.actif:false}") boolean heberge) {
        return heberge ? new DepotsRoutes.Historique() : new DepotHistoriqueJson(json, repertoire);
    }

    @Bean
    public ServiceHistorique serviceHistorique(DepotHistorique depot, EntrepotCube entrepot, AnalyserStocks analyse,
                                               ServiceQualite qualite, Clock horloge) {
        return new ServiceHistorique(depot, entrepot, analyse, qualite, horloge);
    }

    /**
     * Version installée : connue seulement dans l'application de bureau (jpackage passe {@code -Dkoob.version}). Le
     * jar lancé à la main et la version hébergée ne proposent pas la vérification.
     */
    @Bean
    public ServiceVersion serviceVersion(JsonMapper json, @Value("${koob.version:}") String version,
                                         @Value("${koob.poste:false}") boolean poste,
                                         @Value("${koob.version.source}") URI source,
                                         @Value("${koob.code-source}") String codeSource) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        String pages = codeSource.strip().replaceAll("/+$", "") + "/releases/";
        return new ServiceVersion(poste ? version : null, codeSource,
                new SourceVersionsForge(client, json, source, pages));
    }

    /** {@code /.well-known/security.txt} : publié seulement si un contact est configuré (KOOB_SECURITE). */
    @Bean
    public ServiceSecurite serviceSecurite(@Value("${koob.securite.contact:}") String contact, Clock horloge) {
        return new ServiceSecurite(contact, horloge);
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
