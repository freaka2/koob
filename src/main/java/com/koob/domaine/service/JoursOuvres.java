package com.koob.domaine.service;

import com.koob.domaine.modele.analyse.Calendrier;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Jours ouvrés d'un {@link Calendrier} : du lundi au vendredi, hors jours fériés nationaux du pays et hors
 * fermetures de l'entreprise. Les jours fériés sont calculés une fois par année.
 */
final class JoursOuvres {

    /** Du lundi au vendredi, sans jour férié ni fermeture. */
    static final JoursOuvres SEMAINE = new JoursOuvres(Calendrier.AUCUN);

    private final Calendrier calendrier;
    private final Map<Integer, Set<LocalDate>> feries = new ConcurrentHashMap<>();

    JoursOuvres(Calendrier calendrier) {
        this.calendrier = calendrier == null ? Calendrier.AUCUN : calendrier;
    }

    static JoursOuvres de(Calendrier calendrier) {
        return calendrier == null || calendrier.equals(Calendrier.AUCUN) ? SEMAINE : new JoursOuvres(calendrier);
    }

    boolean ouvre(LocalDate jour) {
        if (jour.getDayOfWeek() == DayOfWeek.SATURDAY || jour.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return false;
        }
        if (calendrier.pays().isEmpty() && calendrier.fermetures().isEmpty()) {
            return true;
        }
        if (feries.computeIfAbsent(jour.getYear(), a -> feries(calendrier.pays(), a)).contains(jour)) {
            return false;
        }
        for (Calendrier.Fermeture f : calendrier.fermetures()) {
            if (f.contient(jour)) {
                return false;
            }
        }
        return true;
    }

    /** Jours ouvrés de du à au, bornes comprises. */
    int entre(LocalDate du, LocalDate au) {
        int n = 0;
        for (LocalDate d = du; !d.isAfter(au); d = d.plusDays(1)) {
            if (ouvre(d)) {
                n++;
            }
        }
        return n;
    }

    /** Le jour ouvré situé {@code jours} jours ouvrés après le départ. */
    LocalDate plus(LocalDate depart, int jours) {
        LocalDate d = depart;
        int restants = jours;
        while (restants > 0) {
            d = d.plusDays(1);
            if (ouvre(d)) {
                restants--;
            }
        }
        return d;
    }

    /** Jours fériés nationaux d'un pays pour une année. */
    static Set<LocalDate> feries(String pays, int annee) {
        LocalDate paques = paques(annee);
        LocalDate lundiPaques = paques.plusDays(1);
        LocalDate vendrediSaint = paques.minusDays(2);
        LocalDate ascension = paques.plusDays(39);
        LocalDate lundiPentecote = paques.plusDays(50);
        Set<LocalDate> j = new HashSet<>();
        switch (pays) {
            case "FR" -> {
                j.addAll(dates(annee, 1, 1, 5, 1, 5, 8, 7, 14, 8, 15, 11, 1, 11, 11, 12, 25));
                j.addAll(List.of(lundiPaques, ascension, lundiPentecote));
            }
            case "BE" -> {
                j.addAll(dates(annee, 1, 1, 5, 1, 7, 21, 8, 15, 11, 1, 11, 11, 12, 25));
                j.addAll(List.of(lundiPaques, ascension, lundiPentecote));
            }
            case "LU" -> {
                j.addAll(dates(annee, 1, 1, 5, 1, 6, 23, 8, 15, 11, 1, 12, 25, 12, 26));
                if (annee >= 2019) {
                    j.add(LocalDate.of(annee, 5, 9));   // Journée de l'Europe
                }
                j.addAll(List.of(lundiPaques, ascension, lundiPentecote));
            }
            case "DE" -> {
                j.addAll(dates(annee, 1, 1, 5, 1, 10, 3, 12, 25, 12, 26));
                j.addAll(List.of(vendrediSaint, lundiPaques, ascension, lundiPentecote));
            }
            case "ES" -> {
                j.addAll(dates(annee, 1, 1, 1, 6, 5, 1, 8, 15, 10, 12, 11, 1, 12, 6, 12, 8, 12, 25));
                j.add(vendrediSaint);
            }
            case "IT" -> {
                j.addAll(dates(annee, 1, 1, 1, 6, 4, 25, 5, 1, 6, 2, 8, 15, 11, 1, 12, 8, 12, 25, 12, 26));
                j.add(lundiPaques);
            }
            case "GB" -> {
                // Jours fériés tombant un week-end : reportés au premier jour de semaine libre.
                for (LocalDate d : dates(annee, 1, 1, 12, 25, 12, 26)) {
                    LocalDate r = d;
                    while (r.getDayOfWeek().getValue() > 5 || j.contains(r)) {
                        r = r.plusDays(1);
                    }
                    j.add(r);
                }
                j.addAll(List.of(vendrediSaint, lundiPaques,
                        LocalDate.of(annee, Month.MAY, 1).with(TemporalAdjusters.firstInMonth(DayOfWeek.MONDAY)),
                        LocalDate.of(annee, Month.MAY, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.MONDAY)),
                        LocalDate.of(annee, Month.AUGUST, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.MONDAY))));
            }
            default -> { }
        }
        return Set.copyOf(j);
    }

    /** Dimanche de Pâques (calendrier grégorien, algorithme de Meeus). */
    static LocalDate paques(int annee) {
        int a = annee % 19, b = annee / 100, c = annee % 100, d = b / 4, e = b % 4;
        int f = (b + 8) / 25, g = (b - f + 1) / 3, h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int mois = (h + l - 7 * m + 114) / 31, jour = (h + l - 7 * m + 114) % 31 + 1;
        return LocalDate.of(annee, mois, jour);
    }

    private static List<LocalDate> dates(int annee, int... moisJour) {
        LocalDate[] d = new LocalDate[moisJour.length / 2];
        for (int i = 0; i < d.length; i++) {
            d[i] = LocalDate.of(annee, moisJour[2 * i], moisJour[2 * i + 1]);
        }
        return List.of(d);
    }
}
