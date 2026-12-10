package com.koob.infra.json;

import com.koob.domaine.modele.note.NoteArticle;
import com.koob.domaine.port.sortant.DepotNotes;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Notes sur les articles, un fichier JSON par note. */
public final class DepotNotesJson implements DepotNotes {

    private final DepotFichiersJson<NoteArticle> fichiers;

    public DepotNotesJson(JsonMapper json, Path repertoire) {
        this(json, repertoire, Chiffrement.AUCUN);
    }

    public DepotNotesJson(JsonMapper json, Path repertoire, Chiffrement chiffrement) {
        this.fichiers = new DepotFichiersJson<>(json, repertoire, NoteArticle.class, NoteArticle::id, "note",
                chiffrement);
    }

    @Override
    public List<NoteArticle> lister() {
        return fichiers.lister();
    }

    @Override
    public Optional<NoteArticle> obtenir(String id) {
        return fichiers.obtenir(id);
    }

    @Override
    public void enregistrer(NoteArticle note) {
        fichiers.enregistrer(note);
    }

    @Override
    public void supprimer(String id) {
        fichiers.supprimer(id);
    }
}
