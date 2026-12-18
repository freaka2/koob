package com.koob.domaine.modele.suivi;

import java.util.List;

/**
 * Tableau de bord d'un accompagnement : objectifs et trajectoire mesurés sur l'historique des imports, comptes rendus.
 * Sans accompagnement engagé, seul le dernier relevé est donné, pour proposer une référence.
 *
 * @param moisEnCours    rang, dans l'accompagnement, du mois des dernières données (1 le premier mois), borné à sa
 *                       durée ; 0 avant le début
 * @param actuel         dernier relevé de l'historique (ou la référence s'il n'y a rien après elle) ; nul sans historique
 * @param serie          référence puis relevés de l'historique postérieurs, du plus ancien au plus récent
 */
public record SuiviAccompagnement(Engagement engagement, int moisEnCours, Releve actuel,
                                  List<AvancementObjectif> objectifs, List<Releve> serie,
                                  List<CompteRendu> comptesRendus) {

    public SuiviAccompagnement {
        objectifs = List.copyOf(objectifs);
        serie = List.copyOf(serie);
        comptesRendus = List.copyOf(comptesRendus);
    }
}
