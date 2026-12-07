package com.koob.domaine.modele;

/** Nature métier d'un mouvement de stock, indépendante des codes propres à chaque ERP. */
public enum TypeMouvement {
    /** Entrée en stock : réception fournisseur, retour de production... */
    RECEPTION,
    /** Sortie pour consommation : ordre de fabrication, centre de coût... */
    CONSOMMATION,
    /** Sortie pour livraison client. */
    VENTE,
    /** Transfert entre magasins ou entre sites. */
    TRANSFERT,
    /** Écart d'inventaire, mise au rebut, régularisation. */
    AJUSTEMENT,
    AUTRE
}
