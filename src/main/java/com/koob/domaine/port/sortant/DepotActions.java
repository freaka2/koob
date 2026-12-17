package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.plan.ActionPlan;

import java.util.List;
import java.util.Optional;

/** Conservation des actions du plan. */
public interface DepotActions {

    List<ActionPlan> lister();

    Optional<ActionPlan> obtenir(String id);

    void enregistrer(ActionPlan action);

    void supprimer(String id);
}
