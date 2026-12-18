package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.plan.ActionPlan;
import com.koob.domaine.modele.plan.BilanActions;
import com.koob.domaine.modele.plan.SaisieAction;
import com.koob.domaine.modele.plan.StatutAction;

import java.util.List;

/** Cas d'usage : tenir le plan d'actions partagé par les rituels quotidiens, hebdomadaires et mensuels. */
public interface SuivrePlanActions {

    /** Les actions ouvertes d'abord, de l'échéance la plus proche à la plus lointaine, puis les actions closes. */
    List<ActionPlan> lister();

    ActionPlan ajouter(SaisieAction saisie);

    /** @throws IllegalArgumentException si l'action n'existe pas */
    ActionPlan modifier(String id, SaisieAction saisie);

    /** @throws IllegalArgumentException si l'action n'existe pas */
    ActionPlan changerStatut(String id, StatutAction statut);

    void supprimer(String id);

    /** Ouvertes, en retard, à échéance dans la semaine, tenue des échéances, charge par responsable. */
    BilanActions bilan();

    /**
     * Pose quelques actions d'exemple, datées autour d'aujourd'hui, si le plan est vide : les rituels de la
     * démonstration ont ainsi un plan à suivre.
     *
     * @return nombre d'actions posées
     */
    default int amorcerExemple() {
        return amorcerExemple(com.koob.domaine.modele.exemple.SecteurExemple.MECANIQUE);
    }

    /** Comme {@link #amorcerExemple()}, avec le vocabulaire du secteur de l'exemple chargé. */
    int amorcerExemple(com.koob.domaine.modele.exemple.SecteurExemple secteur);
}
