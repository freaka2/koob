package com.koob.domaine.modele.version;

/**
 * Dernière version publiée de koob.
 *
 * @param numero  « 0.4.0 » (sans le « v » de l'étiquette)
 * @param adresse page de téléchargement
 */
public record VersionPubliee(String numero, String adresse) {
}
