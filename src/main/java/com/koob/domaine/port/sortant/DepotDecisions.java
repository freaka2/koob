package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.decision.Decision;

import java.util.List;
import java.util.Optional;

/** Conservation du journal des décisions. */
public interface DepotDecisions {

    List<Decision> lister();

    Optional<Decision> obtenir(String id);

    void enregistrer(Decision decision);

    void supprimer(String id);
}
