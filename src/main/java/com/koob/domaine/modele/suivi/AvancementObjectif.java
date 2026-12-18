package com.koob.domaine.modele.suivi;

/**
 * Un objectif de l'accompagnement à la date des dernières données.
 *
 * @param avancement part du chemin parcouru de la référence à la cible (0 au départ, 1 à la cible, négatif si
 *                   l'indicateur s'est dégradé) ; nul s'il n'est pas mesurable
 * @param attendu    part de la durée de l'accompagnement écoulée à la date des données, entre 0 et 1
 */
public record AvancementObjectif(IndicateurSuivi indicateur, Double reference, Double actuel, Double cible,
                                 Double avancement, double attendu, StatutObjectif statut) {
}
