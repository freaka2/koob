package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.Parametrage.MailleTemps;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Jours de la période analysée, calculés une fois pour tous les articles : jour ouvré ou non, et maille (semaine ou
 * mois) de chaque jour. Sur un million de mouvements et des milliers d'articles, refaire ce calendrier article par
 * article coûtait l'essentiel du temps de l'analyse.
 */
final class Periode {

    final LocalDate du;
    final LocalDate au;
    /** Nombre de jours calendaires, bornes comprises. */
    final int nbJours;
    private final long premierJour;
    private final boolean[] ouvre;
    private final Map<MailleTemps, Mailles> mailles = new EnumMap<>(MailleTemps.class);

    /** Maille de chaque jour (indice dans {@link #cles}), clés dans l'ordre chronologique. */
    record Mailles(int[] indiceDuJour, List<Object> cles) {
    }

    Periode(LocalDate du, LocalDate au, JoursOuvres calendrier) {
        this.du = du;
        this.au = au;
        this.premierJour = du.toEpochDay();
        this.nbJours = Math.max(0, (int) (au.toEpochDay() - premierJour + 1));
        this.ouvre = new boolean[nbJours];
        for (int i = 0; i < nbJours; i++) {
            ouvre[i] = calendrier.ouvre(du.plusDays(i));
        }
    }

    /** Indice du jour dans la période, négatif ou au-delà de {@link #nbJours} s'il est hors période. */
    long indice(LocalDate jour) {
        return jour.toEpochDay() - premierJour;
    }

    boolean ouvre(int indice) {
        return ouvre[indice];
    }

    LocalDate jour(int indice) {
        return LocalDate.ofEpochDay(premierJour + indice);
    }

    synchronized Mailles mailles(MailleTemps maille) {
        return mailles.computeIfAbsent(maille, m -> {
            int[] indices = new int[nbJours];
            List<Object> cles = new ArrayList<>();
            Object precedente = null;
            for (int i = 0; i < nbJours; i++) {
                Object cle = cle(jour(i), m);
                if (!cle.equals(precedente)) {
                    cles.add(cle);
                    precedente = cle;
                }
                indices[i] = cles.size() - 1;
            }
            return new Mailles(indices, List.copyOf(cles));
        });
    }

    static Object cle(LocalDate jour, MailleTemps maille) {
        return maille == MailleTemps.SEMAINE
                ? jour.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                : YearMonth.from(jour);
    }
}
