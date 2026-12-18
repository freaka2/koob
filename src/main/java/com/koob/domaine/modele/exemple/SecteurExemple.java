package com.koob.domaine.modele.exemple;

import java.util.Locale;

/**
 * Secteur dont l'exemple de démonstration prend le vocabulaire : un dirigeant se projette mieux dans des références et
 * des problèmes qui ressemblent à son métier. Les mouvements, donc les constats, restent ceux de l'exemple de base.
 *
 * @param libelle    nom du secteur, tel qu'il est proposé à l'écran
 * @param achat      ce dont le fournisseur est en retard, dans les actions d'exemple
 * @param lieu       complément du tableau d'indicateurs, dans les actions d'exemple (« de l'atelier »)
 */
public enum SecteurExemple {

    MECANIQUE("Mécanique de précision", "roulements", "de l'atelier"),
    AGROALIMENTAIRE("Agroalimentaire, plats cuisinés", "barquettes", "de la ligne de conditionnement"),
    NEGOCE("Négoce de matériel électrique et de chauffage", "disjoncteurs", "de l'entrepôt"),
    BTP("Bâtiment, gros et second œuvre", "aciers à béton", "du dépôt");

    private final String libelle;
    private final String achat;
    private final String lieu;

    SecteurExemple(String libelle, String achat, String lieu) {
        this.libelle = libelle;
        this.achat = achat;
        this.lieu = lieu;
    }

    public String libelle() {
        return libelle;
    }

    public String achat() {
        return achat;
    }

    public String lieu() {
        return lieu;
    }

    /** Nom de l'entreprise des auto-évaluations d'exemple. */
    public String entreprise() {
        return "Exemple · " + libelle;
    }

    /**
     * @param code nom du secteur, sans tenir compte de la casse ; nul ou vide = mécanique, l'exemple historique
     * @throws IllegalArgumentException pour un secteur inconnu
     */
    public static SecteurExemple depuis(String code) {
        if (code == null || code.isBlank()) {
            return MECANIQUE;
        }
        String c = code.strip().toUpperCase(Locale.ROOT);
        for (SecteurExemple s : values()) {
            if (s.name().equals(c)) {
                return s;
            }
        }
        throw new IllegalArgumentException("Secteur d'exemple inconnu : " + code.strip()
                + " (mecanique, agroalimentaire, negoce ou btp)");
    }
}
