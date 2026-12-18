package com.koob.domaine.service;

import com.koob.domaine.modele.Identifiants;
import com.koob.domaine.modele.maturite.AxeMaturite;
import com.koob.domaine.modele.maturite.CodeReponses;
import com.koob.domaine.modele.maturite.EvaluationMaturite;
import com.koob.domaine.modele.maturite.ImportReponses;
import com.koob.domaine.modele.maturite.NiveauMaturite;
import com.koob.domaine.modele.maturite.QuestionMaturite;
import com.koob.domaine.modele.maturite.ReferentielMaturite;
import com.koob.domaine.modele.maturite.ResultatMaturite;
import com.koob.domaine.modele.maturite.SaisieEvaluation;
import com.koob.domaine.port.entrant.EvaluerMaturite;
import com.koob.domaine.port.sortant.DepotEvaluations;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Auto-évaluation de maturité : chaque axe est noté par la moyenne de ses réponses (0 à 4, ramenée sur 100), le score
 * global par la moyenne des axes renseignés ; les axes les plus faibles deviennent les priorités.
 */
public final class ServiceMaturite implements EvaluerMaturite {

    /** La plus récente d'abord : jour de l'évaluation, puis instant de saisie. */
    private static final Comparator<EvaluationMaturite> RECENTES_D_ABORD = Comparator
            .comparing(EvaluationMaturite::date).thenComparing(EvaluationMaturite::creeLe)
            .thenComparing(EvaluationMaturite::id).reversed();

    private final DepotEvaluations depot;
    private final Clock horloge;
    private final ReferentielMaturite referentiel;

    public ServiceMaturite(DepotEvaluations depot, Clock horloge) {
        this(depot, horloge, ReferentielMaturite.STANDARD);
    }

    ServiceMaturite(DepotEvaluations depot, Clock horloge, ReferentielMaturite referentiel) {
        this.depot = depot;
        this.horloge = horloge;
        this.referentiel = referentiel;
    }

    @Override
    public ReferentielMaturite referentiel() {
        return referentiel;
    }

    @Override
    public List<ResultatMaturite> lister() {
        List<EvaluationMaturite> toutes = depot.lister().stream().sorted(RECENTES_D_ABORD).toList();
        return toutes.stream().map(e -> lire(e, toutes)).toList();
    }

    @Override
    public ResultatMaturite obtenir(String id) {
        return lire(exiger(id), depot.lister().stream().sorted(RECENTES_D_ABORD).toList());
    }

    @Override
    public ResultatMaturite enregistrer(SaisieEvaluation saisie) {
        Instant maintenant = horloge.instant();
        String base = Identifiants.nouveau("maturite " + (saisie.entreprise() == null ? "" : saisie.entreprise()),
                maintenant);
        String id = base;
        for (int i = 2; depot.obtenir(id).isPresent(); i++) {
            id = base + "-" + i;
        }
        EvaluationMaturite e = new EvaluationMaturite(id, saisie.entreprise(), saisie.repondant(), date(saisie),
                valider(saisie.reponses()), saisie.commentaire(), maintenant, maintenant);
        depot.enregistrer(e);
        return obtenir(e.id());
    }

    @Override
    public ResultatMaturite modifier(String id, SaisieEvaluation saisie) {
        EvaluationMaturite avant = exiger(id);
        EvaluationMaturite apres = new EvaluationMaturite(avant.id(), saisie.entreprise(), saisie.repondant(),
                saisie.date() == null ? avant.date() : saisie.date(), valider(saisie.reponses()),
                saisie.commentaire(), avant.creeLe(), horloge.instant());
        depot.enregistrer(apres);
        return obtenir(apres.id());
    }

    @Override
    public void supprimer(String id) {
        depot.supprimer(Identifiants.exiger(id, "évaluation"));
    }

    @Override
    public ImportReponses importer(String texte) {
        SaisieEvaluation saisie = CodeReponses.decoder(texte);
        // Telle qu'elle serait enregistrée, pour reconnaître un code déjà importé.
        EvaluationMaturite candidate = new EvaluationMaturite("import", saisie.entreprise(), saisie.repondant(),
                date(saisie), valider(saisie.reponses()), saisie.commentaire(), Instant.EPOCH, Instant.EPOCH);
        Optional<EvaluationMaturite> deja = depot.lister().stream()
                .filter(e -> e.cleEntreprise().equals(candidate.cleEntreprise())
                        && e.repondant().equals(candidate.repondant()) && e.date().equals(candidate.date())
                        && e.reponses().equals(candidate.reponses())
                        && e.commentaire().equals(candidate.commentaire()))
                .findFirst();
        return deja.map(e -> new ImportReponses(obtenir(e.id()), true))
                .orElseGet(() -> new ImportReponses(enregistrer(saisie), false));
    }

    private EvaluationMaturite exiger(String id) {
        return depot.obtenir(Identifiants.exiger(id, "évaluation"))
                .orElseThrow(() -> new IllegalArgumentException("Évaluation introuvable : " + id));
    }

    private LocalDate date(SaisieEvaluation saisie) {
        return saisie.date() == null ? LocalDate.ofInstant(horloge.instant(), horloge.getZone()) : saisie.date();
    }

    /** Seules les affirmations du référentiel, notées de 0 à {@value ReferentielMaturite#NOTE_MAX}, sont acceptées. */
    private Map<String, Integer> valider(Map<String, Integer> reponses) {
        Map<String, Integer> retenues = new HashMap<>();
        if (reponses != null) {
            reponses.forEach((code, note) -> {
                if (referentiel.axeDe(code).isEmpty()) {
                    throw new IllegalArgumentException("Affirmation inconnue : " + code);
                }
                if (note == null) {
                    return;
                }
                if (note < 0 || note > ReferentielMaturite.NOTE_MAX) {
                    throw new IllegalArgumentException("Note hors échelle pour " + code + " : " + note
                            + " (0 à " + ReferentielMaturite.NOTE_MAX + ")");
                }
                retenues.put(code, note);
            });
        }
        if (retenues.isEmpty()) {
            throw new IllegalArgumentException("Répondez à au moins une affirmation");
        }
        return retenues;
    }

    /** Scores, niveau, priorités et comparaison avec l'évaluation précédente de la même entreprise. */
    private ResultatMaturite lire(EvaluationMaturite e, List<EvaluationMaturite> recentesDAbord) {
        Map<String, Double> scores = scores(e);
        Optional<EvaluationMaturite> precedente = recentesDAbord.stream()
                .filter(autre -> !autre.id().equals(e.id()) && autre.cleEntreprise().equals(e.cleEntreprise())
                        && RECENTES_D_ABORD.compare(autre, e) > 0)
                .findFirst();
        Map<String, Double> avant = precedente.map(this::scores).orElse(Map.of());
        List<ResultatMaturite.ScoreAxe> axes = new ArrayList<>();
        for (AxeMaturite axe : referentiel.axes()) {
            int n = (int) axe.questions().stream().filter(q -> e.reponses().containsKey(q.code())).count();
            axes.add(new ResultatMaturite.ScoreAxe(axe.code(), axe.libelle(), scores.get(axe.code()), n,
                    avant.get(axe.code())));
        }
        Double global = moyenne(scores);
        List<String> priorites = axes.stream()
                .filter(a -> a.score() != null && a.score() < ReferentielMaturite.SEUIL_PRIORITE)
                .sorted(Comparator.comparingDouble(ResultatMaturite.ScoreAxe::score))
                .limit(ReferentielMaturite.NB_PRIORITES_MAX)
                .map(ResultatMaturite.ScoreAxe::code)
                .toList();
        ResultatMaturite.Precedente p = precedente
                .map(x -> new ResultatMaturite.Precedente(x.id(), x.date(), moyenne(avant)))
                .orElse(null);
        return new ResultatMaturite(e, e.reponses().size(), referentiel.nbQuestions(), global,
                global == null ? null : NiveauMaturite.de(global), axes, priorites, p);
    }

    /** Score de chaque axe renseigné : moyenne des notes / {@value ReferentielMaturite#NOTE_MAX} × 100. */
    private Map<String, Double> scores(EvaluationMaturite e) {
        Map<String, Double> scores = new HashMap<>();
        for (AxeMaturite axe : referentiel.axes()) {
            List<Integer> notes = axe.questions().stream().map(QuestionMaturite::code)
                    .map(e.reponses()::get).filter(java.util.Objects::nonNull).toList();
            if (!notes.isEmpty()) {
                double somme = notes.stream().mapToInt(Integer::intValue).sum();
                scores.put(axe.code(), somme / (notes.size() * ReferentielMaturite.NOTE_MAX) * 100);
            }
        }
        return scores;
    }

    private Double moyenne(Map<String, Double> scores) {
        // Dans l'ordre du référentiel : la somme ne dépend pas de l'ordre d'une table de hachage.
        List<Double> valeurs = referentiel.axes().stream().map(a -> scores.get(a.code()))
                .filter(java.util.Objects::nonNull).toList();
        return valeurs.isEmpty() ? null : valeurs.stream().mapToDouble(Double::doubleValue).sum() / valeurs.size();
    }

    @Override
    public int amorcerExemple(com.koob.domaine.modele.exemple.SecteurExemple secteur) {
        if (!depot.lister().isEmpty()) {
            return 0;
        }
        LocalDate aujourdhui = date(new SaisieEvaluation(null, null, null, null, null));
        String entreprise = secteur.entreprise();
        // Il y a six mois, avant l'accompagnement : données à peu près tenues, peu de rituels, peu de terrain.
        enregistrer(new SaisieEvaluation(entreprise, "Directeur général", aujourdhui.minusMonths(6), Map.ofEntries(
                Map.entry("D1", 2), Map.entry("D2", 1), Map.entry("D3", 0), Map.entry("D4", 1),
                Map.entry("P1", 0), Map.entry("P2", 2), Map.entry("P3", 1), Map.entry("P4", 1),
                Map.entry("A1", 1), Map.entry("A2", 2), Map.entry("A3", 1), Map.entry("A4", 1),
                Map.entry("R1", 0), Map.entry("R2", 1), Map.entry("R3", 1), Map.entry("R4", 1),
                Map.entry("T1", 0), Map.entry("T2", 2), Map.entry("T3", 1), Map.entry("T4", 1)),
                "Première évaluation, avant le diagnostic des stocks."));
        // Aujourd'hui : paramètres revus, rituels installés ; le terrain reste à travailler.
        enregistrer(new SaisieEvaluation(entreprise, "Directeur général", aujourdhui, Map.ofEntries(
                Map.entry("D1", 3), Map.entry("D2", 3), Map.entry("D3", 3), Map.entry("D4", 2),
                Map.entry("P1", 3), Map.entry("P2", 3), Map.entry("P3", 2), Map.entry("P4", 3),
                Map.entry("A1", 3), Map.entry("A2", 3), Map.entry("A3", 2), Map.entry("A4", 2),
                Map.entry("R1", 3), Map.entry("R2", 3), Map.entry("R3", 2), Map.entry("R4", 3),
                Map.entry("T1", 1), Map.entry("T2", 2), Map.entry("T3", 1), Map.entry("T4", 1)),
                "Après six mois : paramètres revus, point quotidien et revue hebdomadaire en place."));
        return 2;
    }
}
