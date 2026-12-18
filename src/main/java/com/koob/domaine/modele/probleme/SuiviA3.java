package com.koob.domaine.modele.probleme;

import java.util.List;

import com.koob.domaine.modele.plan.ActionPlan;

/**
 * Une fiche A3 et son avancement, lus avec l'état actuel de ses contre-mesures dans le plan d'actions.
 *
 * @param contreMesures actions du plan encore présentes, dans l'ordre de la fiche
 * @param nbOuvertes    contre-mesures à faire ou en cours
 * @param nbEnRetard    contre-mesures ouvertes dont l'échéance est passée
 * @param aCompleter    rubriques à remplir avant de passer à la suite, dans l'ordre de la fiche
 */
public record SuiviA3(FicheA3 fiche, PhasePdca phase, List<ActionPlan> contreMesures, int nbOuvertes,
                      int nbEnRetard, List<String> aCompleter) {

    public SuiviA3 {
        contreMesures = List.copyOf(contreMesures);
        aCompleter = List.copyOf(aCompleter);
    }
}
