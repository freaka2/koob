package com.koob.domaine.modele.analyse;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Jours non travaillés en plus des samedis et dimanches : jours fériés d'un pays et fermetures de l'entreprise
 * (congés d'été, pont, inventaire…). Sert à compter les jours ouvrés de la période analysée et à dater les
 * projections.
 *
 * @param pays       code ISO du pays dont on retire les jours fériés nationaux ({@link #PAYS}), vide = aucun
 * @param fermetures périodes de fermeture, bornes comprises
 */
public record Calendrier(String pays, List<Fermeture> fermetures) {

    /** Pays dont koob connaît les jours fériés nationaux, avec leur nom. */
    public static final List<List<String>> PAYS = List.of(
            List.of("FR", "France"), List.of("BE", "Belgique"), List.of("LU", "Luxembourg"),
            List.of("DE", "Allemagne"), List.of("ES", "Espagne"), List.of("IT", "Italie"),
            List.of("GB", "Royaume-Uni (Angleterre et pays de Galles)"));

    /** Seulement les samedis et dimanches. */
    public static final Calendrier AUCUN = new Calendrier("", List.of());

    /** Une fermeture de l'entreprise, du premier au dernier jour fermé. */
    public record Fermeture(LocalDate du, LocalDate au, String libelle) {
        public Fermeture {
            if (du == null || au == null) {
                throw new IllegalArgumentException("Une fermeture doit avoir une date de début et une date de fin");
            }
            if (du.isAfter(au)) {
                throw new IllegalArgumentException("Fermeture « " + (libelle == null ? "" : libelle)
                        + " » : la date de début est après la date de fin");
            }
            libelle = libelle == null ? "" : libelle.strip();
        }

        public boolean contient(LocalDate jour) {
            return !jour.isBefore(du) && !jour.isAfter(au);
        }
    }

    public Calendrier {
        pays = pays == null ? "" : pays.strip().toUpperCase(java.util.Locale.ROOT);
        String code = pays;
        if (!code.isEmpty() && PAYS.stream().noneMatch(p -> p.getFirst().equals(code))) {
            throw new IllegalArgumentException("Jours fériés inconnus pour le pays « " + code + " »");
        }
        fermetures = fermetures == null ? List.of() : fermetures.stream().filter(Objects::nonNull).toList();
    }
}
