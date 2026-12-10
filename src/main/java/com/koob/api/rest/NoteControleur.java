package com.koob.api.rest;

import com.koob.domaine.modele.note.NoteArticle;
import com.koob.domaine.port.entrant.AnnoterArticles;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Notes sur les articles : la décision prise et sa raison. */
@RestController
@RequestMapping("/api/notes")
public class NoteControleur {

    private final AnnoterArticles notes;

    public NoteControleur(AnnoterArticles notes) {
        this.notes = notes;
    }

    public record SaisieNote(String code, String site, String texte, LocalDate aRevoir) {
    }

    /** Toutes les notes, ou celles d'un article si son code est donné. */
    @GetMapping
    public List<NoteArticle> lister(@RequestParam(required = false) String code,
                                    @RequestParam(required = false) String site) {
        return code == null || code.isBlank() ? notes.lister() : notes.notes(code, site);
    }

    @PostMapping
    public NoteArticle ajouter(@RequestBody SaisieNote saisie) {
        return notes.ajouter(saisie.code(), saisie.site(), saisie.texte(), saisie.aRevoir());
    }

    @PutMapping("/{id}")
    public NoteArticle modifier(@PathVariable String id, @RequestBody SaisieNote saisie) {
        return notes.modifier(id, saisie.texte(), saisie.aRevoir());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable String id) {
        notes.supprimer(id);
        return ResponseEntity.noContent().build();
    }
}
