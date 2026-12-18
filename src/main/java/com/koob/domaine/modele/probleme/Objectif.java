package com.koob.domaine.modele.probleme;

import java.time.LocalDate;

/**
 * Objectif mesurable du problème à résoudre : l'indicateur suivi, sa valeur au départ, la cible et la date visée.
 * Les valeurs sont libres (« 12 ruptures par mois », « 45 j ») : un A3 se remplit en réunion, pas dans un tableur.
 *
 * @param indicateur ce qu'on mesure, par exemple « ruptures par mois »
 * @param actuel     valeur constatée au départ
 * @param cible      valeur à atteindre
 * @param echeance   date à laquelle la cible doit être atteinte ; facultative
 */
public record Objectif(String indicateur, String actuel, String cible, LocalDate echeance) {

    public static final int LONGUEUR_INDICATEUR_MAX = 120;
    public static final int LONGUEUR_VALEUR_MAX = 60;
    public static final Objectif VIDE = new Objectif("", "", "", null);

    public Objectif {
        indicateur = FicheA3.texte(indicateur, LONGUEUR_INDICATEUR_MAX, "Indicateur");
        actuel = FicheA3.texte(actuel, LONGUEUR_VALEUR_MAX, "Valeur actuelle");
        cible = FicheA3.texte(cible, LONGUEUR_VALEUR_MAX, "Cible");
    }

    /** Vrai si l'objectif dit ce qu'on mesure et où l'on veut arriver. */
    public boolean mesurable() {
        return !indicateur.isEmpty() && !cible.isEmpty();
    }
}
