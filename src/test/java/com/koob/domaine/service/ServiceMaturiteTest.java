package com.koob.domaine.service;

import com.koob.domaine.modele.maturite.AxeMaturite;
import com.koob.domaine.modele.maturite.CodeReponses;
import com.koob.domaine.modele.maturite.ImportReponses;
import com.koob.domaine.modele.maturite.EvaluationMaturite;
import com.koob.domaine.modele.maturite.NiveauMaturite;
import com.koob.domaine.modele.maturite.ReferentielMaturite;
import com.koob.domaine.modele.maturite.ResultatMaturite;
import com.koob.domaine.modele.maturite.SaisieEvaluation;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ServiceMaturiteTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 3, 2);

    private final Doublures.Evaluations depot = new Doublures.Evaluations();
    private final ServiceMaturite service = new ServiceMaturite(depot,
            Clock.fixed(Instant.parse("2026-03-02T09:00:00Z"), ZoneOffset.UTC));

    /** Toutes les affirmations d'un axe à la même note. */
    private static Map<String, Integer> axe(String code, int note) {
        Map<String, Integer> r = new HashMap<>();
        ReferentielMaturite.STANDARD.axes().stream().filter(a -> a.code().equals(code))
                .flatMap(a -> a.questions().stream()).forEach(q -> r.put(q.code(), note));
        return r;
    }

    private static SaisieEvaluation saisie(String entreprise, LocalDate date, Map<String, Integer> reponses) {
        return new SaisieEvaluation(entreprise, "DG", date, reponses, null);
    }

    @Test
    void le_referentiel_compte_cinq_axes_de_quatre_affirmations() {
        ReferentielMaturite r = service.referentiel();

        assertThat(r.axes()).extracting(AxeMaturite::code)
                .containsExactly("DONNEES", "PILOTAGE", "APPRO", "RITUELS", "TERRAIN");
        assertThat(r.nbQuestions()).isEqualTo(20);
        assertThat(r.echelle()).hasSize(ReferentielMaturite.NOTE_MAX + 1);
        assertThat(r.axes()).allSatisfy(a -> assertThat(a.levier()).isNotBlank());
    }

    @Test
    void chaque_axe_est_la_moyenne_de_ses_notes_ramenee_sur_cent() {
        // Données : 4 + 3 + 2 + 1 = 10 sur 16 → 62,5 ; Pilotage : 0 → 0 ; Rituels : une seule réponse, 2/4 → 50.
        Map<String, Integer> r = new HashMap<>(Map.of("D1", 4, "D2", 3, "D3", 2, "D4", 1, "R1", 2));
        r.putAll(axe("PILOTAGE", 0));

        ResultatMaturite res = service.enregistrer(saisie("Acme", JOUR, r));

        assertThat(res.axes()).extracting(ResultatMaturite.ScoreAxe::score)
                .containsExactly(62.5, 0.0, null, 50.0, null);
        assertThat(res.axes().get(3).nbReponses()).isEqualTo(1);
        // Global : moyenne des trois axes renseignés = (62,5 + 0 + 50) / 3 = 37,5 → réactif.
        assertThat(res.scoreGlobal()).isCloseTo(37.5, within(1e-9));
        assertThat(res.niveau()).isEqualTo(NiveauMaturite.REACTIF);
        assertThat(res.nbReponses()).isEqualTo(9);
        assertThat(res.nbQuestions()).isEqualTo(20);
        // Priorités : axes sous 60, du plus faible au moins faible ; Données (62,5) n'en est pas.
        assertThat(res.priorites()).containsExactly("PILOTAGE", "RITUELS");
        assertThat(res.precedente()).isNull();
    }

    @Test
    void le_niveau_suit_les_seuils_du_score_global() {
        assertThat(NiveauMaturite.de(0)).isEqualTo(NiveauMaturite.INITIAL);
        assertThat(NiveauMaturite.de(19.99)).isEqualTo(NiveauMaturite.INITIAL);
        assertThat(NiveauMaturite.de(20)).isEqualTo(NiveauMaturite.REACTIF);
        assertThat(NiveauMaturite.de(59.9)).isEqualTo(NiveauMaturite.STRUCTURE);
        assertThat(NiveauMaturite.de(60)).isEqualTo(NiveauMaturite.PILOTE);
        assertThat(NiveauMaturite.de(100)).isEqualTo(NiveauMaturite.EXEMPLAIRE);
    }

    @Test
    void trois_priorites_au_plus() {
        Map<String, Integer> r = new HashMap<>();
        r.putAll(axe("DONNEES", 1));
        r.putAll(axe("PILOTAGE", 0));
        r.putAll(axe("APPRO", 2));
        r.putAll(axe("RITUELS", 1));
        r.putAll(axe("TERRAIN", 4));

        ResultatMaturite res = service.enregistrer(saisie("Acme", JOUR, r));

        // Égalité Données / Rituels (25) : l'ordre du référentiel départage.
        assertThat(res.priorites()).containsExactly("PILOTAGE", "DONNEES", "RITUELS");
    }

    @Test
    void se_compare_a_l_evaluation_precedente_de_la_meme_entreprise() {
        ResultatMaturite ancienne = service.enregistrer(saisie("Acme", JOUR.minusMonths(6), axe("DONNEES", 1)));
        service.enregistrer(saisie("Autre", JOUR.minusMonths(1), axe("DONNEES", 4)));
        Map<String, Integer> r = new HashMap<>(axe("DONNEES", 3));
        r.putAll(axe("RITUELS", 2));

        ResultatMaturite recente = service.enregistrer(saisie("  ACME ", JOUR, r));

        assertThat(recente.precedente().id()).isEqualTo(ancienne.evaluation().id());
        assertThat(recente.precedente().scoreGlobal()).isEqualTo(25.0);
        assertThat(recente.axes().getFirst().scorePrecedent()).isEqualTo(25.0);
        assertThat(recente.axes().get(3).scorePrecedent()).isNull();
        // La plus récente d'abord ; l'ancienne n'a pas de précédente.
        assertThat(service.lister()).extracting(x -> x.evaluation().entreprise())
                .containsExactly("ACME", "Autre", "Acme");
        assertThat(service.obtenir(ancienne.evaluation().id()).precedente()).isNull();
    }

    @Test
    void modifier_garde_la_date_et_la_creation() {
        ResultatMaturite e = service.enregistrer(saisie("Acme", null, axe("DONNEES", 1)));
        assertThat(e.evaluation().date()).isEqualTo(JOUR);

        ResultatMaturite m = service.modifier(e.evaluation().id(),
                new SaisieEvaluation("Acme", "DAF", null, axe("DONNEES", 2), "Revu avec le DAF"));

        assertThat(m.evaluation().date()).isEqualTo(JOUR);
        assertThat(m.evaluation().creeLe()).isEqualTo(e.evaluation().creeLe());
        assertThat(m.evaluation().repondant()).isEqualTo("DAF");
        assertThat(m.axes().getFirst().score()).isEqualTo(50.0);
        service.supprimer(m.evaluation().id());
        assertThat(service.lister()).isEmpty();
    }

    @Test
    void une_affirmation_sans_reponse_est_laissee_de_cote() {
        Map<String, Integer> r = new HashMap<>();
        r.put("D1", 4);
        r.put("D2", null);

        ResultatMaturite res = service.enregistrer(saisie("Acme", JOUR, r));

        assertThat(res.evaluation().reponses()).containsOnlyKeys("D1");
        assertThat(res.axes().getFirst().score()).isEqualTo(100.0);
    }

    @Test
    void refuse_les_reponses_hors_referentiel_ou_hors_echelle() {
        assertThatThrownBy(() -> service.enregistrer(saisie("Acme", JOUR, Map.of("X9", 2))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("inconnue");
        assertThatThrownBy(() -> service.enregistrer(saisie("Acme", JOUR, Map.of("D1", 5))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("hors échelle");
        assertThatThrownBy(() -> service.enregistrer(saisie("Acme", JOUR, Map.of("D1", -1))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("hors échelle");
        assertThatThrownBy(() -> service.enregistrer(saisie("Acme", JOUR, Map.of())))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("au moins une");
        assertThatThrownBy(() -> service.enregistrer(saisie("x".repeat(EvaluationMaturite.LONGUEUR_NOM_MAX + 1), JOUR,
                Map.of("D1", 1)))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("trop long");
        assertThatThrownBy(() -> service.enregistrer(new SaisieEvaluation("Acme", null, JOUR, Map.of("D1", 1),
                "x".repeat(EvaluationMaturite.LONGUEUR_COMMENTAIRE_MAX + 1))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Commentaire");
        assertThatThrownBy(() -> service.obtenir("maturite-inconnue"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("introuvable");
        assertThatThrownBy(() -> service.supprimer("../../etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void l_exemple_d_un_secteur_porte_son_nom() {
        service.amorcerExemple(com.koob.domaine.modele.exemple.SecteurExemple.AGROALIMENTAIRE);
        assertThat(service.lister()).hasSize(2).allSatisfy(r -> assertThat(r.evaluation().entreprise())
                .isEqualTo("Exemple · Agroalimentaire, plats cuisinés"));
    }

    @Test
    void l_exemple_montre_un_progres_en_six_mois() {
        assertThat(service.amorcerExemple()).isEqualTo(2);
        assertThat(service.amorcerExemple()).isZero();
        assertThat(service.lister()).allSatisfy(r -> assertThat(r.evaluation().entreprise())
                .isEqualTo("Exemple · Mécanique de précision"));

        ResultatMaturite recente = service.lister().getFirst();
        // Il y a six mois : 25 → réactif ; aujourd'hui : (68,75 × 3 + 62,5 + 31,25) / 5 = 60 → piloté.
        assertThat(recente.precedente().scoreGlobal()).isCloseTo(25.0, within(1e-9));
        assertThat(recente.scoreGlobal()).isCloseTo(60.0, within(1e-9));
        assertThat(recente.niveau()).isEqualTo(NiveauMaturite.PILOTE);
        assertThat(recente.priorites()).containsExactly("TERRAIN");
        assertThat(recente.nbReponses()).isEqualTo(20);
    }

    @Test
    void un_code_de_reponses_s_importe_une_seule_fois() {
        String code = CodeReponses.encoder(new SaisieEvaluation(" Acme ", "DG", JOUR, axe("APPRO", 2), "À distance"));

        ImportReponses premier = service.importer("Bonjour,\nmes réponses :\n" + code + "\nMerci");
        assertThat(premier.dejaImportee()).isFalse();
        assertThat(premier.resultat().scoreGlobal()).isEqualTo(50.0);
        assertThat(premier.resultat().evaluation().entreprise()).isEqualTo("Acme");

        ImportReponses second = service.importer(code);
        assertThat(second.dejaImportee()).isTrue();
        assertThat(second.resultat().evaluation().id()).isEqualTo(premier.resultat().evaluation().id());
        assertThat(service.lister()).hasSize(1);

        // Une autre réponse de la même entreprise est une nouvelle évaluation, comparée à la première.
        ImportReponses autre = service.importer(CodeReponses.encoder(
                new SaisieEvaluation("ACME", "DG", JOUR.plusDays(1), axe("APPRO", 4), null)));
        assertThat(autre.dejaImportee()).isFalse();
        assertThat(autre.resultat().precedente().scoreGlobal()).isEqualTo(50.0);
    }

    @Test
    void un_code_aux_reponses_invalides_est_refuse_comme_une_saisie() {
        assertThatThrownBy(() -> service.importer(CodeReponses.encoder(
                new SaisieEvaluation("Acme", null, JOUR, Map.of("Z9", 2), null))))
                .hasMessageContaining("Affirmation inconnue");
        assertThatThrownBy(() -> service.importer(CodeReponses.encoder(
                new SaisieEvaluation("Acme", null, JOUR, Map.of("D1", 7), null))))
                .hasMessageContaining("Note hors échelle");
        assertThatThrownBy(() -> service.importer(CodeReponses.encoder(
                new SaisieEvaluation("x".repeat(200), null, JOUR, Map.of("D1", 2), null))))
                .hasMessageContaining("Nom trop long");
        assertThat(service.lister()).isEmpty();
    }
}
