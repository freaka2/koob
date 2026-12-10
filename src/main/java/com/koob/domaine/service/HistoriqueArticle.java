package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.analyse.FluxJournalier;
import com.koob.domaine.modele.analyse.Parametrage.MailleTemps;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ce que les mouvements d'un article disent de sa gestion passée sur la période analysée :
 * stock jour par jour, consommation, réceptions, régularité de la demande.
 *
 * <p>Le stock d'un jour = stock final − somme des mouvements postérieurs. Le stock final est celui de
 * l'extraction ; s'il est absent, on le choisit pour que le stock le plus bas de l'historique soit nul
 * (hypothèse prudente : on ne descend jamais sous zéro).</p>
 */
final class HistoriqueArticle {

    private static final double EPSILON = 1e-9;

    final Article article;
    final double prix;
    final boolean stockEstime;

    private final LocalDate[] dates;
    private final double[] niveaux;
    private final double niveauInitial;
    private final LocalDate du;
    private final LocalDate au;
    private final Periode periode;
    /** Consommation de chaque jour de la période, indexée depuis {@code du}. */
    private final double[] consoJour;
    double consoTotale;
    int nbSorties;
    int nbJoursAvecConso;
    int nbReceptions;
    double qteRecue;
    double stockMoyen;
    /** Stock le plus haut atteint sur la période : ce qu'il a fallu loger. */
    double stockMaxPeriode;
    Double stockAvantReception;
    double stockFinal;
    int nbMailles;
    /** Mailles (mois ou semaines) avec au moins une consommation. */
    int nbMaillesAvecConso;
    double moyenneMaille;
    double ecartTypeMaille;
    /** Réceptions (jours de réception) arrivées alors que le stock de la veille était épuisé : cycles en rupture. */
    int cyclesEnRupture;
    int joursDeReception;
    /** Jours ouvrés de la période terminés avec du stock, et jours ouvrés de la période. */
    int joursOuvresAvecStock;
    int joursOuvresPeriode;

    /** Flux triés par date, un par jour au plus ; la période est partagée par tous les articles d'une analyse. */
    HistoriqueArticle(Article article, List<FluxJournalier> flux, Periode periode, MailleTemps maille) {
        this.article = article;
        this.prix = article.prixUnitaire().doubleValue();
        this.periode = periode;
        this.du = periode.du;
        this.au = periode.au;
        this.consoJour = new double[periode.nbJours];
        int n = flux.size();
        dates = new LocalDate[n];
        niveaux = new double[n];

        double[] apres = new double[n];
        double cumul = 0;
        for (int i = n - 1; i >= 0; i--) {
            apres[i] = cumul;
            cumul += flux.get(i).net();
        }
        double totalNet = cumul;
        double fin;
        if (article.stockActuel() != null) {
            fin = article.stockActuel().doubleValue();
            stockEstime = false;
        } else {
            double plusBas = -totalNet;
            for (double a : apres) {
                plusBas = Math.min(plusBas, -a);
            }
            fin = -plusBas;
            stockEstime = true;
        }
        for (int i = 0; i < n; i++) {
            dates[i] = flux.get(i).date();
            niveaux[i] = fin - apres[i];
        }
        niveauInitial = fin - totalNet;

        double sommeAvantReception = 0;
        for (FluxJournalier f : flux) {
            if (f.date().isBefore(du) || f.date().isAfter(au)) {
                continue;
            }
            consoTotale += f.consommation();
            nbSorties += f.nbSorties();
            if (f.consommation() > EPSILON) {
                consoJour[(int) periode.indice(f.date())] += f.consommation();
                nbJoursAvecConso++;
            }
            if (f.nbReceptions() > 0) {
                nbReceptions += f.nbReceptions();
                qteRecue += f.recu();
                double veille = niveau(f.date().minusDays(1));
                sommeAvantReception += Math.max(0, veille);
                joursDeReception++;
                if (veille <= EPSILON) {
                    cyclesEnRupture++;
                }
            }
        }
        consoTotale = Math.max(0, consoTotale);
        stockAvantReception = nbReceptions == 0 ? null : sommeAvantReception / joursDeReception;

        // Stock de chaque jour : parcours des flux dans l'ordre, au lieu d'une recherche par jour.
        long[] joursFlux = new long[n];
        for (int i = 0; i < n; i++) {
            joursFlux[i] = dates[i].toEpochDay();
        }
        long premier = du.toEpochDay();
        int dernierFlux = -1;
        double somme = 0;
        int jours = 0;
        for (int i = 0; i < periode.nbJours; i++) {
            long jour = premier + i;
            while (dernierFlux + 1 < n && joursFlux[dernierFlux + 1] <= jour) {
                dernierFlux++;
            }
            double niveauJour = dernierFlux < 0 ? niveauInitial : niveaux[dernierFlux];
            somme += Math.max(0, niveauJour);
            stockMaxPeriode = Math.max(stockMaxPeriode, niveauJour);
            if (periode.ouvre(i)) {
                joursOuvresPeriode++;
                if (niveauJour > EPSILON) {
                    joursOuvresAvecStock++;
                }
            }
            jours++;
        }
        stockMoyen = jours == 0 ? 0 : somme / jours;
        stockFinal = Math.max(0, niveau(au));
        calculerMailles(du, au, maille);
    }

    /** Stock en fin de journée. */
    double niveau(LocalDate jour) {
        int index = Arrays.binarySearch(dates, jour);
        if (index < 0) {
            index = -index - 2;
        }
        return index < 0 ? niveauInitial : niveaux[index];
    }

    boolean sansConsommation() {
        return consoTotale <= EPSILON;
    }

    /** Consommation du jour (positive), nulle hors de la période analysée. */
    double consommation(LocalDate jour) {
        return consommation(jour.toEpochDay());
    }

    /** Même chose, le jour donné par son numéro ({@link LocalDate#toEpochDay()}). */
    double consommation(long jour) {
        long i = jour - du.toEpochDay();
        return i < 0 || i >= consoJour.length ? 0 : consoJour[(int) i];
    }

    /** Consommation de chaque maille de la période, dans l'ordre chronologique, mailles vides comprises. */
    Map<Object, Double> consoParMaille(LocalDate du, LocalDate au, MailleTemps maille) {
        Map<Object, Double> parMaille = new LinkedHashMap<>();
        if (du.equals(this.du) && au.equals(this.au)) {
            Periode.Mailles m = periode.mailles(maille);
            double[] sommes = new double[m.cles().size()];
            for (int i = 0; i < consoJour.length; i++) {
                sommes[m.indiceDuJour()[i]] += consoJour[i];
            }
            for (int k = 0; k < sommes.length; k++) {
                parMaille.put(m.cles().get(k), sommes[k]);
            }
            return parMaille;
        }
        for (LocalDate d = du; !d.isAfter(au); d = d.plusDays(1)) {
            parMaille.merge(Periode.cle(d, maille), consommation(d), Double::sum);
        }
        return parMaille;
    }

    private void calculerMailles(LocalDate du, LocalDate au, MailleTemps maille) {
        Map<Object, Double> parMaille = consoParMaille(du, au, maille);
        nbMailles = parMaille.size();
        if (nbMailles == 0) {
            return;
        }
        double somme = 0;
        for (double v : parMaille.values()) {
            somme += Math.max(0, v);
            if (v > EPSILON) {
                nbMaillesAvecConso++;
            }
        }
        moyenneMaille = somme / nbMailles;
        if (nbMailles < 2) {
            return;
        }
        double carres = 0;
        for (double v : parMaille.values()) {
            carres += Math.pow(Math.max(0, v) - moyenneMaille, 2);
        }
        ecartTypeMaille = Math.sqrt(carres / (nbMailles - 1));
    }

    /**
     * Intervalle moyen entre deux mailles avec demande (ADI de Syntetos et Boylan) : 1 si chaque maille
     * consomme, nul sans consommation.
     */
    Double intervalleMoyenDemande() {
        return nbMaillesAvecConso == 0 ? null : (double) nbMailles / nbMaillesAvecConso;
    }

    /** Coefficient de variation de la demande par maille ; nul sans consommation. */
    Double coefficientVariation() {
        return moyenneMaille <= EPSILON ? null : ecartTypeMaille / moyenneMaille;
    }

    /**
     * Taux de service par cycle observé : part des réappros arrivées avant épuisement du stock.
     * Nul si le stock a été reconstitué (son plus bas est alors nul par construction) ou sans réception.
     */
    Double tauxServiceObserve() {
        return stockEstime || joursDeReception == 0 || sansConsommation() ? null
                : 1 - (double) cyclesEnRupture / joursDeReception;
    }

    /** Disponibilité observée : part des jours ouvrés terminés avec du stock ; nulle si le stock a été reconstitué. */
    Double disponibiliteObservee() {
        return stockEstime || joursOuvresPeriode == 0 || sansConsommation() ? null
                : (double) joursOuvresAvecStock / joursOuvresPeriode;
    }

    /**
     * Consommation de chaque fenêtre de {@code jours} jours calendaires consécutifs de la période (fenêtres
     * glissantes) : la demande réellement observée sur un délai d'approvisionnement, sans hypothèse de loi.
     * Vide si la période est plus courte qu'une fenêtre.
     */
    double[] demandesGlissantes(int jours) {
        int n = (int) java.time.temporal.ChronoUnit.DAYS.between(du, au) + 1;
        if (jours < 1 || n < jours) {
            return new double[0];
        }
        double[] parJour = new double[n];
        for (int i = 0; i < n; i++) {
            parJour[i] = Math.max(0, consoJour[i]);
        }
        double[] sommes = new double[n - jours + 1];
        double s = 0;
        for (int i = 0; i < n; i++) {
            s += parJour[i];
            if (i >= jours) {
                s -= parJour[i - jours];
            }
            if (i >= jours - 1) {
                sommes[i - jours + 1] = s;
            }
        }
        return sommes;
    }
}
