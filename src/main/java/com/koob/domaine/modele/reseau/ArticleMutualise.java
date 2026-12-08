package com.koob.domaine.modele.reseau;

import java.util.List;

/**
 * Une référence gérée sur plusieurs sites : stock nécessaire site par site, et s'il était tenu en un seul point.
 *
 * @param correlationMoyenne corrélation moyenne des demandes entre sites (1 = elles varient ensemble, rien à gagner) ;
 *                           nulle si elle ne peut pas être calculée
 * @param securiteDecentralisee somme des stocks de sécurité des sites, en quantité
 * @param securiteCentralisee   stock de sécurité unique couvrant la demande cumulée, en quantité
 */
public record ArticleMutualise(String code, String designation, String famille, List<String> sites,
                               double demandeAnnuelle, double prix, Double correlationMoyenne,
                               double securiteDecentralisee, double securiteCentralisee,
                               double stockMoyenDecentraliseValeur, double stockMoyenCentraliseValeur, double gainValeur) {

    public ArticleMutualise {
        sites = List.copyOf(sites);
    }
}
