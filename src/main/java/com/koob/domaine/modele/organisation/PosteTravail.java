package com.koob.domaine.modele.organisation;


/**
 * Poste de travail approvisionné en bord de ligne. Tous les paramètres sont facultatifs : koob s'adapte
 * à ce que l'atelier sait dire de lui-même.
 *
 * @param emplacements       contenants que le bord de ligne peut accueillir ; nul = pas de limite connue
 * @param frequenceHeures    intervalle entre deux tournées d'approvisionnement, en heures (défaut 4 h)
 * @param heuresJour         heures d'ouverture par jour ouvré (défaut 8 h, 16 h en deux équipes...)
 * @param capaciteJour       ce que le poste peut produire par jour (pièces, OF, heures : même unité que charge et encours)
 * @param chargeJour         ce qu'on lui demande de produire par jour
 * @param encours            travail en attente devant le poste, dans la même unité
 */
public record PosteTravail(String code, String libelle, Integer emplacements, Double frequenceHeures,
                           Double heuresJour, Double capaciteJour, Double chargeJour, Double encours) {

    public static final double FREQUENCE_DEFAUT = 4;
    public static final double HEURES_DEFAUT = 8;

    public PosteTravail {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Code du poste obligatoire");
        }
        if (libelle == null || libelle.isBlank()) {
            libelle = code;
        }
        if (emplacements != null && emplacements < 0) {
            throw new IllegalArgumentException("Nombre d'emplacements négatif pour le poste " + code);
        }
        positif(frequenceHeures, "fréquence de réappro", code);
        positif(heuresJour, "heures d'ouverture", code);
        positif(capaciteJour, "capacité", code);
        if ((chargeJour != null && chargeJour < 0) || (encours != null && encours < 0)) {
            throw new IllegalArgumentException("Charge ou encours négatif pour le poste " + code);
        }
    }

    private static void positif(Double valeur, String nom, String code) {
        if (valeur != null && valeur <= 0) {
            throw new IllegalArgumentException("Valeur nulle ou négative (" + nom + ") pour le poste " + code);
        }
    }

    public double frequence() {
        return frequenceHeures == null ? FREQUENCE_DEFAUT : frequenceHeures;
    }

    public double heures() {
        return heuresJour == null ? HEURES_DEFAUT : heuresJour;
    }

    public static PosteTravail simple(String code) {
        return new PosteTravail(code, code, null, null, null, null, null, null);
    }
}
