package com.koob.domaine.modele.proposition;

/**
 * Une prestation de l'accompagnement proposé : des jours à un tarif journalier, un forfait mensuel sur quelques mois,
 * ou les deux.
 */
public record LigneOffre(String libelle, double jours, double tarifJour, double forfaitMensuel, int mois) {

    public static final int LONGUEUR_LIBELLE_MAX = 200;
    static final double JOURS_MAX = 365;
    static final double MONTANT_MAX = 1_000_000;
    static final int MOIS_MAX = 60;

    public LigneOffre {
        libelle = libelle == null ? "" : libelle.strip();
        if (libelle.isEmpty()) {
            throw new IllegalArgumentException("Chaque prestation a un libellé");
        }
        if (libelle.length() > LONGUEUR_LIBELLE_MAX) {
            throw new IllegalArgumentException("Libellé trop long (" + LONGUEUR_LIBELLE_MAX + " caractères au plus)");
        }
        borner(jours, JOURS_MAX, "Jours");
        borner(tarifJour, MONTANT_MAX, "Tarif journalier");
        borner(forfaitMensuel, MONTANT_MAX, "Forfait mensuel");
        if (mois < 0 || mois > MOIS_MAX) {
            throw new IllegalArgumentException("Durée du forfait hors bornes : " + mois + " mois (0 à " + MOIS_MAX + ")");
        }
    }

    private static void borner(double valeur, double max, String quoi) {
        if (!(valeur >= 0 && valeur <= max)) {
            throw new IllegalArgumentException(quoi + " hors bornes : " + valeur + " (0 à " + (long) max + ")");
        }
    }

    /** Ce qui se paie au lancement : jours × tarif journalier. */
    public double coutPonctuel() {
        return jours * tarifJour;
    }

    /** Coût complet : jours × tarif journalier + forfait mensuel × mois. */
    public double cout() {
        return coutPonctuel() + forfaitMensuel * mois;
    }
}
