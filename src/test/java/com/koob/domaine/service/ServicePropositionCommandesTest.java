package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.Calendrier;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.commande.AjustementProposition;
import com.koob.domaine.modele.commande.LigneProposition;
import com.koob.domaine.modele.commande.OptionsProposition;
import com.koob.domaine.modele.commande.PropositionCommandes;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.ConventionSigne;
import com.koob.domaine.modele.mapping.FormatNombre;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.MappingIntrouvableException;
import com.koob.domaine.modele.mapping.SourceChamp;
import com.koob.domaine.modele.organisation.AffectationArticle;
import com.koob.domaine.modele.organisation.Organisation;
import com.koob.domaine.modele.pilotage.Action;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ServicePropositionCommandesTest {

    private static final LocalDate DU = LocalDate.of(2025, 1, 6);
    /** Un vendredi. */
    private static final LocalDate AU = LocalDate.of(2025, 6, 27);

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final Doublures.CommandesOuvertes commandes = new Doublures.CommandesOuvertes();
    private final ServicePilotageTest.MemoireOrganisation organisation = new ServicePilotageTest.MemoireOrganisation();
    private final Doublures.Depot mappings = new Doublures.Depot(mappingSap());
    private final ServiceAnalyse analyse = new ServiceAnalyse(entrepot);
    private final ServicePropositionCommandes service =
            new ServicePropositionCommandes(analyse, entrepot, commandes, organisation, mappings);
    private final List<Article> articles = new ArrayList<>();
    private final List<MouvementStock> mouvements = new ArrayList<>();

    /**
     * Consommation de 10 par jour ouvré, délai de 7 jours calendaires (5 ouvrés) : point de commande 10 × 5 = 50,
     * plus le stock de sécurité (faible : seuls les mois inégaux en jours ouvrés font varier la demande mensuelle).
     */
    private void article(String code, String stock, BigDecimal minimum, BigDecimal multiple, BigDecimal parPalette) {
        articles.add(new Article(code, "1000", "Article " + code, "PC", "F", BigDecimal.TEN, new BigDecimal(stock), 7,
                null, null, parPalette, null, minimum, multiple));
        for (LocalDate d = DU; !d.isAfter(AU); d = d.plusDays(1)) {
            if (d.getDayOfWeek().getValue() <= 5) {
                mouvements.add(new MouvementStock(code, "1000", "MAG1", d, TypeMouvement.CONSOMMATION, "x",
                        BigDecimal.valueOf(-10)));
            }
        }
    }

    private ParametresAnalyse parametres() {
        entrepot.remplacer(articles, mouvements);
        return ParametresAnalyse.parDefaut().avecCalendrier(Calendrier.AUCUN);
    }

    private static LigneProposition ligne(PropositionCommandes p, String code) {
        return p.lignes().stream().filter(l -> l.code().equals(code)).findFirst().orElseThrow();
    }

    private static Mapping mappingSap() {
        Map<ChampCible, SourceChamp> champs = new LinkedHashMap<>();
        champs.put(ChampCible.ARTICLE_CODE, SourceChamp.colonne("Article"));
        champs.put(ChampCible.ARTICLE_SITE, SourceChamp.colonne("Division"));
        champs.put(ChampCible.ARTICLE_UNITE, SourceChamp.colonne("UQB"));
        champs.put(ChampCible.ARTICLE_PRIX, SourceChamp.colonne("Prix"));
        return new Mapping("sap", "SAP", null, false, champs, "dd.MM.yyyy", Map.of(), null, ConventionSigne.SIGNEE,
                Set.of(), false, FormatNombre.VIRGULE_DECIMALE);
    }

    // ---------------------------------------------------------------- contraintes du fournisseur

    @Test
    void le_minimum_puis_le_multiple_s_appliquent_dans_cet_ordre() {
        List<String> notes = new ArrayList<>();
        double q = ServicePropositionCommandes.quantite(130, 200.0, 48.0, null, OptionsProposition.parDefaut(), true, notes);

        assertThat(q).isEqualTo(240);           // 200 → 5 × 48
        assertThat(notes).containsExactly("minimum de commande 200", "multiple de 48");
    }

    @Test
    void la_palette_n_est_completee_que_si_l_ajout_reste_dans_la_tolerance() {
        OptionsProposition dixPourCent = OptionsProposition.parDefaut();
        List<String> notes = new ArrayList<>();
        assertThat(ServicePropositionCommandes.quantite(460, null, null, 500.0, dixPourCent, true, notes)).isEqualTo(500);
        assertThat(notes).containsExactly("complété à 1 palette(s)");

        notes.clear();
        assertThat(ServicePropositionCommandes.quantite(400, null, null, 500.0, dixPourCent, true, notes)).isEqualTo(400);
        assertThat(notes).isEmpty();

        // 2 palettes de 500 pour 980 : 20 de plus, sous les 98 tolérés
        assertThat(ServicePropositionCommandes.quantite(980, null, null, 500.0, dixPourCent, true, notes)).isEqualTo(1000);
    }

    @Test
    void la_palette_n_est_pas_completee_si_elle_casse_le_multiple_ou_si_l_option_est_coupee() {
        OptionsProposition large = new OptionsProposition(0, true, 0.25, true);
        List<String> notes = new ArrayList<>();
        // 240 en multiples de 48 ; palette de 250 : pas un multiple de 48
        assertThat(ServicePropositionCommandes.quantite(240, null, 48.0, 250.0, large, true, notes)).isEqualTo(240);
        // palette de 288 = 6 × 48 : 48 ajoutés, sous les 60 tolérés
        assertThat(ServicePropositionCommandes.quantite(240, null, 48.0, 288.0, large, true, notes)).isEqualTo(288);

        OptionsProposition sansPalette = new OptionsProposition(0, false, 0.25, true);
        assertThat(ServicePropositionCommandes.quantite(460, null, null, 500.0, sansPalette, true, new ArrayList<>()))
                .isEqualTo(460);
    }

    @Test
    void les_unites_qui_se_comptent_sont_arrondies_a_l_entier_superieur() {
        OptionsProposition o = OptionsProposition.parDefaut();
        assertThat(ServicePropositionCommandes.quantite(12.3, null, null, null, o, true, new ArrayList<>())).isEqualTo(13);
        assertThat(ServicePropositionCommandes.quantite(12.3, null, null, null, o, false, new ArrayList<>()))
                .isCloseTo(12.3, within(1e-9));
        assertThat(ServicePropositionCommandes.quantite(629.31785, null, null, null, o, false, new ArrayList<>()))
                .isCloseTo(629.318, within(1e-9));
    }

    @Test
    void les_options_sont_bornees() {
        OptionsProposition o = new OptionsProposition(500, true, -1, true);
        assertThat(o.horizonJours()).isEqualTo(OptionsProposition.HORIZON_MAX);
        assertThat(o.tolerancePalette()).isZero();
        assertThat(new OptionsProposition(-3, true, 7, true).horizonJours()).isZero();
        assertThat(new OptionsProposition(0, true, 7, true).tolerancePalette()).isEqualTo(1);
        assertThat(new OptionsProposition(0, true, Double.NaN, true).tolerancePalette()).isZero();
    }

    // ---------------------------------------------------------------- proposition

    @Test
    void propose_l_article_passe_sous_son_point_de_commande_en_lots_entiers() {
        article("P", "30", null, null, null);
        article("Q", "5000", null, null, null);   // largement couvert

        PropositionCommandes p = service.proposer(parametres(), OptionsProposition.parDefaut());

        assertThat(p.dateDonnees()).isEqualTo(AU);
        assertThat(p.lignes()).extracting(LigneProposition::code).containsExactly("P");
        LigneProposition l = ligne(p, "P");
        assertThat(l.pointCommande()).isCloseTo(50 + l.stockSecurite(), within(1e-6));
        assertThat(l.stockSecurite()).isLessThan(30);
        assertThat(l.position()).isEqualTo(30);
        assertThat(l.besoin()).isEqualTo(l.lot() * (Math.floor((l.pointCommande() - 30) / l.lot()) + 1));
        assertThat(l.quantite()).isEqualTo(l.besoin());
        assertThat(l.valeur()).isCloseTo(l.quantite() * 10, within(1e-6));
        assertThat(l.dateCommande()).isEqualTo(AU);
        assertThat(l.dateLivraison()).isEqualTo(LocalDate.of(2025, 7, 4));   // 5 jours ouvrés après
        assertThat(l.urgente()).isFalse();
        assertThat(l.palettes()).isNull();
        assertThat(p.valeurTotale()).isCloseTo(l.valeur(), within(1e-6));
        assertThat(p.fournisseurs()).singleElement().satisfies(f -> {
            assertThat(f.fournisseur()).isEqualTo(ServicePropositionCommandes.SANS_FOURNISSEUR);
            assertThat(f.nbLignes()).isEqualTo(1);
            assertThat(f.palettes()).isNull();
        });
    }

    @Test
    void un_stock_epuise_est_urgent_et_passe_en_tete() {
        article("A", "40", null, null, null);
        article("B", "0", null, null, null);

        PropositionCommandes p = service.proposer(parametres(), OptionsProposition.parDefaut());

        assertThat(p.lignes()).extracting(LigneProposition::code).containsExactly("B", "A");
        assertThat(ligne(p, "B").urgente()).isTrue();
        assertThat(p.nbUrgentes()).isEqualTo(1);
    }

    @Test
    void respecte_minimum_multiple_et_palette_de_l_article() {
        // Minimum 1 000, multiple 120 → 1 080 ; palette de 1 200 : 120 ajoutés, sous les 10 % (108) ? non → reste 1 080
        article("M", "10", new BigDecimal("1000"), new BigDecimal("120"), new BigDecimal("1200"));

        LigneProposition l = ligne(service.proposer(parametres(), OptionsProposition.parDefaut()), "M");

        assertThat(l.minimumCommande()).isEqualTo(1000);
        assertThat(l.multipleCommande()).isEqualTo(120);
        assertThat(l.quantite() % 120).isZero();
        assertThat(l.quantite()).isGreaterThanOrEqualTo(1000);
        assertThat(l.palettes()).isCloseTo(l.quantite() / 1200, within(1e-9));

        // Avec 15 % de tolérance, la palette complète l'emporte
        LigneProposition large = ligne(service.proposer(parametres(), new OptionsProposition(0, true, 0.15, true)), "M");
        assertThat(large.quantite()).isEqualTo(1200);
        assertThat(large.palettes()).isEqualTo(1);
        assertThat(large.contraintes()).last().isEqualTo("complété à 1 palette(s)");
    }

    @Test
    void les_commandes_ouvertes_comptent_dans_la_position() {
        article("P", "30", null, null, null);
        commandes.commandes = List.of(
                new CommandeOuverte("P", "1000", "ACME", "45001", "10", new BigDecimal("60"), AU.minusDays(2), null),
                new CommandeOuverte("P", "1000", "ACME", "45002", "10", new BigDecimal("40"), AU.plusDays(5), null));
        ParametresAnalyse p = parametres();

        // Position 30 + 100 = 130, au-dessus du point de commande : rien à commander aujourd'hui
        PropositionCommandes sansHorizon = service.proposer(p, OptionsProposition.parDefaut());
        assertThat(sansHorizon.commandesOuvertesConnues()).isTrue();
        assertThat(sansHorizon.lignes()).isEmpty();

        // Avec un horizon de 10 jours, la commande est anticipée : (130 − point de commande) / 10 jours ouvrés plus tard
        LigneProposition l = ligne(service.proposer(p, new OptionsProposition(10, true, 0.1, true)), "P");
        assertThat(l.enCommande()).isEqualTo(100);
        assertThat(l.commandesEnRetard()).isEqualTo(1);
        assertThat(l.position()).isEqualTo(130);
        int jours = (int) Math.floor((130 - l.pointCommande()) / 10);
        assertThat(l.dateCommande()).isEqualTo(JoursOuvres.SEMAINE.plus(AU, jours));
        assertThat(l.dateCommande()).isAfter(AU);
        assertThat(l.besoin()).isEqualTo(l.lot());

        // Sans compter les commandes ouvertes, l'article est à commander aujourd'hui
        PropositionCommandes ignorees = service.proposer(p, new OptionsProposition(0, true, 0.1, false));
        assertThat(ignorees.commandesOuvertesConnues()).isFalse();
        assertThat(ligne(ignorees, "P").enCommande()).isZero();
    }

    @Test
    void reprend_l_approvisionneur_du_referentiel_et_ignore_les_articles_sans_consommation() {
        article("P", "0", null, null, null);
        articles.add(new Article("D", "1000", "Dormant", "PC", "F", BigDecimal.ONE, BigDecimal.TEN, 7, null, null));
        mouvements.add(new MouvementStock("D", "1000", "MAG1", DU, TypeMouvement.RECEPTION, "x", BigDecimal.TEN));
        organisation.organisation = new Organisation(
                List.of(new AffectationArticle("P", "1000", "Julie", null, null, null)), List.of());

        PropositionCommandes p = service.proposer(parametres(), null);

        assertThat(p.options()).isEqualTo(OptionsProposition.parDefaut());
        assertThat(p.lignes()).extracting(LigneProposition::code).containsExactly("P");
        assertThat(ligne(p, "P").approvisionneur()).isEqualTo("Julie");
    }

    // ---------------------------------------------------------------- export ERP

    @Test
    void exporte_au_format_du_mapping_avec_les_ajustements() {
        article("P", "30", null, null, null);
        article("R", "0", null, null, null);
        article("S", "20", null, null, null);
        ParametresAnalyse p = parametres();
        LigneProposition r = ligne(service.proposer(p, null), "R");

        ExportErp export = service.exporter(p, null, "sap", List.of(
                new AjustementProposition("P", "1000", 0),          // retirée
                new AjustementProposition("S", "1000", 12.5)));     // corrigée

        assertThat(export.nomFichier()).isEqualTo("koob-commandes-2025-06-27-sap.csv");
        String[] lignes = export.contenu().split("\r\n");
        assertThat(lignes[0]).isEqualTo("Article;Division;Fournisseur;Quantité;UQB;Date de commande;Date de livraison;Prix;Valeur");
        assertThat(lignes).hasSize(3);
        assertThat(lignes[1]).isEqualTo("R;1000;;" + CsvErp.nombre(r.quantite(), FormatNombre.VIRGULE_DECIMALE)
                + ";PC;27.06.2025;04.07.2025;10;" + CsvErp.nombre(r.quantite() * 10, FormatNombre.VIRGULE_DECIMALE));
        assertThat(lignes[2]).isEqualTo("S;1000;;12,5;PC;27.06.2025;04.07.2025;10;125");
    }

    @Test
    void refuse_un_mapping_inconnu_ou_une_proposition_vide() {
        article("Q", "5000", null, null, null);
        ParametresAnalyse p = parametres();

        assertThatThrownBy(() -> service.exporter(p, null, "inconnu", null))
                .isInstanceOf(MappingIntrouvableException.class);
        assertThatThrownBy(() -> service.exporter(p, null, "sap", null))
                .hasMessageContaining("Aucune ligne à commander");
    }

    @Test
    void les_dates_suivent_le_motif_du_mapping_et_les_cellules_sont_protegees() {
        Mapping iso = new Mapping("iso", null, null, false, Map.of(), null, Map.of(), null, null, Set.of(), false, null);
        Mapping invalide = new Mapping("x", null, null, false, Map.of(), "yyyy-MM-dd'T", Map.of(), null, null, Set.of(),
                false, null);
        assertThat(CsvErp.date(AU, iso)).isEqualTo("2025-06-27");
        assertThat(CsvErp.date(null, iso)).isEmpty();
        assertThat(CsvErp.date(AU, invalide)).isEqualTo("2025-06-27");
        assertThat(CsvErp.cellule("=HYPERLINK()")).isEqualTo("'=HYPERLINK()");
        assertThat(CsvErp.cellule("a;b")).isEqualTo("\"a;b\"");
        assertThat(CsvErp.cellule(null)).isEmpty();
    }

    // ---------------------------------------------------------------- pilotage

    @Test
    void le_pilotage_ne_recommande_pas_ce_qui_est_deja_en_commande() {
        article("P", "30", null, null, null);
        commandes.commandes = List.of(
                new CommandeOuverte("P", "1000", "ACME", "45001", "10", new BigDecimal("500"), AU.plusDays(3), null));
        ServicePilotage pilotage = new ServicePilotage(analyse, organisation, commandes);

        var plan = pilotage.planAppro(parametres(), 10);

        var s = plan.suggestions().getFirst();
        assertThat(plan.commandesOuvertesConnues()).isTrue();
        assertThat(s.stock()).isEqualTo(30);
        assertThat(s.enCommande()).isEqualTo(500);
        assertThat(s.action()).isNotIn(Action.URGENT, Action.COMMANDER);
        assertThat(s.motif()).doesNotContain("Point de commande atteint");
    }
}
