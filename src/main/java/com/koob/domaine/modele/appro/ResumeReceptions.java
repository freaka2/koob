package com.koob.domaine.modele.appro;

import com.koob.domaine.modele.Rejet;

import java.util.List;

/** Bilan de l'import des réceptions ; {@code rejets} est un échantillon, le total est {@code nbRejets}. */
public record ResumeReceptions(int nbLignes, int nbFournisseurs, int nbArticles, int nbRejets, List<Rejet> rejets) {

    public ResumeReceptions {
        rejets = List.copyOf(rejets);
    }
}
