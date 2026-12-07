package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.mapping.Mapping;

import java.util.List;
import java.util.Optional;

/** Conservation des mappings : prédéfinis (livrés avec koob) et définis par l'utilisateur. */
public interface DepotMappings {

    /** Prédéfinis d'abord, puis ceux de l'utilisateur, chacun trié par libellé. */
    List<Mapping> lister();

    Optional<Mapping> obtenir(String id);

    void enregistrer(Mapping mapping);

    void supprimer(String id);
}
