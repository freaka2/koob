package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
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
}
