package com.koob.domaine.modele.analyse;

import java.time.LocalDate;
import java.util.List;

/**
 * Stock jour par jour d'un article : tel qu'il a été (reconstitué depuis les mouvements)
 * et tel qu'il aurait été avec la politique cible, sur la même consommation réelle.
 *
 * @param nbRupturesCible jours où la simulation cible serait passée sous zéro
 */
public record CourbeStock(String code, String site, List<Point> points, double stockSecuriteCible,
                          double pointCommande, double stockMaxCible, int nbRupturesCible) {

    public CourbeStock {
        points = List.copyOf(points);
    }

    public record Point(LocalDate date, double actuel, double cible) {
    }
}
