package com.koob.domaine.modele.cube;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Une ligne du résultat.
 *
 * @param coordonnees valeur de chaque dimension ; {@code null} signifie « toutes valeurs » (ligne de sous-total)
 * @param quantite    somme des quantités signées (entrées positives, sorties négatives)
 * @param valeur      somme des quantités valorisées au prix unitaire de l'article
 */
public record CelluleCube(Map<Dimension, String> coordonnees, BigDecimal quantite, BigDecimal valeur,
                          long nbMouvements) {

    public CelluleCube {
        coordonnees = Collections.unmodifiableMap(new LinkedHashMap<>(coordonnees));
    }

    public boolean estSousTotal() {
        return coordonnees.containsValue(null);
    }
}
