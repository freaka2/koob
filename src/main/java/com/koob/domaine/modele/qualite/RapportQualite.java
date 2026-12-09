package com.koob.domaine.modele.qualite;

import java.time.LocalDate;
import java.util.List;

/**
 * Note de qualité des données chargées.
 *
 * @param score         part des articles sans anomalie critique ni importante, en pourcentage (0 à 100)
 * @param niveau        verdict d'ensemble, qui tient aussi compte des anomalies de l'extraction entière
 * @param nbArticlesSains articles sans anomalie critique ni importante
 * @param du            premier jour de mouvement (nul si aucun mouvement)
 * @param au            dernier jour de mouvement (nul si aucun mouvement)
 * @param controles     contrôles en anomalie, du plus grave au moins grave ; les contrôles sans anomalie n'y sont pas
 * @param nbControles   nombre de contrôles effectués
 */
public record RapportQualite(int score, Niveau niveau, int nbArticles, int nbArticlesSains, double valeurStock,
                             LocalDate du, LocalDate au, List<ControleQualite> controles, int nbControles) {

    /** Verdict d'ensemble. */
    public enum Niveau {
        /** Aucune donnée chargée. */
        VIDE,
        /** Les chiffres peuvent être présentés tels quels. */
        FIABLE,
        /** Les chiffres tiennent, mais quelques corrections les rendraient plus justes. */
        A_VERIFIER,
        /** Les chiffres sont faussés : corriger l'extraction avant de les présenter. */
        INSUFFISANT
    }

    public RapportQualite {
        controles = List.copyOf(controles);
    }
}
