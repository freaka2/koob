package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.reseau.ArticleMutualise;
import com.koob.domaine.modele.reseau.DiagnosticReseau;
import com.koob.domaine.modele.reseau.Dimensionnement;
import com.koob.domaine.modele.reseau.ParametresSurface;
import com.koob.domaine.modele.reseau.IndicateursSite;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ServiceReseauTest {

    private static final LocalDate DU = LocalDate.of(2025, 1, 6);
    private static final LocalDate AU = LocalDate.of(2025, 6, 29); // 25 semaines pleines

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final ServiceReseau service = new ServiceReseau(new ServiceAnalyse(entrepot), entrepot);
    private final List<Article> articles = new ArrayList<>();
    private final List<MouvementStock> mouvements = new ArrayList<>();

    private void article(String code, String site) {
        articles.add(new Article(code, site, code, "PC", "F", BigDecimal.TEN, new BigDecimal("500"), 14, null, null));
    }

    private void mvt(String code, String site, LocalDate d, TypeMouvement type, double q) {
        mouvements.add(new MouvementStock(code, site, "MAG", d, type, "x", BigDecimal.valueOf(q)));
    }

    /** Une sortie le lundi de chaque semaine, d'une quantité qui dépend de la parité de la semaine. */
    private void demandeHebdo(String code, String site, double semainePaire, double semaineImpaire) {
        int semaine = 0;
        for (LocalDate d = DU; !d.isAfter(AU); d = d.plusWeeks(1)) {
            mvt(code, site, d, TypeMouvement.CONSOMMATION, -(semaine++ % 2 == 0 ? semainePaire : semaineImpaire));
        }
    }

    private DiagnosticReseau diagnostiquer() {
        entrepot.remplacer(articles, mouvements);
        ParametresAnalyse d = ParametresAnalyse.parDefaut();
        return service.diagnostiquer(new ParametresAnalyse(d.critere(), d.classesAbc(), d.classesXyz(),
                com.koob.domaine.modele.analyse.Parametrage.MailleTemps.SEMAINE, DU, AU, 0.2, 50, 14, java.util.Map.of(), false, null, null)); // taux de service 95 % partout
    }

    private static ArticleMutualise mutualise(DiagnosticReseau r, String code) {
        return r.mutualisation().articles().stream().filter(a -> a.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void des_demandes_qui_se_compensent_entre_sites_divisent_le_stock_de_securite() {
        // Sites 1 et 2 en alternance : la demande cumulée est constante, plus aucun aléa à couvrir.
        article("ALT", "1");
        article("ALT", "2");
        demandeHebdo("ALT", "1", 100, 0);
        demandeHebdo("ALT", "2", 0, 100);

        ArticleMutualise a = mutualise(diagnostiquer(), "ALT");

        assertThat(a.sites()).containsExactly("1", "2");
        assertThat(a.correlationMoyenne()).isCloseTo(-1, within(1e-9));
        assertThat(a.securiteDecentralisee()).isPositive();
        assertThat(a.securiteCentralisee()).isCloseTo(0, within(1e-9));
        assertThat(a.gainValeur()).isPositive();
    }

    @Test
    void des_demandes_identiques_ne_gagnent_que_sur_le_stock_de_cycle() {
        article("PAR", "1");
        article("PAR", "2");
        demandeHebdo("PAR", "1", 100, 20);
        demandeHebdo("PAR", "2", 100, 20);

        DiagnosticReseau r = diagnostiquer();
        ArticleMutualise a = mutualise(r, "PAR");

        assertThat(a.correlationMoyenne()).isCloseTo(1, within(1e-9));
        // Même aléa, même délai, même taux de service : σ(cumul) = σ1 + σ2, la sécurité ne baisse pas.
        assertThat(a.securiteCentralisee()).isCloseTo(a.securiteDecentralisee(), within(1e-6));
        // Stock de cycle : une quantité économique √2 fois plus grande au lieu de deux.
        double cycleDec = r.mutualisation().cycleDecentraliseValeur();
        assertThat(r.mutualisation().cycleCentraliseValeur()).isCloseTo(cycleDec / Math.sqrt(2), within(1e-6));
        assertThat(r.mutualisation().gainPossessionAn()).isCloseTo(r.mutualisation().gainStockMoyenValeur() * 0.2, within(1e-9));
    }

    @Test
    void decrit_chaque_site_et_ignore_les_references_mono_site() {
        article("SEUL", "1");
        article("DUO", "1");
        article("DUO", "2");
        demandeHebdo("SEUL", "1", 10, 10);
        demandeHebdo("DUO", "1", 10, 30);
        demandeHebdo("DUO", "2", 5, 5);
        mvt("DUO", "2", DU, TypeMouvement.TRANSFERT, 50);

        DiagnosticReseau r = diagnostiquer();

        assertThat(r.mutualisation().articles()).extracting(ArticleMutualise::code).containsExactly("DUO");
        assertThat(r.sites()).extracting(IndicateursSite::site).containsExactly("1", "2");
        IndicateursSite site1 = r.sites().getFirst();
        IndicateursSite site2 = r.sites().get(1);
        assertThat(site1.nbArticles()).isEqualTo(2);
        assertThat(site1.nbArticlesPartages()).isEqualTo(1);
        assertThat(site1.valeurStock()).isEqualTo(2 * 500 * 10);
        assertThat(site1.couvertureJours()).isPositive();
        assertThat(site1.partTransferts()).isZero();
        assertThat(site2.partTransferts()).isCloseTo(1.0 / 26, within(1e-9));
    }

    @Test
    void convertit_le_stock_en_positions_palettes_et_en_surface() {
        // PAL : 100 par palette ; VOL : 2 l l'unité, palette utile 1 000 × 0,8 = 800 l ; INCONNU : rien.
        articles.add(new Article("PAL", "1", "PAL", "PC", "F", BigDecimal.TEN, new BigDecimal("250"), 14, null, null,
                new BigDecimal("100"), null));
        articles.add(new Article("VOL", "1", "VOL", "PC", "F", BigDecimal.ONE, new BigDecimal("400"), 14, null, null,
                null, new BigDecimal("2")));
        articles.add(new Article("INCONNU", "1", "INCONNU", "PC", "F", BigDecimal.ONE, new BigDecimal("30"), 14, null, null));
        demandeHebdo("PAL", "1", 50, 50);
        demandeHebdo("VOL", "1", 40, 40);
        demandeHebdo("INCONNU", "1", 5, 5);
        entrepot.remplacer(articles, mouvements);
        ParametresAnalyse d = ParametresAnalyse.parDefaut();
        var reglages = new ParametresAnalyse(d.critere(), d.classesAbc(), d.classesXyz(),
                com.koob.domaine.modele.analyse.Parametrage.MailleTemps.SEMAINE, DU, AU, 0.2, 50, 14, java.util.Map.of(), false, null, null);
        var surfaces = new ParametresSurface(ParametresSurface.BaseDimensionnement.STOCK_MAX, 1000, 0.8, 2.5, 4, 1, 60);

        Dimensionnement r = service.dimensionner(reglages, surfaces);

        Dimensionnement.SurfaceSite site = r.sites().getFirst();
        assertThat(site.nbArticles()).isEqualTo(3);
        assertThat(site.nbNonDimensionnes()).isEqualTo(1);
        assertThat(site.valeurNonDimensionnee()).isEqualTo(30);
        // Stock le plus haut atteint : le stock initial reconstitué (250 + 25 × 50 pour PAL, 400 + 25 × 40 pour VOL).
        double palPal = Math.ceil((250 + 25 * 50) / 100.0);
        double palVol = Math.ceil((400 + 25 * 40) * 2 / 800.0);
        assertThat(site.positionsActuelles()).isEqualTo(palPal + palVol);
        assertThat(site.surfaceActuelle()).isCloseTo((palPal + palVol) / 4 * 2.5, within(1e-9));
        assertThat(site.positionsMagasinCible()).isLessThan(site.positionsActuelles());
        assertThat(r.total().surfaceActuelle()).isEqualTo(site.surfaceActuelle());
        assertThat(r.gainSurfaceAn()).isCloseTo((site.surfaceActuelle() - site.surfaceCible()) * 60, within(1e-9));
    }
}
