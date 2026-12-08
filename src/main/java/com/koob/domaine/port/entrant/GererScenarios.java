package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.scenario.EvaluationScenario;
import com.koob.domaine.modele.scenario.Scenario;

import java.util.List;

/** Cas d'usage : enregistrer des jeux d'hypothèses et les comparer sur les mêmes données. */
public interface GererScenarios {

    /** Du plus récemment modifié au plus ancien. */
    List<Scenario> lister();

    Scenario obtenir(String id);

    /** Crée le scénario (identifiant nul) ou le remplace ; renvoie la version enregistrée. */
    Scenario enregistrer(Scenario scenario);

    void supprimer(String id);

    /** Calcule un scénario, enregistré ou non. */
    EvaluationScenario evaluer(Scenario scenario);

    /** Évalue plusieurs scénarios enregistrés, dans l'ordre donné : le premier sert de référence. */
    List<EvaluationScenario> comparer(List<String> ids);
}
