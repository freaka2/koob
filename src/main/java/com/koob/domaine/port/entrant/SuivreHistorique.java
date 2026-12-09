package com.koob.domaine.port.entrant;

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

    /** Vide l'historique. */
    void effacer();
}
