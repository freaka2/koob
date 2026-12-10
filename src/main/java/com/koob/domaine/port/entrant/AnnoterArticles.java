package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.note.NoteArticle;

import java.time.LocalDate;
import java.util.List;

/** Cas d'usage : garder la décision prise sur un article et sa raison. */
public interface AnnoterArticles {

    /** Toutes les notes, les plus récemment modifiées d'abord. */
    List<NoteArticle> lister();

    /** Notes d'un article, y compris celles valables sur tous ses sites. */
    List<NoteArticle> notes(String code, String site);

    NoteArticle ajouter(String code, String site, String texte, LocalDate aRevoir);

    /** @throws IllegalArgumentException si la note n'existe pas */
    NoteArticle modifier(String id, String texte, LocalDate aRevoir);

    void supprimer(String id);
}
