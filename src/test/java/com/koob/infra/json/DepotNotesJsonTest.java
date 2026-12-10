package com.koob.infra.json;

import com.koob.domaine.modele.note.NoteArticle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DepotNotesJsonTest {

    @TempDir
    Path dossier;

    @Test
    void uneNoteEstEcriteRelueEtSupprimeeDansSonRepertoire() {
        var depot = new DepotNotesJson(JsonMapper.builder().build(), dossier.resolve("notes"));
        var maintenant = Instant.parse("2026-01-15T10:00:00Z");
        var note = new NoteArticle("note-a1", "A1", "1000", "Stock gonflé : arrêt fournisseur", LocalDate.of(2026, 9, 1),
                maintenant, maintenant);

        depot.enregistrer(note);

        assertThat(dossier.resolve("notes/note-a1.json")).exists();
        assertThat(depot.obtenir("note-a1")).contains(note);
        assertThat(depot.lister()).containsExactly(note);
        depot.supprimer("note-a1");
        assertThat(depot.lister()).isEmpty();
    }

    @Test
    void unIdentifiantQuiSortiraitDuRepertoireEstRefuse() throws Exception {
        Files.writeString(dossier.resolve("secret.json"), "{}");
        var depot = new DepotNotesJson(JsonMapper.builder().build(), dossier.resolve("notes"));

        for (String id : new String[] {"../secret", "..", "a/../../secret", "/etc/passwd", "note%2F..", "NOTE", ""}) {
            assertThatThrownBy(() -> depot.obtenir(id)).as(id).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> depot.supprimer(id)).as(id).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(dossier.resolve("secret.json")).exists();
    }
}
