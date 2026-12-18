package com.koob.api.rest;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.modele.exemple.SecteurExemple;
import com.koob.domaine.port.entrant.ImporterCommandesOuvertes;
import com.koob.domaine.port.entrant.ImporterExtraction;
import com.koob.domaine.port.entrant.ImporterReceptions;
import com.koob.domaine.port.entrant.GererOrganisation;
import com.koob.domaine.port.entrant.AnnoterArticles;
import com.koob.domaine.port.entrant.SuivrePlanActions;
import com.koob.domaine.port.entrant.EvaluerMaturite;
import com.koob.domaine.port.entrant.ResoudreProblemes;
import com.koob.domaine.modele.probleme.SuiviA3;
import com.koob.domaine.modele.maturite.ResultatMaturite;
import com.koob.domaine.port.entrant.GererScenarios;
import com.koob.domaine.port.entrant.PiloterDecisions;
import com.koob.domaine.port.entrant.SuivreAccompagnement;
import com.koob.domaine.port.entrant.SuivreHistorique;
import com.koob.domaine.modele.decision.Decision;
import com.koob.domaine.modele.note.NoteArticle;
import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.modele.scenario.Scenario;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

@RestController
@RequestMapping("/api/imports")
public class ImportControleur {

    static final String MAPPING_EXEMPLE = "sap-mb51";
    private static final String EXEMPLE_ARTICLES = "exemples/sap/articles.csv";
    private static final String EXEMPLE_MOUVEMENTS = "exemples/sap/mouvements-mb51.csv";
    private static final String EXEMPLE_RECEPTIONS = "exemples/sap/receptions-achats.csv";
    private static final String EXEMPLE_COMMANDES = "exemples/sap/commandes-ouvertes.csv";
    private static final String EXEMPLE_AFFECTATIONS = "exemples/sap/affectations.csv";
    private static final String EXEMPLE_POSTES = "exemples/sap/postes.csv";

    private final ImporterExtraction importerExtraction;
    private final ImporterReceptions importerReceptions;
    private final ImporterCommandesOuvertes importerCommandes;
    private final GererOrganisation organisation;
    private final GererScenarios scenarios;
    private final PiloterDecisions decisions;
    private final SuivreHistorique historique;
    private final AnnoterArticles notes;
    private final SuivrePlanActions actions;
    private final EvaluerMaturite maturite;
    private final ResoudreProblemes problemes;
    private final SuivreAccompagnement accompagnement;

    public ImportControleur(ImporterExtraction importerExtraction, ImporterReceptions importerReceptions,
                            ImporterCommandesOuvertes importerCommandes, GererOrganisation organisation,
                            GererScenarios scenarios, PiloterDecisions decisions, SuivreHistorique historique,
                            AnnoterArticles notes, SuivrePlanActions actions,
                            EvaluerMaturite maturite, ResoudreProblemes problemes,
                            SuivreAccompagnement accompagnement) {
        this.historique = historique;
        this.accompagnement = accompagnement;
        this.notes = notes;
        this.actions = actions;
        this.maturite = maturite;
        this.problemes = problemes;
        this.scenarios = scenarios;
        this.decisions = decisions;
        this.organisation = organisation;
        this.importerCommandes = importerCommandes;
        this.importerReceptions = importerReceptions;
        this.importerExtraction = importerExtraction;
    }

    /** Import d'une extraction quelconque : fichier articles + fichier mouvements, traduits par le mapping choisi. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResumeImport importer(@RequestParam("mapping") String idMapping,
                                 @RequestPart("articles") MultipartFile articles,
                                 @RequestPart("mouvements") MultipartFile mouvements) throws IOException {
        ResumeImport resume;
        try (InputStream a = articles.getInputStream(); InputStream m = mouvements.getInputStream()) {
            resume = importerExtraction.importer(idMapping, List.of(
                    new FichierExtraction(NatureFichier.ARTICLES, articles.getOriginalFilename(), a),
                    new FichierExtraction(NatureFichier.MOUVEMENTS, mouvements.getOriginalFilename(), m)));
        }
        historique.photographier();
        return resume;
    }

    /** Charge le jeu SAP d'exemple fourni avec koob, pour découvrir l'outil sans extraction réelle. */
    public ResumeImport importerExemple() throws IOException {
        return importerExemple(null);
    }

    /**
     * Comme {@link #importerExemple()}, avec le vocabulaire d'un secteur (mecanique, agroalimentaire, negoce, btp) :
     * désignations, familles, fournisseurs, postes et entreprise d'exemple changent, les mouvements restent les mêmes.
     */
    @PostMapping("/exemple")
    public ResumeImport importerExemple(@RequestParam(name = "secteur", required = false) String secteur)
            throws IOException {
        SecteurExemple s = SecteurExemple.depuis(secteur);
        HabillageExemple habillage = s == SecteurExemple.MECANIQUE ? null
                : HabillageExemple.pour(s, lire(EXEMPLE_ARTICLES, HabillageExemple.ARTICLES));
        ResumeImport resume;
        try (InputStream a = ouvrir(habillage, EXEMPLE_ARTICLES, HabillageExemple.ARTICLES);
             InputStream m = ouvrir(habillage, EXEMPLE_MOUVEMENTS, HabillageExemple.MOUVEMENTS)) {
            resume = importerExtraction.importer(MAPPING_EXEMPLE, List.of(
                    new FichierExtraction(NatureFichier.ARTICLES, "articles.csv", a),
                    new FichierExtraction(NatureFichier.MOUVEMENTS, "mouvements-mb51.csv", m)));
        }
        // Réceptions de commandes d'achat de l'exemple : délais réels et ponctualité des fournisseurs
        try (InputStream r = ouvrir(habillage, EXEMPLE_RECEPTIONS, HabillageExemple.RECEPTIONS)) {
            importerReceptions.importer(new FichierExtraction(NatureFichier.RECEPTIONS, "receptions-achats.csv", r), null);
        }
        // Commandes ouvertes de l'exemple : de quoi essayer l'assistant de rééchelonnement
        try (InputStream c = ouvrir(habillage, EXEMPLE_COMMANDES, HabillageExemple.COMMANDES)) {
            importerCommandes.importerCommandes(
                    new FichierExtraction(NatureFichier.COMMANDES_OUVERTES, "commandes-ouvertes.csv", c), null);
        }
        // Organisation de l'exemple : trois approvisionneurs, six postes de travail
        try (InputStream p = ouvrir(habillage, EXEMPLE_POSTES, HabillageExemple.POSTES);
             InputStream f = ouvrir(habillage, EXEMPLE_AFFECTATIONS, HabillageExemple.AFFECTATIONS)) {
            organisation.importerPostes(new FichierExtraction(NatureFichier.ORGANISATION, "postes.csv", p));
            organisation.importerAffectations(new FichierExtraction(NatureFichier.ORGANISATION, "affectations.csv", f));
        }
        historique.photographier();
        // Quelques actions d'exemple, si le plan est vide : les rituels de la démonstration ont un plan à suivre
        actions.amorcerExemple(s);
        // Deux auto-évaluations d'exemple, à six mois d'écart : un résultat de maturité et son évolution
        maturite.amorcerExemple(s);
        // Une résolution de problème A3 d'exemple, en cours : ses contre-mesures sont au plan d'actions
        problemes.amorcerExemple(s);
        // Un accompagnement d'exemple engagé trois mois plus tôt : objectifs, trajectoire et compte rendu à montrer
        accompagnement.amorcerExemple(s);
        return resume;
    }

    private static InputStream ouvrir(HabillageExemple habillage, String chemin, String fichier) throws IOException {
        InputStream source = new ClassPathResource(chemin).getInputStream();
        if (habillage == null) {
            return source;
        }
        try (source) {
            return habillage.habiller(fichier, source);
        }
    }

    private static String lire(String chemin, String fichier) throws IOException {
        try (InputStream in = new ClassPathResource(chemin).getInputStream()) {
            return new String(in.readAllBytes(), HabillageExemple.encodage(fichier));
        }
    }

    /**
     * Remet la démonstration à zéro, entre deux rendez-vous : supprime les scénarios, les décisions, les notes, le plan
     * d'actions, les fiches A3, l'accompagnement et les auto-évaluations, puis recharge l'exemple (articles, mouvements, réceptions, commandes ouvertes,
     * organisation) avec un historique neuf. Les mappings sont gardés.
     */
    public ResumeImport reinitialiserDemonstration() throws IOException {
        return reinitialiserDemonstration(null);
    }

    /** Comme {@link #reinitialiserDemonstration()}, en rechargeant l'exemple d'un secteur. */
    @PostMapping("/exemple/reinitialiser")
    public ResumeImport reinitialiserDemonstration(@RequestParam(name = "secteur", required = false) String secteur)
            throws IOException {
        // Un secteur inconnu est refusé avant toute suppression : l'espace ne reste jamais vide.
        SecteurExemple.depuis(secteur);
        for (Decision decision : decisions.lister()) {
            decisions.supprimer(decision.id());
        }
        for (Scenario scenario : scenarios.lister()) {
            scenarios.supprimer(scenario.id());
        }
        for (NoteArticle note : notes.lister()) {
            notes.supprimer(note.id());
        }
        accompagnement.terminer();
        for (SuiviA3 a3 : problemes.lister()) {
            problemes.supprimer(a3.fiche().id());
        }
        for (ActionPlan action : actions.lister()) {
            actions.supprimer(action.id());
        }
        for (ResultatMaturite r : maturite.lister()) {
            maturite.supprimer(r.evaluation().id());
        }
        historique.effacer();
        return importerExemple(secteur);
    }
}
