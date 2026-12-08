package com.koob.domaine.modele.decision;

import java.util.List;

/** Effet attendu d'une décision, somme de ses lignes. Valeurs en euros. */
public record Impact(int nbArticles, double surstockValeur, double gainAnnuel, double tresorerieLiberee,
                     double stockMoyenAvantValeur, double stockMoyenCibleValeur) {

    public static Impact de(List<LigneDecision> lignes) {
        double surstock = 0, gain = 0, treso = 0, avant = 0, cible = 0;
        for (LigneDecision l : lignes) {
            surstock += l.surstockValeur();
            gain += l.gainAnnuel();
            treso += l.tresorerieLiberee();
            avant += l.stockMoyenAvant() * l.prix();
            cible += l.stockMoyenCible() * l.prix();
        }
        return new Impact(lignes.size(), surstock, gain, treso, avant, cible);
    }
}
