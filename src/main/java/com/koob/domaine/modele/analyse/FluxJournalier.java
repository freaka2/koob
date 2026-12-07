package com.koob.domaine.modele.analyse;

import com.koob.domaine.modele.CleArticle;

import java.time.LocalDate;

/**
 * Mouvements d'un article agrégés sur une journée.
 *
 * @param net          somme signée de tous les mouvements (variation du stock)
 * @param consommation sorties nettes pour consommation et vente (positif = consommé)
 * @param recu         quantité entrée par réception
 * @param nbReceptions nombre de réceptions
 * @param nbSorties    nombre de sorties pour consommation ou vente
 */
public record FluxJournalier(CleArticle article, LocalDate date, double net, double consommation, double recu,
                             int nbReceptions, int nbSorties) {
}
