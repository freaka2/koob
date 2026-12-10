package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.historique.EvolutionAnalyse;
import com.koob.domaine.modele.historique.PointHistorique;

import java.util.List;
import java.util.Optional;

/** Cas d'usage : suivre l'évolution des indicateurs clés d'un import à l'autre. */
public interface SuivreHistorique {

    /**
     * Photographie les données chargées et l'ajoute à l'historique ; remplace le point d'une même extraction.
     *
     * @return le point enregistré, vide si aucune donnée n'est chargée
     */
    Optional<PointHistorique> photographier();

    /** Points de l'historique, du plus ancien au plus récent (par période couverte, puis par date d'import). */
    List<PointHistorique> lister();

    /**
     * Compare article par article deux imports de l'historique.
     *
     * @param idAvant import de référence ; par défaut celui qui précède {@code idApres}
     * @param idApres import comparé ; par défaut le plus récent
     * @throws IllegalArgumentException si un identifiant n'est pas dans l'historique
     */
    EvolutionAnalyse evolution(String idAvant, String idApres);

    /** Vide l'historique. */
    void effacer();
}
