package com.koob.domaine.service;

import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.analyse.AnalyseArticle;
import com.koob.domaine.modele.reseau.Dimensionnement;
import com.koob.domaine.modele.scenario.EvaluationScenario;
import com.koob.domaine.modele.scenario.Scenario;
import com.koob.domaine.port.entrant.GererScenarios;
import com.koob.domaine.port.sortant.DepotScenarios;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Enregistre les scénarios et les évalue sur les données actuellement chargées : réglages d'analyse, et pour
 * le schéma directeur volumes projetés, sites regroupés, surfaces et coûts chiffrés par l'utilisateur.
 */
public final class ServiceScenarios implements GererScenarios {

    private final DepotScenarios depot;
    private final ServiceAnalyse analyse;
    private final Clock horloge;

    public ServiceScenarios(DepotScenarios depot, ServiceAnalyse analyse, Clock horloge) {
        this.depot = depot;
        this.analyse = analyse;
        this.horloge = horloge;
    }

    @Override
    public List<Scenario> lister() {
        return depot.lister().stream()
                .sorted(Comparator.comparing(Scenario::modifieLe, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Override
    public Scenario obtenir(String id) {
        return depot.obtenir(Identifiants.exiger(id, "scénario"))
                .orElseThrow(() -> new IllegalArgumentException("Scénario introuvable : " + id));
    }

    @Override
    public Scenario enregistrer(Scenario scenario) {
        Instant maintenant = horloge.instant();
        String id = scenario.id() != null ? scenario.id() : Identifiants.nouveau(scenario.libelle(), maintenant);
        Instant creation = depot.obtenir(id).map(Scenario::creeLe).orElse(maintenant);
        Scenario enregistre = scenario.enregistre(id, creation, maintenant);
        depot.enregistrer(enregistre);
        return enregistre;
    }

    @Override
    public void supprimer(String id) {
        depot.supprimer(Identifiants.exiger(id, "scénario"));
    }

    @Override
    public EvaluationScenario evaluer(Scenario s) {
        VueScenario vue = new VueScenario(s.projection(), s.reseau());
        ServiceAnalyse.Calcul calcul = analyse.calculer(s.parametres(), vue);
        Dimensionnement surfaces = Dimensionneur.dimensionner(calcul, s.surfaces());
        double consommation = 0, service = 0;
        for (AnalyseArticle a : calcul.resultat().articles()) {
            consommation += a.valeurConsommationAnnuelle();
            service += a.tauxService() * a.valeurConsommationAnnuelle();
        }
        double coutSurface = surfaces.total().surfaceCible() * s.surfaces().coutM2An();
        var synthese = calcul.resultat().synthese();
        double total = synthese.coutTotalCible() + coutSurface + s.couts().transportAnnuel() + s.couts().autresCoutsAnnuels();
        int nbSites = (int) calcul.historiques().stream().map(h -> h.article.site()).distinct().count();
        return new EvaluationScenario(s.id(), s.libelle(), nbSites, vue.facteurVolume(), synthese, surfaces,
                consommation > 0 ? service / consommation : 0, coutSurface, s.couts().transportAnnuel(),
                s.couts().autresCoutsAnnuels(), total, s.couts().investissement());
    }

    @Override
    public List<EvaluationScenario> comparer(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("Choisissez au moins un scénario à comparer");
        }
        return ids.stream().map(this::obtenir).map(this::evaluer).toList();
    }
}
