package com.koob.domaine.modele.cube;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.TypeMouvement;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Interrogation du cube des mouvements.
 *
 * @param dimensions  axes de regroupement, dans l'ordre d'affichage ; vide = total général
 * @param types       types de mouvement retenus ; vide = tous
 * @param du          première date incluse, facultative
 * @param au          dernière date incluse, facultative
 * @param sousTotaux  ajoute les sous-totaux hiérarchiques (dans l'ordre des dimensions) et le total général
 * @param filtres     ne garde que ces valeurs de l'axe (valeurs telles que le cube les affiche)
 * @param exclusions  écarte ces valeurs de l'axe
 * @param classements valeur des axes issus de l'analyse pour chaque article ; renseigné par le domaine, jamais par
 *                    l'appelant. Un article absent n'a pas de classe (« (non classé) »)
 */
public record RequeteCube(List<Dimension> dimensions, Set<TypeMouvement> types, LocalDate du, LocalDate au,
                          boolean sousTotaux, Map<Dimension, Set<String>> filtres,
                          Map<Dimension, Set<String>> exclusions,
                          Map<CleArticle, Map<Dimension, String>> classements) {

    /** Valeur des axes issus de l'analyse pour un article sans classe. */
    public static final String NON_CLASSE = "(non classé)";

    public RequeteCube {
        dimensions = dimensions == null ? List.of() : List.copyOf(dimensions);
        types = types == null ? Set.of() : Set.copyOf(types);
        filtres = copie(filtres);
        exclusions = copie(exclusions);
        classements = classements == null ? Map.of() : Map.copyOf(classements);
        if (new HashSet<>(dimensions).size() != dimensions.size()) {
            throw new IllegalArgumentException("Une dimension ne peut apparaître qu'une fois : " + dimensions);
        }
        if (du != null && au != null && du.isAfter(au)) {
            throw new IllegalArgumentException("La date de début (" + du + ") est après la date de fin (" + au + ")");
        }
    }

    public RequeteCube(List<Dimension> dimensions, Set<TypeMouvement> types, LocalDate du, LocalDate au,
                       boolean sousTotaux) {
        this(dimensions, types, du, au, sousTotaux, null, null, null);
    }

    private static Map<Dimension, Set<String>> copie(Map<Dimension, Set<String>> m) {
        Map<Dimension, Set<String>> r = new EnumMap<>(Dimension.class);
        if (m != null) {
            m.forEach((d, v) -> {
                if (d != null && v != null && !v.isEmpty()) {
                    r.put(d, Set.copyOf(v));
                }
            });
        }
        return Map.copyOf(r);
    }

    public static RequeteCube par(Dimension... dimensions) {
        return new RequeteCube(List.of(dimensions), Set.of(), null, null, false);
    }

    /** Vrai si un axe, un filtre ou une exclusion porte sur un axe issu de l'analyse. */
    public boolean utiliseLAnalyse() {
        return Stream.of(dimensions.stream(), filtres.keySet().stream(), exclusions.keySet().stream())
                .flatMap(s -> s).anyMatch(Dimension::issueDeLAnalyse);
    }

    public RequeteCube avecClassements(Map<CleArticle, Map<Dimension, String>> classements) {
        return new RequeteCube(dimensions, types, du, au, sousTotaux, filtres, exclusions, classements);
    }
}
