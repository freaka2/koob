package com.koob.domaine.port.entrant;

import java.util.List;

import com.koob.domaine.modele.exemple.SecteurExemple;
import com.koob.domaine.modele.plan.SaisieAction;
import com.koob.domaine.modele.probleme.SaisieA3;
import com.koob.domaine.modele.probleme.SuiviA3;

/**
 * Cas d'usage : résoudre un problème au format A3 (contexte, situation, objectif, 5 pourquoi, contre-mesures,
 * vérification, standardisation), en suivant ses contre-mesures dans le plan d'actions.
 */
public interface ResoudreProblemes {

    /** Les fiches encore ouvertes d'abord, de la phase la moins avancée à la plus avancée, puis les fiches closes. */
    List<SuiviA3> lister();

    /** @throws IllegalArgumentException si la fiche n'existe pas */
    SuiviA3 obtenir(String id);

    SuiviA3 creer(SaisieA3 saisie);

    /** @throws IllegalArgumentException si la fiche n'existe pas */
    SuiviA3 modifier(String id, SaisieA3 saisie);

    /** Supprime la fiche ; ses contre-mesures restent dans le plan d'actions. */
    void supprimer(String id);

    /**
     * Ajoute une contre-mesure : une action du plan, rattachée à la fiche. Après un verdict « non efficace », elle
     * ouvre un nouveau tour de la roue : le verdict est effacé.
     *
     * @throws IllegalArgumentException si la fiche n'existe pas ou si l'action est invalide
     */
    SuiviA3 ajouterContreMesure(String id, SaisieAction action);

    /** Retire une contre-mesure de la fiche ; l'action reste dans le plan d'actions. */
    SuiviA3 detacherContreMesure(String id, String idAction);

    /**
     * Pose une fiche d'exemple, en cours de résolution, s'il n'y en a aucune.
     *
     * @return nombre de fiches posées
     */
    default int amorcerExemple() {
        return amorcerExemple(SecteurExemple.MECANIQUE);
    }

    /** Comme {@link #amorcerExemple()}, avec le vocabulaire du secteur de l'exemple chargé. */
    int amorcerExemple(SecteurExemple secteur);
}
