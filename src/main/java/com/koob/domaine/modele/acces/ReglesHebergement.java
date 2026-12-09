package com.koob.domaine.modele.acces;

import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Réglages de la version hébergée.
 *
 * @param actif          faux sur le poste de l'utilisateur : un seul espace, sans clé ni code
 * @param jetonAdmin     secret de l'administrateur (variable d'environnement) ; vide = administration désactivée
 * @param demoLibre      un visiteur sans code peut ouvrir un espace limité à l'exemple fourni
 * @param dureeDemo      durée de vie d'un espace de démonstration
 * @param inactiviteMax  un espace inutilisé depuis plus longtemps est supprimé
 * @param espacesMax     espaces simultanés sur le serveur, tous codes confondus
 * @param contact        où demander un code d'essai : adresse e-mail ou adresse https d'un formulaire ;
 *                       vide = pas de bouton « Demander un code d'essai »
 */
public record ReglesHebergement(boolean actif, String jetonAdmin, boolean demoLibre, Duration dureeDemo,
                                Duration inactiviteMax, int espacesMax, String contact) {

    private static final Pattern EMAIL = Pattern.compile("[^\\s@<>\"'?&#/]+@[^\\s@<>\"'?&#/]+\\.[^\\s@<>\"'?&#/.]+");
    private static final Pattern URL = Pattern.compile("https://[^\\s<>\"'`]+");

    public static final ReglesHebergement LOCAL =
            new ReglesHebergement(false, "", false, Duration.ofDays(1), Duration.ofDays(30), 0, "");

    public ReglesHebergement {
        contact = contact == null ? "" : contact.strip();
        if (!contact.isEmpty() && !EMAIL.matcher(contact).matches() && !URL.matcher(contact).matches()) {
            throw new IllegalArgumentException("Contact invalide : une adresse e-mail (contact@exemple.fr) ou une "
                    + "adresse https (https://exemple.fr/contact) est attendue, pas « " + contact + " »");
        }
    }

    public ReglesHebergement(boolean actif, String jetonAdmin, boolean demoLibre, Duration dureeDemo,
                             Duration inactiviteMax, int espacesMax) {
        this(actif, jetonAdmin, demoLibre, dureeDemo, inactiviteMax, espacesMax, "");
    }

    public boolean adminActif() {
        return jetonAdmin != null && !jetonAdmin.isBlank();
    }
}
