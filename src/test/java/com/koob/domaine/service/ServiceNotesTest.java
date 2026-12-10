package com.koob.domaine.service;

import com.koob.domaine.modele.note.NoteArticle;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceNotesTest {

    private final Doublures.Notes depot = new Doublures.Notes();
    private final MutableClock horloge = new MutableClock(Instant.parse("2026-03-02T09:00:00Z"));
    private final ServiceNotes service = new ServiceNotes(depot, horloge);

    @Test
    void garde_la_decision_et_sa_raison() {
        NoteArticle note = service.ajouter(" 200580 ", "1000",
                "  Stock gonflé volontairement : arrêt fournisseur en août  ", LocalDate.of(2026, 9, 1));

        assertThat(note.code()).isEqualTo("200580");
        assertThat(note.texte()).isEqualTo("Stock gonflé volontairement : arrêt fournisseur en août");
        assertThat(note.aRevoir()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(note.id()).startsWith("note-200580-");
        assertThat(depot.obtenir(note.id())).contains(note);
    }

    @Test
    void une_note_sans_site_vaut_pour_tous_les_sites_de_l_article() {
        NoteArticle partout = service.ajouter("A", "", "Référence en fin de vie", null);
        horloge.avancer(Duration.ofMinutes(1));
        NoteArticle lyon = service.ajouter("A", "LYON", "Stock tampon pour le salon", null);
        service.ajouter("B", "LYON", "Autre article", null);

        assertThat(service.notes("A", "LYON")).containsExactly(lyon, partout);
        assertThat(service.notes("A", "PARIS")).containsExactly(partout);
        assertThat(service.lister()).hasSize(3);
    }

    @Test
    void deux_notes_au_meme_instant_ont_chacune_leur_identifiant() {
        NoteArticle une = service.ajouter("A", "1000", "Première", null);
        NoteArticle autre = service.ajouter("A", "1000", "Seconde", null);

        assertThat(autre.id()).isNotEqualTo(une.id()).startsWith(une.id());
    }

    @Test
    void modifier_garde_la_date_de_creation_et_remonte_la_note() {
        NoteArticle ancienne = service.ajouter("A", "1000", "Ancienne", null);
        horloge.avancer(Duration.ofMinutes(1));
        service.ajouter("B", "1000", "Récente", null);
        horloge.avancer(Duration.ofMinutes(1));

        NoteArticle modifiee = service.modifier(ancienne.id(), "Arrêt fournisseur reporté à septembre",
                LocalDate.of(2026, 10, 1));

        assertThat(modifiee.creeLe()).isEqualTo(ancienne.creeLe());
        assertThat(modifiee.modifieLe()).isAfter(ancienne.modifieLe());
        assertThat(service.lister().getFirst()).isEqualTo(modifiee);
        service.supprimer(modifiee.id());
        assertThat(service.lister()).extracting(NoteArticle::code).containsExactly("B");
    }

    @Test
    void refuse_une_note_vide_trop_longue_ou_inconnue() {
        assertThatThrownBy(() -> service.ajouter("A", "1000", "   ", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("vide");
        assertThatThrownBy(() -> service.ajouter("", "1000", "Texte", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Code article");
        assertThatThrownBy(() -> service.ajouter("A", "1000", "x".repeat(NoteArticle.LONGUEUR_MAX + 1), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("trop longue");
        assertThatThrownBy(() -> service.modifier("note-inconnue", "Texte", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("introuvable");
        assertThatThrownBy(() -> service.supprimer("../../etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Horloge qu'on avance à la main. */
    private static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void avancer(Duration duree) {
            instant = instant.plus(duree);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
