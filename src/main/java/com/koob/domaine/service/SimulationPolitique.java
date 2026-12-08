package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.CourbeStock;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Rejoue une politique de réappro (point de commande, taille de lot) sur la consommation réellement observée :
 * une commande d'un lot part dès que la position (stock + commandes en cours) atteint le point de commande,
 * et arrive après un délai. Les délais sont rejoués dans l'ordre où les fournisseurs les ont réellement tenus
 * quand on les connaît, sinon le délai retenu par l'analyse est appliqué à chaque commande.
 */
final class SimulationPolitique {

    private static final double EPSILON = 1e-9;

    private SimulationPolitique() {
    }

    /**
     * @param cyclesEnRupture réceptions arrivées sur un stock déjà épuisé (même mesure que le service observé)
     * @param joursEnRupture  jours où la consommation n'a pas pu être servie entièrement
     * @param points          stock réel et simulé jour par jour ; vide si non demandé
     */
    record Resultat(int receptions, int cyclesEnRupture, int joursEnRupture, List<CourbeStock.Point> points) {

        /** Part des réceptions arrivées avant épuisement ; nulle si la simulation n'a passé aucune commande. */
        Double tauxService() {
            return receptions == 0 ? null : 1 - (double) cyclesEnRupture / receptions;
        }
    }

    /**
     * @param delais délais successifs des commandes, en jours calendaires, réutilisés en boucle (au moins un)
     */
    static Resultat simuler(HistoriqueArticle h, LocalDate du, LocalDate au, double pointCommande, double lot,
                            double stockInitial, List<Long> delais, boolean avecPoints) {
        Map<LocalDate, Double> conso = h.consoParJour;
        List<CourbeStock.Point> points = new ArrayList<>();
        List<double[]> enCours = new ArrayList<>();
        double stock = stockInitial;
        int receptions = 0, cyclesEnRupture = 0, joursEnRupture = 0, commandes = 0;
        for (LocalDate d = du; !d.isAfter(au); d = d.plusDays(1)) {
            long jour = d.toEpochDay();
            double arrive = 0;
            for (var it = enCours.iterator(); it.hasNext(); ) {
                double[] commande = it.next();
                if (commande[0] <= jour) {
                    arrive += commande[1];
                    it.remove();
                }
            }
            if (arrive > 0) {
                receptions++;
                if (stock <= EPSILON) {
                    cyclesEnRupture++;
                }
            }
            stock += arrive - conso.getOrDefault(d, 0.0);
            if (stock < -EPSILON) {
                joursEnRupture++;
                stock = 0;
            }
            double position = stock;
            for (double[] c : enCours) {
                position += c[1];
            }
            while (lot > 0 && position <= pointCommande) {
                enCours.add(new double[]{jour + delais.get(commandes++ % delais.size()), lot});
                position += lot;
            }
            if (avecPoints) {
                points.add(new CourbeStock.Point(d, Math.max(0, h.niveau(d)), stock));
            }
        }
        return new Resultat(receptions, cyclesEnRupture, joursEnRupture, points);
    }
}
