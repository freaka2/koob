package com.koob.domaine.modele.maturite;

/** Niveau de maturité, lu sur le score global (0 à 100). */
public enum NiveauMaturite {
    INITIAL("Initial", 0),
    REACTIF("Réactif", 20),
    STRUCTURE("Structuré", 40),
    PILOTE("Piloté", 60),
    EXEMPLAIRE("Exemplaire", 80);

    private final String libelle;
    private final double seuil;

    NiveauMaturite(String libelle, double seuil) {
        this.libelle = libelle;
        this.seuil = seuil;
    }

    public String libelle() {
        return libelle;
    }

    /** Score global à partir duquel ce niveau est atteint. */
    public double seuil() {
        return seuil;
    }

    /** Le plus haut niveau dont le seuil est atteint. */
    public static NiveauMaturite de(double score) {
        NiveauMaturite niveau = INITIAL;
        for (NiveauMaturite n : values()) {
            if (score >= n.seuil) {
                niveau = n;
            }
        }
        return niveau;
    }
}
