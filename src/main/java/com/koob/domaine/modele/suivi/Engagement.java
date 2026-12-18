package com.koob.domaine.modele.suivi;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Ce sur quoi un accompagnement s'engage : une référence de départ, des cibles par indicateur et une durée.
 *
 * @param client     entreprise accompagnée
 * @param consultant qui mène l'accompagnement
 * @param debut      premier jour de l'accompagnement
 * @param dureeMois  durée prévue, en mois
 * @param reference  indicateurs au départ
 * @param cibles     valeur visée à la fin, par indicateur ; un indicateur sans cible n'est pas suivi
 */
public record Engagement(String client, String consultant, LocalDate debut, int dureeMois, Releve reference,
                         Map<IndicateurSuivi, Double> cibles, Instant creeLe, Instant modifieLe) {

    public static final int LONGUEUR_CLIENT_MAX = 120;
    public static final int LONGUEUR_CONSULTANT_MAX = 80;
    /** Trois ans : au-delà, ce n'est plus un accompagnement mais une délégation. */
    public static final int DUREE_MAX_MOIS = 36;

    public Engagement {
        client = Textes.borne(client, LONGUEUR_CLIENT_MAX, "Client");
        consultant = Textes.borne(consultant, LONGUEUR_CONSULTANT_MAX, "Consultant");
        if (debut == null) {
            throw new IllegalArgumentException("Un accompagnement doit avoir une date de début");
        }
        if (dureeMois < 1 || dureeMois > DUREE_MAX_MOIS) {
            throw new IllegalArgumentException("Durée de l'accompagnement entre 1 et " + DUREE_MAX_MOIS + " mois");
        }
        if (reference == null) {
            throw new IllegalArgumentException("Un accompagnement doit partir d'une référence");
        }
        EnumMap<IndicateurSuivi, Double> c = new EnumMap<>(IndicateurSuivi.class);
        if (cibles != null) {
            cibles.forEach((indicateur, valeur) -> {
                if (indicateur != null && valeur != null) {
                    c.put(indicateur, indicateur.valider(valeur, "Cible"));
                }
            });
        }
        cibles = Collections.unmodifiableMap(c);
    }

    /** Jour où l'accompagnement prend fin. */
    public LocalDate fin() {
        return debut.plusMonths(dureeMois);
    }
}
