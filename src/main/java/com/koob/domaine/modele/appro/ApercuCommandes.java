package com.koob.domaine.modele.appro;

import java.util.List;
import java.util.Map;

/** Colonnes d'un fichier de commandes ouvertes et ce que koob y a reconnu, pour que l'utilisateur confirme. */
public record ApercuCommandes(List<String> entetes, List<List<String>> premieresLignes, long nbLignes,
                              Map<ChampCommande, String> proposition) {
}
