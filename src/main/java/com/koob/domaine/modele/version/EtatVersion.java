package com.koob.domaine.modele.version;

/**
 * Version de koob en service, et la dernière publiée si elle a été demandée.
 *
 * @param actuelle   version installée ; nulle hors application de bureau (jar lancé à la main, version hébergée)
 * @param verifiable vrai si l'on peut comparer la version installée à la dernière publiée
 * @param derniere   dernière version publiée ; nulle tant qu'elle n'a pas été demandée, ou si elle est injoignable
 * @param adresse    page de téléchargement de la dernière version
 * @param nouvelle   vrai si la dernière version publiée est plus récente que la version installée
 * @param codeSource adresse https du code source (licence AGPL : la version en ligne doit y renvoyer)
 */
public record EtatVersion(String actuelle, boolean verifiable, String derniere, String adresse, boolean nouvelle,
                          String codeSource) {
}
