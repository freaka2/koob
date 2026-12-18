package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.ConventionSigne;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.SourceChamp;
import com.koob.domaine.modele.cube.EtatEntrepot;
import com.koob.domaine.modele.cube.RequeteCube;
import com.koob.domaine.modele.cube.ResultatCube;
import com.koob.domaine.port.sortant.DepotMappings;
import com.koob.domaine.port.sortant.DepotCommandesOuvertes;
import com.koob.domaine.port.sortant.DepotReceptions;
import com.koob.domaine.port.sortant.EntrepotCube;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.appro.ReceptionAchat;

import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.TypeMouvement;
import com.koob.domaine.modele.analyse.FluxJournalier;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Doublures en mémoire des ports sortants, pour tester le domaine sans infrastructure. */
final class Doublures {

    private Doublures() {
    }

    @SafeVarargs
    static Tableau tableau(String nom, List<String> entetes, List<String>... lignes) {
        List<Tableau.Ligne> liste = new ArrayList<>();
        for (int i = 0; i < lignes.length; i++) {
            liste.add(new Tableau.Ligne(i + 2L, lignes[i]));
        }
        return new Tableau(nom, entetes, liste);
    }

    /** Articles : Code, Prix ; mouvements : Code, Date, Qte ; site fixe 1000 ; quantités signées. */
    static Mapping mappingSimple() {
        Map<ChampCible, SourceChamp> champs = new LinkedHashMap<>();
        champs.put(ChampCible.ARTICLE_CODE, SourceChamp.colonne("Code"));
        champs.put(ChampCible.ARTICLE_SITE, SourceChamp.fixe("1000"));
        champs.put(ChampCible.ARTICLE_PRIX, SourceChamp.colonne("Prix"));
        champs.put(ChampCible.MOUVEMENT_ARTICLE, SourceChamp.colonne("Code"));
        champs.put(ChampCible.MOUVEMENT_SITE, SourceChamp.fixe("1000"));
        champs.put(ChampCible.MOUVEMENT_DATE, SourceChamp.colonne("Date"));
        champs.put(ChampCible.MOUVEMENT_QUANTITE, SourceChamp.colonne("Qte"));
        return new Mapping("simple", "Simple", null, false, champs, null, Map.of(), null, ConventionSigne.SIGNEE,
                Set.of(), false, null);
    }

    static final class Depot implements DepotMappings {
        final Map<String, Mapping> mappings = new LinkedHashMap<>();

        Depot(Mapping... initiaux) {
            Arrays.stream(initiaux).forEach(m -> mappings.put(m.id(), m));
        }

        @Override
        public List<Mapping> lister() {
            return List.copyOf(mappings.values());
        }

        @Override
        public Optional<Mapping> obtenir(String id) {
            return Optional.ofNullable(mappings.get(id));
        }

        @Override
        public void enregistrer(Mapping mapping) {
            mappings.put(mapping.id(), mapping);
        }

        @Override
        public void supprimer(String id) {
            mappings.remove(id);
        }
    }

    static final class Receptions implements DepotReceptions {
        List<ReceptionAchat> receptions = new ArrayList<>();
        /** Repère du contenu, à poser par le test ; {@code null} par défaut (rien n'est réutilisé). */
        String version;

        @Override
        public String version() {
            return version;
        }

        @Override
        public void remplacer(List<ReceptionAchat> receptions) {
            this.receptions = List.copyOf(receptions);
        }

        @Override
        public List<ReceptionAchat> toutes() {
            return receptions;
        }
    }

    static final class CommandesOuvertes implements DepotCommandesOuvertes {
        List<CommandeOuverte> commandes = new ArrayList<>();

        @Override
        public void remplacerCommandesOuvertes(List<CommandeOuverte> commandes) {
            this.commandes = List.copyOf(commandes);
        }

        @Override
        public List<CommandeOuverte> commandesOuvertes() {
            return commandes;
        }
    }

    /** Dépôt en mémoire générique, pour les scénarios et les décisions. */
    static class DepotMemoire<T> {
        final Map<String, T> objets = new LinkedHashMap<>();
        private final java.util.function.Function<T, String> id;

        DepotMemoire(java.util.function.Function<T, String> id) {
            this.id = id;
        }

        public List<T> lister() {
            return List.copyOf(objets.values());
        }

        public Optional<T> obtenir(String cle) {
            return Optional.ofNullable(objets.get(cle));
        }

        public void enregistrer(T objet) {
            objets.put(id.apply(objet), objet);
        }

        public void supprimer(String cle) {
            objets.remove(cle);
        }
    }

    static final class Scenarios extends DepotMemoire<com.koob.domaine.modele.scenario.Scenario>
            implements com.koob.domaine.port.sortant.DepotScenarios {
        Scenarios() {
            super(com.koob.domaine.modele.scenario.Scenario::id);
        }
    }

    static final class Decisions extends DepotMemoire<com.koob.domaine.modele.decision.Decision>
            implements com.koob.domaine.port.sortant.DepotDecisions {
        Decisions() {
            super(com.koob.domaine.modele.decision.Decision::id);
        }
    }

    static final class Notes extends DepotMemoire<com.koob.domaine.modele.note.NoteArticle>
            implements com.koob.domaine.port.sortant.DepotNotes {
        Notes() {
            super(com.koob.domaine.modele.note.NoteArticle::id);
        }
    }

    static final class Actions extends DepotMemoire<com.koob.domaine.modele.plan.ActionPlan>
            implements com.koob.domaine.port.sortant.DepotActions {
        Actions() {
            super(com.koob.domaine.modele.plan.ActionPlan::id);
        }
    }

    static final class Evaluations extends DepotMemoire<com.koob.domaine.modele.maturite.EvaluationMaturite>
            implements com.koob.domaine.port.sortant.DepotEvaluations {
        Evaluations() {
            super(com.koob.domaine.modele.maturite.EvaluationMaturite::id);
        }
    }

    static final class FichesA3 extends DepotMemoire<com.koob.domaine.modele.probleme.FicheA3>
            implements com.koob.domaine.port.sortant.DepotFichesA3 {
        FichesA3() {
            super(com.koob.domaine.modele.probleme.FicheA3::id);
        }
    }

    static final class Historique extends DepotMemoire<com.koob.domaine.modele.historique.PointHistorique>
            implements com.koob.domaine.port.sortant.DepotHistorique {
        Historique() {
            super(com.koob.domaine.modele.historique.PointHistorique::id);
        }

        final Map<String, com.koob.domaine.modele.historique.PhotoArticles> photos = new LinkedHashMap<>();

        @Override
        public void supprimer(String cle) {
            super.supprimer(cle);
            photos.remove(cle);
        }

        @Override
        public void enregistrerArticles(com.koob.domaine.modele.historique.PhotoArticles photo) {
            photos.put(photo.id(), photo);
        }

        @Override
        public Optional<com.koob.domaine.modele.historique.PhotoArticles> articles(String id) {
            return Optional.ofNullable(photos.get(id));
        }
    }

    static final class Entrepot implements EntrepotCube {
        List<Article> articles = new ArrayList<>();
        List<MouvementStock> mouvements = new ArrayList<>();
        int remplacements;
        /** Repère du contenu, à poser par le test ; {@code null} par défaut (rien n'est réutilisé). */
        String version;
        int parcours;

        @Override
        public String version() {
            return version;
        }

        @Override
        public void remplacer(List<Article> articles, Iterable<MouvementStock> mouvements) {
            this.articles = articles;
            this.mouvements = new ArrayList<>();
            mouvements.forEach(this.mouvements::add);
            remplacements++;
        }

        /** Regroupement en mémoire, limité aux axes article, site et type de mouvement. */
        @Override
        public ResultatCube interroger(RequeteCube requete) {
            Map<List<String>, com.koob.domaine.modele.cube.CelluleCube> cellules = new LinkedHashMap<>();
            for (MouvementStock m : mouvements) {
                if (!retenu(requete, m)) {
                    continue;
                }
                Map<com.koob.domaine.modele.cube.Dimension, String> coord = new LinkedHashMap<>();
                for (var d : requete.dimensions()) {
                    coord.put(d, switch (d) {
                        case ARTICLE -> m.codeArticle();
                        case SITE -> m.site();
                        default -> valeur(requete, d, m);
                    });
                }
                cellules.merge(List.copyOf(coord.values()),
                        new com.koob.domaine.modele.cube.CelluleCube(coord, m.quantite(), java.math.BigDecimal.ZERO, 1),
                        (a, b) -> new com.koob.domaine.modele.cube.CelluleCube(a.coordonnees(),
                                a.quantite().add(b.quantite()), java.math.BigDecimal.ZERO, a.nbMouvements() + 1));
            }
            return new ResultatCube(requete.dimensions(), List.copyOf(cellules.values()));
        }

        /** Valeur d'un axe pour un mouvement : article, site, type, ou classement issu de l'analyse. */
        private static String valeur(RequeteCube requete, com.koob.domaine.modele.cube.Dimension d, MouvementStock m) {
            return switch (d) {
                case ARTICLE -> m.codeArticle();
                case SITE -> m.site();
                case MAGASIN -> m.magasin();
                case TYPE_MOUVEMENT -> m.type().name();
                default -> {
                    if (!d.issueDeLAnalyse()) {
                        throw new UnsupportedOperationException(d.name());
                    }
                    var c = requete.classements().get(m.cleArticle());
                    yield c == null || c.get(d) == null ? RequeteCube.NON_CLASSE : c.get(d);
                }
            };
        }

        private static boolean retenu(RequeteCube requete, MouvementStock m) {
            if ((!requete.types().isEmpty() && !requete.types().contains(m.type()))
                    || (requete.du() != null && m.date().isBefore(requete.du()))
                    || (requete.au() != null && m.date().isAfter(requete.au()))) {
                return false;
            }
            for (var f : requete.filtres().entrySet()) {
                if (!f.getValue().contains(valeur(requete, f.getKey(), m))) {
                    return false;
                }
            }
            for (var f : requete.exclusions().entrySet()) {
                if (f.getValue().contains(valeur(requete, f.getKey(), m))) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public com.koob.domaine.modele.cube.PageMouvements mouvements(RequeteCube requete, int debut, int limite) {
            List<MouvementStock> retenus = mouvements.stream().filter(m -> retenu(requete, m))
                    .sorted(Comparator.comparing(MouvementStock::date).reversed()).toList();
            Map<CleArticle, Article> parCle = new java.util.HashMap<>();
            articles.forEach(a -> parCle.put(a.cle(), a));
            return new com.koob.domaine.modele.cube.PageMouvements(retenus.size(), debut,
                    retenus.stream().skip(debut).limit(limite).map(m -> {
                        Article a = parCle.get(m.cleArticle());
                        return new com.koob.domaine.modele.cube.LigneMouvement(m.date(), m.codeArticle(),
                                a == null ? null : a.designation(), m.site(), m.magasin(), m.type(),
                                m.codeOrigine(), m.quantite(), a == null ? null : m.quantite().multiply(a.prixUnitaire()));
                    }).toList());
        }

        @Override
        public EtatEntrepot etat() {
            LocalDate premiere = mouvements.stream().map(MouvementStock::date).min(Comparator.naturalOrder()).orElse(null);
            LocalDate derniere = mouvements.stream().map(MouvementStock::date).max(Comparator.naturalOrder()).orElse(null);
            return new EtatEntrepot(articles.size(), mouvements.size(), premiere, derniere);
        }

        @Override
        public List<Article> articles() {
            return articles;
        }

        /** Agrège les mouvements en mémoire, comme le ferait l'entrepôt réel. */
        @Override
        public void parcourirFluxJournaliers(Consumer<FluxJournalier> consommateur) {
            parcours++;
            Map<CleArticle, Map<LocalDate, List<MouvementStock>>> parJour = new TreeMap<>(
                    Comparator.comparing(CleArticle::code).thenComparing(CleArticle::site));
            mouvements.forEach(m -> parJour.computeIfAbsent(m.cleArticle(), c -> new TreeMap<>())
                    .computeIfAbsent(m.date(), d -> new ArrayList<>()).add(m));
            parJour.forEach((cle, jours) -> jours.forEach((date, liste) -> {
                double net = 0, conso = 0, recu = 0;
                int nbRec = 0, nbSorties = 0;
                for (MouvementStock m : liste) {
                    double q = m.quantite().doubleValue();
                    net += q;
                    if (m.type() == TypeMouvement.CONSOMMATION || m.type() == TypeMouvement.VENTE) {
                        conso -= q;
                        if (q < 0) {
                            nbSorties++;
                        }
                    }
                    if (m.type() == TypeMouvement.RECEPTION && q > 0) {
                        recu += q;
                        nbRec++;
                    }
                }
                consommateur.accept(new FluxJournalier(cle, date, net, conso, recu, nbRec, nbSorties));
            }));
        }

        @Override
        public Map<CleArticle, String> magasinsDeConsommation() {
            return Map.of();
        }
    }
}
