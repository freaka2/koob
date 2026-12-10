package com.koob.domaine.modele.commande;

import java.time.LocalDate;
import java.util.List;

/**
 * Une ligne de la proposition de commandes : un article dont la position de stock passe sous le point de commande.
 *
 * @param enCommande        quantité des commandes d'achat ouvertes, pas encore reçue
 * @param commandesEnRetard échéances ouvertes dont la date prévue est déjà passée
 * @param position          stock physique + commandes ouvertes : ce qui comptera quand la commande arrivera
 * @param besoin            quantité qui ramène la position au-dessus du point de commande, en lots cibles entiers,
 *                          avant les contraintes du fournisseur
 * @param quantite          quantité proposée, après minimum, multiple et palette
 * @param palettes          nombre de palettes ; nul sans quantité par palette connue
 * @param dateCommande      date à laquelle passer la commande (la date des données si le point est déjà atteint)
 * @param dateLivraison     date de livraison à demander : date de commande + délai
 * @param urgente           position sous le stock de sécurité : la rupture menace avant la livraison
 * @param contraintes       contraintes qui ont modifié la quantité, dans l'ordre d'application
 */
public record LigneProposition(String code, String site, String designation, String famille, String unite,
                               String segment, String fournisseur, String approvisionneur, double prix,
                               double stock, double enCommande, int commandesEnRetard, double position,
                               double stockSecurite, double pointCommande, double stockMax, double consommationJour,
                               double lot, Double minimumCommande, Double multipleCommande, Double quantiteParPalette,
                               double besoin, double quantite, Double palettes, double valeur,
                               LocalDate dateCommande, LocalDate dateLivraison, boolean urgente, List<String> contraintes) {

    public LigneProposition {
        contraintes = contraintes == null ? List.of() : List.copyOf(contraintes);
    }
}
