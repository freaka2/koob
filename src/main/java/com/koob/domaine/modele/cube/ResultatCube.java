package com.koob.domaine.modele.cube;

import java.util.List;

public record ResultatCube(List<Dimension> dimensions, List<CelluleCube> cellules) {

    public ResultatCube {
        dimensions = List.copyOf(dimensions);
        cellules = List.copyOf(cellules);
    }
}
