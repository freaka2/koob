package com.koob.domaine.modele.suivi;

import java.util.Comparator;
import java.util.List;

/**
 * L'accompagnement d'une entreprise : son engagement et les comptes rendus des revues mensuelles, du plus récent au
 * plus ancien. Un espace koob suit une entreprise, donc un accompagnement au plus.
 */
public record Accompagnement(String id, Engagement engagement, List<CompteRendu> comptesRendus) {

    /** Identifiant du fichier : il n'y en a qu'un. */
    public static final String ID = "accompagnement";
    /** Trois ans de revues mensuelles, et un peu de marge. */
    public static final int NB_COMPTES_RENDUS_MAX = 60;

    public Accompagnement {
        if (!ID.equals(id)) {
            throw new IllegalArgumentException("Identifiant d'accompagnement inattendu");
        }
        if (engagement == null) {
            throw new IllegalArgumentException("Un accompagnement demande un engagement");
        }
        comptesRendus = comptesRendus == null ? List.of() : comptesRendus.stream()
                .sorted(Comparator.comparing(CompteRendu::mois, Comparator.reverseOrder())).toList();
        if (comptesRendus.size() > NB_COMPTES_RENDUS_MAX) {
            throw new IllegalArgumentException("Soixante comptes rendus au plus");
        }
        if (comptesRendus.stream().map(CompteRendu::mois).distinct().count() != comptesRendus.size()) {
            throw new IllegalArgumentException("Un seul compte rendu par mois");
        }
    }

    public Accompagnement(Engagement engagement, List<CompteRendu> comptesRendus) {
        this(ID, engagement, comptesRendus);
    }
}
