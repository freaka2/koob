package com.koob.domaine.modele.appro;

import java.util.List;
import java.util.Map;

/** Colonnes d'un fichier de réceptions et ce que koob y a reconnu, pour que l'utilisateur confirme ou corrige. */
public record ApercuReceptions(List<String> entetes, List<List<String>> premieresLignes, long nbLignes,
                               Map<ChampReception, String> proposition) {
}
