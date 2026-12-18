package com.koob.infra.hebergement;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.appro.ReceptionAchat;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.PageMouvements;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.domaine.modele.cube.ResultatRequete;
import com.koob.domaine.modele.decision.Decision;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.organisation.Organisation;
import com.koob.domaine.modele.scenario.Scenario;
import com.koob.domaine.port.sortant.DepotDecisions;
import com.koob.domaine.port.sortant.DepotHistorique;
import com.koob.domaine.port.sortant.DepotNotes;
import com.koob.domaine.port.sortant.DepotActions;
import com.koob.domaine.port.sortant.DepotEvaluations;
import com.koob.domaine.port.sortant.DepotFichesA3;
import com.koob.domaine.port.sortant.DepotAccompagnement;
import com.koob.domaine.modele.suivi.Accompagnement;
import com.koob.domaine.modele.probleme.FicheA3;
import com.koob.domaine.modele.maturite.EvaluationMaturite;
import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.modele.note.NoteArticle;
import com.koob.domaine.modele.historique.PhotoArticles;
import com.koob.domaine.modele.historique.PointHistorique;
import com.koob.domaine.port.sortant.DepotMappings;
import com.koob.domaine.port.sortant.DepotOrganisation;
import com.koob.domaine.port.sortant.DepotScenarios;
import com.koob.infra.duckdb.StockageCube;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Dépôts aiguillés vers l'espace ouvert par la requête en cours : les services du domaine restent des singletons
 * sans état et ne savent rien des espaces.
 */
public final class DepotsRoutes {

    private DepotsRoutes() {
    }

    public static final class Cube implements StockageCube {
        private static StockageCube c() {
            return EspaceCourant.exiger().cube();
        }

        @Override public void remplacer(List<Article> articles, Iterable<MouvementStock> mouvements) { c().remplacer(articles, mouvements); }
        @Override public ResultatCube interroger(RequeteCube requete) { return c().interroger(requete); }
        @Override public PageMouvements mouvements(RequeteCube requete, int debut, int limite) { return c().mouvements(requete, debut, limite); }
        @Override public ResultatRequete requeteLibre(String sql, int limite) { return c().requeteLibre(sql, limite); }
        @Override public EtatEntrepot etat() { return c().etat(); }
        @Override public String version() { return c().version(); }
        @Override public List<Article> articles() { return c().articles(); }
        @Override public void parcourirFluxJournaliers(Consumer<FluxJournalier> consommateur) { c().parcourirFluxJournaliers(consommateur); }
        @Override public Map<CleArticle, String> magasinsDeConsommation() { return c().magasinsDeConsommation(); }
        @Override public void remplacer(List<ReceptionAchat> receptions) { c().remplacer(receptions); }
        @Override public List<ReceptionAchat> toutes() { return c().toutes(); }
        @Override public void remplacerCommandesOuvertes(List<CommandeOuverte> commandes) { c().remplacerCommandesOuvertes(commandes); }
        @Override public List<CommandeOuverte> commandesOuvertes() { return c().commandesOuvertes(); }
        /** Les cubes des espaces sont fermés par le coffre, pas par Spring. */
        @Override public void close() { }
    }

    public static final class Mappings implements DepotMappings {
        private static DepotMappings d() {
            return EspaceCourant.exiger().mappings();
        }

        @Override public List<Mapping> lister() { return d().lister(); }
        @Override public Optional<Mapping> obtenir(String id) { return d().obtenir(id); }
        @Override public void enregistrer(Mapping mapping) { d().enregistrer(mapping); }
        @Override public void supprimer(String id) { d().supprimer(id); }
    }

    public static final class Scenarios implements DepotScenarios {
        private static DepotScenarios d() {
            return EspaceCourant.exiger().scenarios();
        }

        @Override public List<Scenario> lister() { return d().lister(); }
        @Override public Optional<Scenario> obtenir(String id) { return d().obtenir(id); }
        @Override public void enregistrer(Scenario scenario) { d().enregistrer(scenario); }
        @Override public void supprimer(String id) { d().supprimer(id); }
    }

    public static final class Decisions implements DepotDecisions {
        private static DepotDecisions d() {
            return EspaceCourant.exiger().decisions();
        }

        @Override public List<Decision> lister() { return d().lister(); }
        @Override public Optional<Decision> obtenir(String id) { return d().obtenir(id); }
        @Override public void enregistrer(Decision decision) { d().enregistrer(decision); }
        @Override public void supprimer(String id) { d().supprimer(id); }
    }

    public static final class Notes implements DepotNotes {
        private static DepotNotes d() {
            return EspaceCourant.exiger().notes();
        }

        @Override public List<NoteArticle> lister() { return d().lister(); }
        @Override public Optional<NoteArticle> obtenir(String id) { return d().obtenir(id); }
        @Override public void enregistrer(NoteArticle note) { d().enregistrer(note); }
        @Override public void supprimer(String id) { d().supprimer(id); }
    }

    public static final class Actions implements DepotActions {
        private static DepotActions d() {
            return EspaceCourant.exiger().actions();
        }

        @Override public List<ActionPlan> lister() { return d().lister(); }
        @Override public Optional<ActionPlan> obtenir(String id) { return d().obtenir(id); }
        @Override public void enregistrer(ActionPlan action) { d().enregistrer(action); }
        @Override public void supprimer(String id) { d().supprimer(id); }
    }

    public static final class Evaluations implements DepotEvaluations {
        private static DepotEvaluations d() {
            return EspaceCourant.exiger().evaluations();
        }

        @Override public List<EvaluationMaturite> lister() { return d().lister(); }
        @Override public Optional<EvaluationMaturite> obtenir(String id) { return d().obtenir(id); }
        @Override public void enregistrer(EvaluationMaturite evaluation) { d().enregistrer(evaluation); }
        @Override public void supprimer(String id) { d().supprimer(id); }
    }

    public static final class FichesA3 implements DepotFichesA3 {
        private static DepotFichesA3 d() {
            return EspaceCourant.exiger().fichesA3();
        }

        @Override public List<FicheA3> lister() { return d().lister(); }
        @Override public Optional<FicheA3> obtenir(String id) { return d().obtenir(id); }
        @Override public void enregistrer(FicheA3 fiche) { d().enregistrer(fiche); }
        @Override public void supprimer(String id) { d().supprimer(id); }
    }

    public static final class Accompagnements implements DepotAccompagnement {
        private static DepotAccompagnement d() {
            return EspaceCourant.exiger().accompagnement();
        }

        @Override public Optional<Accompagnement> lire() { return d().lire(); }
        @Override public void enregistrer(Accompagnement accompagnement) { d().enregistrer(accompagnement); }
        @Override public void supprimer() { d().supprimer(); }
    }

    public static final class Historique implements DepotHistorique {
        private static DepotHistorique d() {
            return EspaceCourant.exiger().historique();
        }

        @Override public List<PointHistorique> lister() { return d().lister(); }
        @Override public void enregistrer(PointHistorique point) { d().enregistrer(point); }
        @Override public void supprimer(String id) { d().supprimer(id); }
        @Override public void enregistrerArticles(PhotoArticles photo) { d().enregistrerArticles(photo); }
        @Override public Optional<PhotoArticles> articles(String id) { return d().articles(id); }
    }

    public static final class Organisations implements DepotOrganisation {
        private static DepotOrganisation d() {
            return EspaceCourant.exiger().organisation();
        }

        @Override public Organisation charger() { return d().charger(); }
        @Override public void enregistrer(Organisation organisation) { d().enregistrer(organisation); }
    }
}
