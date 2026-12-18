package com.koob.domaine.port.sortant;

import java.util.List;
import java.util.Optional;

import com.koob.domaine.modele.probleme.FicheA3;

/** Conservation des fiches de résolution de problème (A3). */
public interface DepotFichesA3 {

    List<FicheA3> lister();

    Optional<FicheA3> obtenir(String id);

    void enregistrer(FicheA3 fiche);

    void supprimer(String id);
}
