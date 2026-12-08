package com.koob.domaine.modele.scenario;

import java.util.List;

/**
 * Volumes à l'horizon du schéma directeur : la demande observée de chaque article est multipliée par
 * (1 + croissance annuelle) ^ horizon, selon l'hypothèse la plus précise qui le concerne.
 *
 * @param horizonAns 0 = les volumes actuels
 */
public record Projection(int horizonAns, List<HypotheseVolume> hypotheses) {

    public Projection {
        if (horizonAns < 0 || horizonAns > 20) {
            throw new IllegalArgumentException("L'horizon doit être compris entre 0 et 20 ans");
        }
        hypotheses = hypotheses == null ? List.of() : List.copyOf(hypotheses);
    }

    /** Multiplicateur de la demande d'un article ; 1 si aucune hypothèse ne le concerne. */
    public double facteur(String site, String famille) {
        HypotheseVolume retenue = null;
        for (HypotheseVolume h : hypotheses) {
            if (h.concerne(site, famille) && (retenue == null || h.precision() > retenue.precision())) {
                retenue = h;
            }
        }
        return retenue == null ? 1 : Math.pow(1 + retenue.croissanceAnnuelle(), horizonAns);
    }

    /**
     * @param site               site concerné ; nul = tous
     * @param famille            famille concernée ; nulle = toutes
     * @param croissanceAnnuelle variation annuelle des volumes (0,05 = +5 % par an ; −1 exclu)
     */
    public record HypotheseVolume(String site, String famille, double croissanceAnnuelle) {

        public HypotheseVolume {
            site = site == null || site.isBlank() ? null : site.strip();
            famille = famille == null || famille.isBlank() ? null : famille.strip();
            if (croissanceAnnuelle <= -1 || croissanceAnnuelle > 10) {
                throw new IllegalArgumentException("Croissance annuelle invalide : " + croissanceAnnuelle);
            }
        }

        boolean concerne(String siteArticle, String familleArticle) {
            return (site == null || site.equals(siteArticle)) && (famille == null || famille.equals(familleArticle));
        }

        /** Site et famille > famille seule > site seul > tout le périmètre. */
        int precision() {
            return (famille != null ? 2 : 0) + (site != null ? 1 : 0);
        }
    }
}
