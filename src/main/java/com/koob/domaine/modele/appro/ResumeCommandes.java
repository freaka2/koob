package com.koob.domaine.modele.appro;

import com.koob.domaine.modele.Rejet;

import java.util.List;

/** Bilan de l'import des commandes ouvertes ; {@code rejets} est un échantillon, le total est {@code nbRejets}. */
public record ResumeCommandes(int nbLignes, int nbArticles, int nbFournisseurs, double valeur, int nbRejets,
                              List<Rejet> rejets) {

    public ResumeCommandes {
        rejets = List.copyOf(rejets);
    }
}
