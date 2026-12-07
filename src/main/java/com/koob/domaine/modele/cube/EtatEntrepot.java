package com.koob.domaine.modele.cube;

import java.time.LocalDate;

/** Ce que contient actuellement l'entrepôt de données. Les dates sont nulles s'il est vide. */
public record EtatEntrepot(long nbArticles, long nbMouvements, LocalDate premiereDate, LocalDate derniereDate) {
}
