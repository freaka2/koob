package com.koob.domaine.modele.echelonnement;

import java.time.LocalDate;

/**
 * Une échéance de commande ouverte, telle qu'elle est et telle que l'assistant la propose.
 *
 * @param id               rang de l'échéance pour l'article, pour la désigner lors d'un ajustement
 * @param nouvelleQuantite 0 si l'échéance est annulée
 * @param ajustee          vrai si l'utilisateur a modifié la proposition
 */
public record LigneEchelonnement(int id, String commande, String poste, String fournisseur, LocalDate dateActuelle,
                                 double quantiteActuelle, ActionEcheance action, LocalDate nouvelleDate,
                                 double nouvelleQuantite, String motif, boolean ajustee) {
}
