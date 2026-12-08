package com.koob.domaine.modele.acces;

import java.time.Duration;

/**
 * Réglages de la version hébergée.
 *
 * @param actif          faux sur le poste de l'utilisateur : un seul espace, sans clé ni code
 * @param jetonAdmin     secret de l'administrateur (variable d'environnement) ; vide = administration désactivée
 * @param demoLibre      un visiteur sans code peut ouvrir un espace limité à l'exemple fourni
 * @param dureeDemo      durée de vie d'un espace de démonstration
 * @param inactiviteMax  un espace inutilisé depuis plus longtemps est supprimé
 * @param espacesMax     espaces simultanés sur le serveur, tous codes confondus
 */
public record ReglesHebergement(boolean actif, String jetonAdmin, boolean demoLibre, Duration dureeDemo,
                                Duration inactiviteMax, int espacesMax) {

    public static final ReglesHebergement LOCAL =
            new ReglesHebergement(false, "", false, Duration.ofDays(1), Duration.ofDays(30), 0);

    public boolean adminActif() {
        return jetonAdmin != null && !jetonAdmin.isBlank();
    }
}
