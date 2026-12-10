package com.koob.domaine.service;

import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.note.NoteArticle;
import com.koob.domaine.port.entrant.AnnoterArticles;
import com.koob.domaine.port.sortant.DepotNotes;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/** Notes sur les articles : la décision prise et sa raison, visibles dans la fiche et dans le cube. */
public final class ServiceNotes implements AnnoterArticles {

    private static final Comparator<NoteArticle> RECENTES_D_ABORD = Comparator
            .comparing(NoteArticle::modifieLe).reversed().thenComparing(NoteArticle::id);

    private final DepotNotes depot;
    private final Clock horloge;

    public ServiceNotes(DepotNotes depot, Clock horloge) {
        this.depot = depot;
        this.horloge = horloge;
    }

    @Override
    public List<NoteArticle> lister() {
        return depot.lister().stream().sorted(RECENTES_D_ABORD).toList();
    }

    @Override
    public List<NoteArticle> notes(String code, String site) {
        return lister().stream().filter(n -> n.concerne(code, site)).toList();
    }

    @Override
    public NoteArticle ajouter(String code, String site, String texte, LocalDate aRevoir) {
        Instant maintenant = horloge.instant();
        String base = Identifiants.nouveau("note " + code, maintenant);
        String id = base;
        for (int i = 2; depot.obtenir(id).isPresent(); i++) {
            id = base + "-" + i;
        }
        NoteArticle note = new NoteArticle(id, code, site, texte, aRevoir, maintenant, maintenant);
        depot.enregistrer(note);
        return note;
    }

    @Override
    public NoteArticle modifier(String id, String texte, LocalDate aRevoir) {
        NoteArticle avant = depot.obtenir(Identifiants.exiger(id, "note"))
                .orElseThrow(() -> new IllegalArgumentException("Note introuvable : " + id));
        NoteArticle apres = new NoteArticle(avant.id(), avant.code(), avant.site(), texte, aRevoir, avant.creeLe(),
                horloge.instant());
        depot.enregistrer(apres);
        return apres;
    }

    @Override
    public void supprimer(String id) {
        depot.supprimer(Identifiants.exiger(id, "note"));
    }
}
