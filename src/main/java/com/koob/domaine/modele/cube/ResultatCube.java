package com.koob.domaine.modele.cube;

import java.util.List;
import java.util.Map;

/**
 * Cellules d'une interrogation du cube.
 *
 * @param libellesArticles désignation de chaque code article présent dans les cellules (vide si l'article n'est pas
 *                         une dimension demandée) : l'écran affiche « code · désignation »
 */
public record ResultatCube(List<Dimension> dimensions, List<CelluleCube> cellules,
                           Map<String, String> libellesArticles) {

    public ResultatCube {
        dimensions = List.copyOf(dimensions);
        cellules = List.copyOf(cellules);
        libellesArticles = libellesArticles == null ? Map.of() : Map.copyOf(libellesArticles);
    }

    public ResultatCube(List<Dimension> dimensions, List<CelluleCube> cellules) {
        this(dimensions, cellules, Map.of());
    }
}
