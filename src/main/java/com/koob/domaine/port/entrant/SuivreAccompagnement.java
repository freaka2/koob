package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.exemple.SecteurExemple;
import com.koob.domaine.modele.suivi.SaisieCompteRendu;
import com.koob.domaine.modele.suivi.SaisieEngagement;
import com.koob.domaine.modele.suivi.SuiviAccompagnement;

/**
 * Suivi mensuel d'un accompagnement : engagement chiffré au départ, trajectoire mesurée à chaque import, compte rendu
 * de chaque revue mensuelle.
 */
public interface SuivreAccompagnement {

    /** Le tableau de bord de l'accompagnement, ou le dernier relevé s'il n'y en a pas encore. */
    SuiviAccompagnement suivre();

    /** Pose ou modifie l'engagement ; les comptes rendus sont gardés. */
    SuiviAccompagnement engager(SaisieEngagement saisie);

    /** Met fin à l'accompagnement. */
    void terminer();

    /**
     * Enregistre le compte rendu d'un mois (« aaaa-mm »), en remplaçant celui qui existait.
     *
     * @throws IllegalArgumentException sans accompagnement engagé, ou pour un mois mal écrit
     */
    SuiviAccompagnement rendreCompte(String mois, SaisieCompteRendu saisie);

    /** Supprime le compte rendu d'un mois. */
    SuiviAccompagnement supprimerCompteRendu(String mois);

    /**
     * Accompagnement d'exemple pour la démonstration, s'il n'y en a pas : engagé trois mois avant les données, avec
     * une référence de départ plus chargée que les données et le compte rendu du mois précédent.
     */
    void amorcerExemple(SecteurExemple secteur);
}
