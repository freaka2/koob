package com.koob.domaine.modele.plan;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Une action du plan d'actions, suivie d'un rituel à l'autre jusqu'à sa clôture : quoi, qui, pour quand.
 *
 * @param responsable qui la porte ; vide tant que personne n'a été désigné
 * @param echeance    date à laquelle elle doit être faite ; facultative
 * @param rituel      réunion où elle a été décidée
 * @param code        article concerné ; vide pour une action générale
 * @param site        site de l'article ; vide pour tous les sites
 * @param faiteLe     jour où elle a été déclarée faite ; nul tant qu'elle ne l'est pas
 */
public record ActionPlan(String id, String titre, String responsable, LocalDate echeance, StatutAction statut,
                         Rituel rituel, String code, String site, String commentaire, Instant creeLe,
                         Instant modifieLe, LocalDate faiteLe) {

    /** Au-delà, ce n'est plus une action mais un projet : il se découpe. */
    public static final int LONGUEUR_TITRE_MAX = 300;
    public static final int LONGUEUR_RESPONSABLE_MAX = 80;
    public static final int LONGUEUR_COMMENTAIRE_MAX = 2000;

    public ActionPlan {
        if (titre == null || titre.isBlank()) {
            throw new IllegalArgumentException("Une action doit dire ce qu'il faut faire");
        }
        titre = titre.strip();
        responsable = nettoyer(responsable);
        code = nettoyer(code);
        site = code.isEmpty() ? "" : nettoyer(site);
        commentaire = nettoyer(commentaire);
        if (titre.length() > LONGUEUR_TITRE_MAX) {
            throw new IllegalArgumentException("Action trop longue (" + LONGUEUR_TITRE_MAX + " caractères au plus)");
        }
        if (responsable.length() > LONGUEUR_RESPONSABLE_MAX) {
            throw new IllegalArgumentException("Nom du responsable trop long (" + LONGUEUR_RESPONSABLE_MAX
                    + " caractères au plus)");
        }
        if (commentaire.length() > LONGUEUR_COMMENTAIRE_MAX) {
            throw new IllegalArgumentException("Commentaire trop long (" + LONGUEUR_COMMENTAIRE_MAX
                    + " caractères au plus)");
        }
        statut = statut == null ? StatutAction.A_FAIRE : statut;
        rituel = rituel == null ? Rituel.AUTRE : rituel;
        if (statut != StatutAction.FAITE) {
            faiteLe = null;
        }
    }

    private static String nettoyer(String texte) {
        return texte == null ? "" : texte.strip();
    }

    /** Vrai si l'action est encore ouverte alors que son échéance est passée. */
    public boolean enRetard(LocalDate jour) {
        return statut.ouverte() && echeance != null && echeance.isBefore(jour);
    }

    /** Vrai si l'action est faite au plus tard le jour de son échéance. */
    public boolean faiteALHeure() {
        return statut == StatutAction.FAITE && echeance != null && faiteLe != null && !faiteLe.isAfter(echeance);
    }
}
