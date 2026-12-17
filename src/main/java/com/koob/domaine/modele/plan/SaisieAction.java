package com.koob.domaine.modele.plan;

import java.time.LocalDate;

/**
 * Ce que l'utilisateur saisit pour une action : quoi, qui, pour quand, où elle a été décidée, et l'article concerné
 * s'il y en a un.
 *
 * @param statut nul à la création (l'action est « à faire ») ou pour garder le statut actuel lors d'une modification
 */
public record SaisieAction(String titre, String responsable, LocalDate echeance, Rituel rituel, String code,
                          String site, String commentaire, StatutAction statut) {
}
