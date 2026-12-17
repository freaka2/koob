package com.koob.domaine.modele.plan;

import java.time.LocalDate;
import java.util.List;

/**
 * Où en est le plan d'actions, tel qu'on le lit en ouverture de chaque rituel.
 *
 * @param jour               jour du bilan
 * @param nbOuvertes         actions à faire ou en cours
 * @param nbEnRetard         actions ouvertes dont l'échéance est passée
 * @param nbAEcheanceSemaine actions ouvertes dont l'échéance tombe dans les 7 jours qui viennent (aujourd'hui compris)
 * @param nbFaitesPeriode    actions faites dans les {@value #JOURS_PERIODE} derniers jours
 * @param tauxTenue          part des actions faites dans la période, avec une échéance, qui l'ont été à l'heure ;
 *                           nul s'il n'y en a aucune
 * @param responsables       charge de chaque responsable, le plus en retard d'abord
 */
public record BilanActions(LocalDate jour, int nbOuvertes, int nbEnRetard, int nbAEcheanceSemaine,
                           int nbFaitesPeriode, Double tauxTenue, List<Charge> responsables) {

    /** Période sur laquelle se mesure la tenue des échéances. */
    public static final int JOURS_PERIODE = 30;

    public BilanActions {
        responsables = List.copyOf(responsables);
    }

    /** Actions ouvertes d'un responsable ; « » pour celles que personne ne porte encore. */
    public record Charge(String responsable, int nbOuvertes, int nbEnRetard) {
    }
}
