package com.koob.domaine.modele.mapping;

import com.koob.domaine.modele.NatureFichier;

import java.util.List;
import java.util.Map;

/**
 * Ce qu'il faut à l'utilisateur pour construire son mapping à partir d'un fichier exemple.
 *
 * @param proposition        colonne proposée pour chaque champ interne reconnu
 * @param valeursDistinctes  valeurs distinctes des colonnes peu variées (codes de mouvement, sens...), par colonne
 */
public record ApercuFichier(NatureFichier nature, List<String> entetes, List<List<String>> premieresLignes,
                            long nbLignes, Map<ChampCible, String> proposition,
                            Map<String, List<String>> valeursDistinctes) {
}
