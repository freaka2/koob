package com.koob.domaine.modele.cube;

import java.util.List;

/**
 * Une page des mouvements qui composent une case du cube, du plus récent au plus ancien.
 *
 * @param total nombre de mouvements de la case, toutes pages confondues
 */
public record PageMouvements(long total, int debut, List<LigneMouvement> lignes) {

    public PageMouvements {
        lignes = List.copyOf(lignes);
    }
}
