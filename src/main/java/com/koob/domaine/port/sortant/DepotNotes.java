package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.note.NoteArticle;

import java.util.List;
import java.util.Optional;

/** Conservation des notes sur les articles. */
public interface DepotNotes {

    List<NoteArticle> lister();

    Optional<NoteArticle> obtenir(String id);

    void enregistrer(NoteArticle note);

    void supprimer(String id);
}
