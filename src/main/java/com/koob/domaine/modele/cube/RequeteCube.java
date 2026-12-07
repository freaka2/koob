package com.koob.domaine.modele.cube;

import com.koob.domaine.modele.TypeMouvement;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Interrogation du cube des mouvements.
 *
 * @param dimensions axes de regroupement, dans l'ordre d'affichage ; vide = total général
 * @param types      types de mouvement retenus ; vide = tous
 * @param du         première date incluse, facultative
 * @param au         dernière date incluse, facultative
 * @param sousTotaux ajoute les sous-totaux hiérarchiques (dans l'ordre des dimensions) et le total général
 */
public record RequeteCube(List<Dimension> dimensions, Set<TypeMouvement> types, LocalDate du, LocalDate au,
                          boolean sousTotaux) {

    public RequeteCube {
        dimensions = dimensions == null ? List.of() : List.copyOf(dimensions);
        types = types == null ? Set.of() : Set.copyOf(types);
        if (new HashSet<>(dimensions).size() != dimensions.size()) {
            throw new IllegalArgumentException("Une dimension ne peut apparaître qu'une fois : " + dimensions);
        }
        if (du != null && au != null && du.isAfter(au)) {
            throw new IllegalArgumentException("La date de début (" + du + ") est après la date de fin (" + au + ")");
        }
    }

    public static RequeteCube par(Dimension... dimensions) {
        return new RequeteCube(List.of(dimensions), Set.of(), null, null, false);
    }
}
