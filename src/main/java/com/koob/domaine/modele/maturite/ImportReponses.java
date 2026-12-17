package com.koob.domaine.modele.maturite;

/**
 * L'évaluation tirée d'un code de réponses.
 *
 * @param dejaImportee le même code avait déjà été importé : l'évaluation existante est rendue, sans doublon
 */
public record ImportReponses(ResultatMaturite resultat, boolean dejaImportee) {
}
