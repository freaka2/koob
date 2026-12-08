package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.scenario.Scenario;

import java.util.List;
import java.util.Optional;

/** Conservation des scénarios. */
public interface DepotScenarios {

    List<Scenario> lister();

    Optional<Scenario> obtenir(String id);

    void enregistrer(Scenario scenario);

    void supprimer(String id);
}
