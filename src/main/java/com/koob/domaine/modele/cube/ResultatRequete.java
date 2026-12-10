package com.koob.domaine.modele.cube;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Résultat d'une requête SQL libre, en lecture seule.
 *
 * @param lignes  valeurs ligne par ligne, dans l'ordre des colonnes (nombres, textes, dates en AAAA-MM-JJ, null)
 * @param tronque vrai si la requête rendait plus de lignes que la limite
 */
public record ResultatRequete(List<String> colonnes, List<List<Object>> lignes, boolean tronque, long dureeMs) {

    public ResultatRequete {
        colonnes = List.copyOf(colonnes);
        // Les valeurs peuvent être nulles : copie sans List.copyOf, qui les refuse.
        lignes = lignes.stream().map(l -> Collections.unmodifiableList(new ArrayList<>(l))).toList();
    }
}
