package com.koob.domaine.modele;

/** Identifiant d'un article sur un site : un même code peut exister sur plusieurs sites. */
public record CleArticle(String code, String site) {

    public CleArticle {
        Validations.exigerTexte(code, "code article");
        Validations.exigerTexte(site, "site");
    }
}
