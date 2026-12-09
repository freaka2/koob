package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.ParametresAnalyse;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.organisation.AffectationArticle;
import com.koob.domaine.modele.organisation.Organisation;
import com.koob.domaine.modele.organisation.PosteTravail;
import com.koob.domaine.modele.pilotage.Action;
import com.koob.domaine.modele.pilotage.PlanAppro;
import com.koob.domaine.modele.pilotage.PlanAtelier;
import com.koob.domaine.modele.pilotage.Portefeuille;
import com.koob.domaine.modele.pilotage.Suggestion;
import com.koob.domaine.port.sortant.DepotOrganisation;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ServicePilotageTest {

    private static final LocalDate DU = LocalDate.of(2025, 1, 6);
    private static final LocalDate AU = LocalDate.of(2025, 6, 27);

    private final Doublures.Entrepot entrepot = new Doublures.Entrepot();
    private final MemoireOrganisation depot = new MemoireOrganisation();
    private final ServicePilotage service = new ServicePilotage(new ServiceAnalyse(entrepot), depot);
    private final List<Article> articles = new ArrayList<>();
    private final List<MouvementStock> mouvements = new ArrayList<>();

    static final class MemoireOrganisation implements DepotOrganisation {
        Organisation organisation = Organisation.VIDE;

        @Override
        public Organisation charger() {
            return organisation;
        }

        @Override
        public void enregistrer(Organisation organisation) {
            this.organisation = organisation;
        }
    }

    private void article(String code, String stock, double parJour) {
        articles.add(new Article(code, "1000", "Article " + code, "PC", "F", BigDecimal.TEN, new BigDecimal(stock), 7, null, null));
        for (LocalDate d = DU; !d.isAfter(AU); d = d.plusDays(1)) {
            if (parJour > 0 && d.getDayOfWeek().getValue() <= 5) {
                mouvements.add(new MouvementStock(code, "1000", "MAG1", d, TypeMouvement.CONSOMMATION, "x", BigDecimal.valueOf(-parJour)));
            }
        }
        if (parJour == 0) {
            mouvements.add(new MouvementStock(code, "1000", "MAG1", DU, TypeMouvement.RECEPTION, "x", BigDecimal.ONE));
        }
    }

    private ParametresAnalyse parametres() {
        entrepot.remplacer(articles, mouvements);
        return ParametresAnalyse.parDefaut();
    }

    private static Suggestion suggestion(PlanAppro plan, String code) {
        return plan.suggestions().stream().filter(s -> s.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void suggere_commander_reporter_ou_ne_plus_commander_et_regroupe_par_portefeuille() {
        article("P1", "0", 4);         // stock épuisé
        article("P2", "100000", 1);    // très au-delà du maximum
        article("P3", "50", 0);        // plus aucune sortie
        depot.organisation = new Organisation(List.of(
                new AffectationArticle("P1", "1000", "Alice", "ASM", 6.0, "A-01"),
                new AffectationArticle("P2", "1000", "Bob", null, null, null)), List.of());

        PlanAppro plan = service.planAppro(parametres(), 10);

        Suggestion p1 = suggestion(plan, "P1");
        assertThat(p1.action()).isEqualTo(Action.URGENT);
        assertThat(p1.dateCommande()).isEqualTo(AU);
        assertThat(p1.quantite()).isPositive();
        assertThat(p1.quantite() % 6).isCloseTo(0, within(1e-9));
        assertThat(p1.stock() + p1.quantite()).isGreaterThan(p1.pointCommande());
        assertThat(suggestion(plan, "P2").action()).isEqualTo(Action.REPORTER);
        assertThat(suggestion(plan, "P2").quantiteAReporter()).isGreaterThan(90000);
        assertThat(suggestion(plan, "P3").action()).isEqualTo(Action.DORMANT);
        assertThat(plan.suggestions().getFirst().code()).isEqualTo("P1");
        assertThat(plan.portefeuilles()).extracting(Portefeuille::approvisionneur)
                .containsExactly("Alice", "Bob", ServicePilotage.NON_AFFECTE);
        assertThat(plan.portefeuilles().getFirst().nbUrgent()).isEqualTo(1);
    }

    @Test
    void compte_les_commandes_en_cours_dans_la_position_de_stock() {
        article("P1", "0", 4);         // stock épuisé, mais une grosse livraison arrive
        article("P2", "100000", 1);    // très au-delà du maximum, avec encore des commandes en route
        article("P4", "0", 4);         // stock épuisé, rien en commande
        Doublures.CommandesOuvertes commandes = new Doublures.CommandesOuvertes();
        commandes.commandes = List.of(
                new CommandeOuverte("P1", "1000", "ACME", "4500", "10", new BigDecimal("2000"), AU.plusDays(10), null),
                new CommandeOuverte("P2", "1000", "ACME", "4501", "10", new BigDecimal("300"), AU.plusDays(5), null));
        ServicePilotage avecCommandes = new ServicePilotage(new ServiceAnalyse(entrepot), depot, commandes);

        PlanAppro plan = avecCommandes.planAppro(parametres(), 10);

        assertThat(plan.commandesOuvertesChargees()).isTrue();
        Suggestion p1 = suggestion(plan, "P1");
        assertThat(p1.action()).isEqualTo(Action.RELANCER);
        assertThat(p1.quantite()).isZero();
        assertThat(p1.enCommande()).isEqualTo(2000);
        assertThat(p1.prochaineLivraison()).isEqualTo(AU.plusDays(10));
        Suggestion p2 = suggestion(plan, "P2");
        assertThat(p2.action()).isEqualTo(Action.REPORTER);
        assertThat(p2.quantiteAReporter()).as("on ne reporte que ce qui est en commande").isEqualTo(300);
        assertThat(suggestion(plan, "P4").action()).isEqualTo(Action.URGENT);
    }

    @Test
    void dimensionne_le_double_bac_et_resserre_les_tournees_quand_la_place_manque() {
        article("P1", "500", 4);
        article("P2", "500", 40);
        depot.organisation = new Organisation(List.of(
                new AffectationArticle("P1", "1000", null, "ASM", 6.0, "A-01"),
                new AffectationArticle("P2", "1000", null, "ASM", 10.0, "A-02")),
                List.of(new PosteTravail("ASM", "Assemblage", 8, 4.0, 8.0, null, null, null)));

        PlanAtelier plan = service.planAtelier(parametres());

        PlanAtelier.PlanPoste asm = plan.postes().getFirst();
        // à 4 h : P1 besoin 2 → 1 contenant de 6 par bac ; P2 besoin 20 → 2 contenants de 10 : 2 + 4 = 6 ≤ 8
        assertThat(asm.emplacementsNecessaires()).isEqualTo(6);
        assertThat(asm.frequenceConseillee()).isEqualTo(4.0);
        PlanAtelier.LigneBordDeLigne p2 = asm.articles().getFirst();
        assertThat(p2.code()).isEqualTo("P2");
        assertThat(p2.quantiteBac()).isEqualTo(20);
        assertThat(p2.contenantsJour()).isCloseTo(4, within(0.1));

        depot.organisation = depot.organisation.avecPoste(new PosteTravail("ASM", "Assemblage", 5, 4.0, 8.0, null, null, null));
        asm = service.planAtelier(parametres()).postes().getFirst();
        // 5 places : à 2 h, P2 n'a plus besoin que d'un contenant par bac → 2 + 2 = 4
        assertThat(asm.frequenceConseillee()).isEqualTo(2.0);
        assertThat(asm.sature()).isFalse();

        depot.organisation = depot.organisation.avecPoste(new PosteTravail("ASM", "Assemblage", 3, 4.0, 8.0, null, null, null));
        asm = service.planAtelier(parametres()).postes().getFirst();
        assertThat(asm.sature()).isTrue();
        assertThat(asm.recommandations()).anyMatch(r -> r.startsWith("Bord de ligne trop petit"));
    }

    @Test
    void repere_le_goulot_par_la_charge_et_l_encours() {
        PosteTravail a = new PosteTravail("A", "A", null, null, null, 100.0, 80.0, 400.0);
        PosteTravail b = new PosteTravail("B", "B", null, null, null, 100.0, 105.0, 300.0);
        PosteTravail c = PosteTravail.simple("C");

        assertThat(ServicePilotage.goulot(List.of(a, b, c))).isEqualTo("B");
        assertThat(ServicePilotage.attente(a)).isEqualTo(5.0);   // 400 / 80 : le débit est la charge
        assertThat(ServicePilotage.attente(b)).isEqualTo(3.0);   // 300 / 100 : le débit est borné par la capacité
        assertThat(ServicePilotage.goulot(List.of(c))).isNull();
    }

    @Test
    void arrondit_les_lots_au_conditionnement_et_compte_les_jours_ouvres() {
        assertThat(ServicePilotage.lotCoherent(95, 25.0)).isEqualTo(100);
        assertThat(ServicePilotage.lotCoherent(10, 25.0)).isEqualTo(25);
        assertThat(ServicePilotage.lotCoherent(95, null)).isEqualTo(95);
        assertThat(ServicePilotage.plusJoursOuvres(LocalDate.of(2025, 6, 27), 1)).isEqualTo(LocalDate.of(2025, 6, 30));
    }

    @Test
    void importe_affectations_et_postes_et_cree_les_postes_cites() {
        articles.add(new Article("100", "1000", null, "PC", null, BigDecimal.ONE));
        articles.add(new Article("100", "2000", null, "PC", null, BigDecimal.ONE));
        entrepot.remplacer(articles, mouvements);
        Tableau[] tableau = new Tableau[1];
        ServiceOrganisation organisation = new ServiceOrganisation(f -> tableau[0], entrepot, depot);
        FichierExtraction fichier = new FichierExtraction(NatureFichier.ORGANISATION, "x.csv", new ByteArrayInputStream(new byte[0]));

        tableau[0] = Doublures.tableau("p", List.of("Poste de travail", "Libellé", "Emplacements bord de ligne", "Capacité par jour"),
                List.of("ASM", "Assemblage", "40", "120"));
        organisation.importerPostes(fichier);
        tableau[0] = Doublures.tableau("a", List.of("Article", "Gestionnaire MRP", "Poste de travail", "Conditionnement"),
                List.of("000000000000000100", "Alice", "PEINT", "12,5"),
                List.of("999", "Bob", "ASM", ""));
        var resume = organisation.importerAffectations(fichier);

        assertThat(resume.nbAffectations()).isEqualTo(2);          // l'article 100 sur ses deux sites
        assertThat(resume.nbApprovisionneurs()).isEqualTo(1);
        assertThat(resume.nbRejets()).isEqualTo(1);                // 999 inconnu
        assertThat(depot.organisation.postes()).extracting(PosteTravail::code).containsExactly("ASM", "PEINT");
        assertThat(depot.organisation.poste("ASM").orElseThrow().capaciteJour()).isEqualTo(120.0);
        assertThat(depot.organisation.affectations().getFirst().conditionnement()).isEqualTo(12.5);

        tableau[0] = Doublures.tableau("a", List.of("Désignation"), List.of("x"));
        assertThatThrownBy(() -> organisation.importerAffectations(fichier)).isInstanceOf(ExtractionInvalideException.class);
    }
}
