package com.koob.domaine.modele.note;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Une décision prise sur un article et sa raison, par exemple « stock gonflé volontairement : arrêt fournisseur en
 * août ».
 *
 * @param site     site de l'article ; vide pour une note valable sur tous les sites
 * @param aRevoir  date à laquelle la note doit être relue (fin de l'arrêt fournisseur...) ; facultative
 */
public record NoteArticle(String id, String code, String site, String texte, LocalDate aRevoir, Instant creeLe,
                          Instant modifieLe) {

    /** Au-delà, une note devient un document : elle a sa place ailleurs. */
    public static final int LONGUEUR_MAX = 2000;

    public NoteArticle {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Code article obligatoire pour une note");
        }
        if (texte == null || texte.isBlank()) {
            throw new IllegalArgumentException("Une note ne peut pas être vide");
        }
        if (texte.length() > LONGUEUR_MAX) {
            throw new IllegalArgumentException("Note trop longue (" + LONGUEUR_MAX + " caractères au plus)");
        }
        code = code.strip();
        site = site == null || site.isBlank() ? "" : site.strip();
        texte = texte.strip();
    }

    /** Vrai si la note concerne cet article : même code, et même site ou note valable sur tous les sites. */
    public boolean concerne(String codeArticle, String siteArticle) {
        return code.equals(codeArticle) && (site.isEmpty() || site.equals(siteArticle));
    }
}
