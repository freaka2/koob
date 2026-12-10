package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.historique.EvolutionAnalyse;
import com.koob.domaine.modele.historique.PhotoArticles;
import com.koob.domaine.modele.historique.PointHistorique;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ServiceHistoriqueTest {

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final Doublures.Historique depot = new Doublures.Historique();
    private final MutableClock horloge = new MutableClock(Instant.parse("2026-01-15T10:00:00Z"));
    private final ServiceHistorique service = new ServiceHistorique(depot, entrepot,
            new ServiceAnalyse(entrepot, new Doublures.Receptions()), new ServiceQualite(entrepot), horloge);

    /** Une année d'activité : 100 reçus en janvier, 10 consommés chaque mois, stock final {@code stock}. */
    private void charger(int annee, double stock) {
        List<Article> articles = List.of(new Article("A1", "1000", "Article A1", "PC", "F", new BigDecimal("10"),
                BigDecimal.valueOf(stock), 20, new BigDecimal("5"), new BigDecimal("100")));
        List<MouvementStock> mouvements = new ArrayList<>();
        mouvements.add(new MouvementStock("A1", "1000", "MAG1", LocalDate.of(annee, 1, 2), TypeMouvement.RECEPTION,
                "x", new BigDecimal("100")));
        for (int mois = 1; mois <= 12; mois++) {
            mouvements.add(new MouvementStock("A1", "1000", "MAG1", LocalDate.of(annee, mois, 20),
                    TypeMouvement.CONSOMMATION, "x", new BigDecimal("-10")));
        }
        entrepot.remplacer(articles, mouvements);
    }

    @Test
    void sans_donnees_rien_n_est_photographie() {
        assertThat(service.photographier()).isEmpty();
        assertThat(service.lister()).isEmpty();
    }

    @Test
    void photographie_les_indicateurs_cles_de_l_extraction() {
        charger(2025, 50);

        PointHistorique point = service.photographier().orElseThrow();

        assertThat(point.id()).isEqualTo("2025-01-02-2025-12-20-1-13");
        assertThat(point.importeLe()).isEqualTo(Instant.parse("2026-01-15T10:00:00Z"));
        assertThat(point.du()).isEqualTo(LocalDate.of(2025, 1, 2));
        assertThat(point.au()).isEqualTo(LocalDate.of(2025, 12, 20));
        assertThat(point.nbArticles()).isEqualTo(1);
        assertThat(point.nbMouvements()).isEqualTo(13);
        assertThat(point.valeurStock()).isEqualTo(500.0);
        assertThat(point.scoreQualite()).isBetween(0, 100);
        assertThat(point.niveauQualite()).isNotBlank();
        assertThat(service.lister()).containsExactly(point);
    }

    @Test
    void reimporter_la_meme_extraction_met_le_point_a_jour_sans_doublon() {
        charger(2025, 50);
        service.photographier();
        horloge.instant = Instant.parse("2026-01-16T10:00:00Z");

        service.photographier();

        assertThat(service.lister()).singleElement()
                .extracting(PointHistorique::importeLe).isEqualTo(Instant.parse("2026-01-16T10:00:00Z"));
    }

    @Test
    void les_points_sont_classes_par_periode_couverte_puis_effaces() {
        charger(2025, 50);
        service.photographier();
        charger(2024, 80);
        service.photographier();

        assertThat(service.lister()).extracting(p -> p.au().getYear()).containsExactly(2024, 2025);
        assertThat(service.lister()).extracting(PointHistorique::valeurStock).containsExactly(800.0, 500.0);

        service.effacer();

        assertThat(service.lister()).isEmpty();
    }

    private static final class MutableClock extends Clock {
        Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private static PointHistorique point(String du, String au, int nbArticles, int nbMouvements, double valeur) {
        return new PointHistorique(PointHistorique.identifiant(LocalDate.parse(du), LocalDate.parse(au), nbArticles,
                nbMouvements), Instant.parse("2026-01-15T10:00:00Z"), LocalDate.parse(du), LocalDate.parse(au),
                nbArticles, nbMouvements, valeur, 0, 0, 0, 0, 0, null, null, 80, "BON");
    }

    @Test
    void la_photographie_garde_l_etat_de_chaque_article() {
        charger(2025, 50);

        PointHistorique point = service.photographier().orElseThrow();

        PhotoArticles photo = depot.articles(point.id()).orElseThrow();
        assertThat(photo.articles()).singleElement().satisfies(a -> {
            assertThat(a.code()).isEqualTo("A1");
            assertThat(a.valeurStock()).isEqualTo(500.0);
            assertThat(a.dormant()).isFalse();
        });
        service.effacer();
        assertThat(depot.articles(point.id())).isEmpty();
    }

    @Test
    void l_evolution_est_indisponible_sans_deux_imports_photographies() {
        assertThat(service.evolution(null, null).disponible()).isFalse();
        PointHistorique p1 = point("2025-01-01", "2025-06-30", 5, 100, 1000);
        PointHistorique p2 = point("2025-01-01", "2025-07-31", 5, 120, 900);
        depot.enregistrer(p1);
        depot.enregistrer(p2);
        depot.enregistrerArticles(new PhotoArticles(p2.id(), List.of()));

        EvolutionAnalyse e = service.evolution(null, null);

        assertThat(e.disponible()).isFalse();   // l'import précédent date d'avant la photographie par article
        assertThat(e.avant().id()).isEqualTo(p1.id());
        assertThat(e.compteurs()).isEqualTo(EvolutionAnalyse.Compteurs.ZERO);
        assertThat(service.evolution(p2.id(), p2.id()).disponible()).isFalse();
        assertThatThrownBy(() -> service.evolution("inconnu", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void une_derive_demande_une_consommation_significative() {
        assertThat(ComparaisonAnalyses.derive(etat("X", "C", "Z", 5, 0, false), etat("X", "C", "Z", 9, 0, false)))
                .as("moins de 100 € de consommation : négligeable").isFalse();
        assertThat(ComparaisonAnalyses.derive(etat("X", "C", "Z", 100, 0, false), etat("X", "C", "Z", 70, 0, false)))
                .as("-30 % pile : pas au-delà du seuil").isFalse();
        assertThat(ComparaisonAnalyses.derive(etat("X", "C", "Z", 100, 0, false), etat("X", "C", "Z", 69, 0, false)))
                .isTrue();
    }
    // ---------------------------------------------------------------- évolution article par article

    private static PhotoArticles.EtatArticle etat(String code, String abc, String xyz, double conso, double stock, boolean dormant) {
        return new PhotoArticles.EtatArticle(code, "1000", "Article " + code, "F", abc, xyz, 10, conso, conso * 10,
                stock, stock * 10, 0, dormant);
    }

    @Test
    void compare_deux_imports_article_par_article() {
        PointHistorique p1 = point("2025-01-01", "2025-06-30", 5, 100, 1000);
        PointHistorique p2 = point("2025-01-01", "2025-07-31", 5, 120, 900);
        depot.enregistrer(p1);
        depot.enregistrer(p2);
        depot.enregistrerArticles(new PhotoArticles(p1.id(), List.of(
                etat("STABLE", "A", "X", 1000, 50, false),
                etat("MONTE", "B", "Y", 100, 20, false),     // +50 % : dérive, et passe en A
                etat("DORT", "C", "Z", 30, 40, false),        // ne bouge plus
                etat("REVEIL", "C", "Z", 0, 15, true),
                etat("PARTI", "C", "Z", 5, 3, false))));
        depot.enregistrerArticles(new PhotoArticles(p2.id(), List.of(
                etat("STABLE", "A", "X", 1100, 50, false),    // +10 % : pas de dérive
                etat("MONTE", "A", "Y", 150, 20, false),
                etat("DORT", "C", "Z", 0, 40, true),
                etat("REVEIL", "C", "Z", 12, 15, false),
                etat("NOUVEAU", "B", "X", 60, 0, false))));

        EvolutionAnalyse e = service.evolution(null, null);

        assertThat(e.disponible()).isTrue();
        assertThat(e.avant().id()).isEqualTo(p1.id());
        assertThat(e.apres().id()).isEqualTo(p2.id());
        assertThat(e.nbArticlesCommuns()).isEqualTo(4);
        assertThat(e.transitionsAbc()).containsEntry("B", java.util.Map.of("A", 1)).containsEntry("C", java.util.Map.of("C", 2));
        assertThat(e.changementsClasse()).extracting(EvolutionAnalyse.Changement::code).containsExactly("MONTE");
        assertThat(e.derives()).extracting(EvolutionAnalyse.Changement::code).containsExactly("MONTE");
        assertThat(e.derives().get(0).variationConsommation()).isCloseTo(0.5, within(1e-9));
        assertThat(e.nouveauxDormants()).extracting(EvolutionAnalyse.Changement::code).containsExactly("DORT");
        assertThat(e.reveilles()).extracting(EvolutionAnalyse.Changement::code).containsExactly("REVEIL");
        assertThat(e.apparus()).extracting(EvolutionAnalyse.Changement::code).containsExactly("NOUVEAU");
        assertThat(e.disparus()).extracting(EvolutionAnalyse.Changement::code).containsExactly("PARTI");
        assertThat(e.compteurs().nbDerives()).isEqualTo(1);
    }
}
