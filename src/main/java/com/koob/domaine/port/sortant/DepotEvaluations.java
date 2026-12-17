package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.maturite.EvaluationMaturite;

import java.util.List;
import java.util.Optional;

/** Conservation des auto-évaluations de maturité. */
public interface DepotEvaluations {

    List<EvaluationMaturite> lister();

    Optional<EvaluationMaturite> obtenir(String id);

    void enregistrer(EvaluationMaturite evaluation);

    void supprimer(String id);
}
