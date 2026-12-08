package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.Rejet;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.organisation.AffectationArticle;
import com.koob.domaine.modele.organisation.Organisation;
import com.koob.domaine.modele.organisation.PosteTravail;
import com.koob.domaine.modele.organisation.ResumeOrganisation;
import com.koob.domaine.port.entrant.GererOrganisation;
import com.koob.domaine.port.sortant.DepotOrganisation;
import com.koob.domaine.port.sortant.EntrepotCube;
import com.koob.domaine.port.sortant.LecteurTableau;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Charge et ajuste le référentiel de l'organisation. Les colonnes sont reconnues d'après leurs en-têtes
 * (français, anglais, SAP) ; seules l'article (ou le poste) est obligatoire, le reste enrichit ce que koob propose.
 */
public final class ServiceOrganisation implements GererOrganisation {

    static final Map<String, List<String>> COLONNES_AFFECTATIONS = new LinkedHashMap<>();
    static final Map<String, List<String>> COLONNES_POSTES = new LinkedHashMap<>();

    static {
        COLONNES_AFFECTATIONS.put("article", List.of("Article", "Code article", "Référence", "Matériel", "Material",
                "MATNR", "Item", "Item number", "Produit", "Code produit", "SKU"));
        COLONNES_AFFECTATIONS.put("site", List.of("Division", "Site", "Plant", "WERKS", "Usine", "Dépôt"));
        COLONNES_AFFECTATIONS.put("approvisionneur", List.of("Approvisionneur", "Approvisionneuse", "Gestionnaire MRP",
                "Gestionnaire", "MRP controller", "DISPO", "Acheteur", "Acheteuse", "Buyer", "Planificateur", "Planner"));
        COLONNES_AFFECTATIONS.put("poste", List.of("Poste de travail", "Poste", "Poste consommateur", "Work center",
                "ARBPL", "Ressource", "Ligne", "Îlot"));
        COLONNES_AFFECTATIONS.put("conditionnement", List.of("Conditionnement", "Qté par contenant",
                "Quantité par contenant", "Quantité par bac", "Qté par bac", "Unité de conditionnement", "Colisage",
                "Pack size", "Contenance", "Qté/UC"));
        COLONNES_AFFECTATIONS.put("emplacement", List.of("Emplacement magasin", "Emplacement", "Adresse", "Storage bin",
                "LGPLA", "Bin", "Casier"));

        COLONNES_POSTES.put("poste", List.of("Poste de travail", "Poste", "Code poste", "Work center", "ARBPL",
                "Ressource", "Ligne"));
        COLONNES_POSTES.put("libelle", List.of("Libellé", "Désignation", "Description", "Nom", "Name"));
        COLONNES_POSTES.put("emplacements", List.of("Emplacements bord de ligne", "Emplacements", "Nb emplacements",
                "Places", "Capacité bord de ligne", "Contenants bord de ligne"));
        COLONNES_POSTES.put("frequence", List.of("Fréquence de réappro (h)", "Fréquence réappro (h)", "Fréquence (h)",
                "Tournée (h)", "Fréquence de réappro", "Fréquence"));
        COLONNES_POSTES.put("heures", List.of("Heures par jour", "Heures d'ouverture", "Heures/jour", "Ouverture (h)"));
        COLONNES_POSTES.put("capacite", List.of("Capacité par jour", "Capacité/jour", "Capacité", "Cadence", "Capacity"));
        COLONNES_POSTES.put("charge", List.of("Charge par jour", "Charge/jour", "Charge", "Besoin", "Load"));
        COLONNES_POSTES.put("encours", List.of("Encours au poste", "Encours", "En-cours", "WIP", "Stock encours"));
    }

    private final LecteurTableau lecteur;
    private final EntrepotCube entrepot;
    private final DepotOrganisation depot;

    public ServiceOrganisation(LecteurTableau lecteur, EntrepotCube entrepot, DepotOrganisation depot) {
        this.lecteur = lecteur;
        this.entrepot = entrepot;
        this.depot = depot;
    }

    @Override
    public Organisation organisation() {
        return depot.charger();
    }

    @Override
    public ResumeOrganisation importerAffectations(FichierExtraction fichier) {
        List<Article> articles = entrepot.articles();
        if (articles.isEmpty()) {
            throw new ExtractionInvalideException("Importez d'abord les articles et les mouvements, puis les affectations");
        }
        Tableau tableau = lecteur.lire(fichier);
        Map<String, Integer> index = colonnes(tableau, COLONNES_AFFECTATIONS, "article");
        Map<String, List<String>> sitesParCode = new HashMap<>();
        articles.forEach(a -> sitesParCode.computeIfAbsent(a.code(), c -> new ArrayList<>()).add(a.site()));

        Map<Object, AffectationArticle> affectations = new LinkedHashMap<>();
        List<Rejet> rejets = new ArrayList<>();
        Map<String, Integer> inconnus = new TreeMap<>();
        for (Tableau.Ligne ligne : tableau.lignes()) {
            String code = ServiceReceptions.codeConnu(valeur(ligne, index, "article"), sitesParCode);
            if (code == null) {
                inconnus.merge(Objects.requireNonNullElse(valeur(ligne, index, "article"), "(vide)"), 1, Integer::sum);
                continue;
            }
            List<String> sites = sitesParCode.get(code);
            String site = valeur(ligne, index, "site");
            List<String> cibles = site != null ? (sites.contains(site) ? List.of(site) : List.of()) : sites;
            if (cibles.isEmpty()) {
                inconnus.merge(code + " (site " + site + ")", 1, Integer::sum);
                continue;
            }
            try {
                String brut = valeur(ligne, index, "conditionnement");
                Double conditionnement = brut == null ? null : Conversions.nombre(brut).doubleValue();
                for (String s : cibles) {
                    AffectationArticle a = new AffectationArticle(code, s, valeur(ligne, index, "approvisionneur"),
                            valeur(ligne, index, "poste"), conditionnement, valeur(ligne, index, "emplacement"));
                    affectations.put(a.cle(), a);
                }
            } catch (IllegalArgumentException e) {
                rejets.add(new Rejet("affectations", ligne.numero(), e.getMessage()));
            }
        }
        inconnus.forEach((code, nb) -> rejets.add(new Rejet("affectations", 0,
                nb + " ligne(s) sur l'article " + code + ", absent du fichier articles")));
        if (affectations.isEmpty()) {
            throw new ExtractionInvalideException("Aucune affectation exploitable : vérifiez la colonne Article");
        }
        Organisation actuelle = depot.charger();
        Organisation nouvelle = new Organisation(List.copyOf(affectations.values()), completerPostes(actuelle.postes(), affectations.values()));
        depot.enregistrer(nouvelle);
        return resume(nouvelle, rejets);
    }

    @Override
    public ResumeOrganisation importerPostes(FichierExtraction fichier) {
        Tableau tableau = lecteur.lire(fichier);
        Map<String, Integer> index = colonnes(tableau, COLONNES_POSTES, "poste");
        Map<String, PosteTravail> postes = new LinkedHashMap<>();
        List<Rejet> rejets = new ArrayList<>();
        for (Tableau.Ligne ligne : tableau.lignes()) {
            String code = valeur(ligne, index, "poste");
            if (code == null) {
                continue;
            }
            try {
                Double emplacements = nombre(ligne, index, "emplacements");
                postes.put(code, new PosteTravail(code, valeur(ligne, index, "libelle"),
                        emplacements == null ? null : (int) Math.round(emplacements), nombre(ligne, index, "frequence"),
                        nombre(ligne, index, "heures"), nombre(ligne, index, "capacite"), nombre(ligne, index, "charge"),
                        nombre(ligne, index, "encours")));
            } catch (IllegalArgumentException e) {
                rejets.add(new Rejet("postes", ligne.numero(), e.getMessage()));
            }
        }
        if (postes.isEmpty()) {
            throw new ExtractionInvalideException("Aucun poste exploitable : vérifiez la colonne Poste de travail");
        }
        Organisation actuelle = depot.charger();
        Organisation nouvelle = new Organisation(actuelle.affectations(),
                completerPostes(List.copyOf(postes.values()), actuelle.affectations()));
        depot.enregistrer(nouvelle);
        return resume(nouvelle, rejets);
    }

    @Override
    public Organisation enregistrerPoste(PosteTravail poste) {
        Organisation nouvelle = depot.charger().avecPoste(poste);
        depot.enregistrer(nouvelle);
        return nouvelle;
    }

    @Override
    public Organisation enregistrerAffectation(AffectationArticle affectation) {
        Organisation actuelle = depot.charger().avecAffectation(affectation);
        Organisation nouvelle = new Organisation(actuelle.affectations(),
                completerPostes(actuelle.postes(), actuelle.affectations()));
        depot.enregistrer(nouvelle);
        return nouvelle;
    }

    /** Un poste cité par une affectation existe toujours, au besoin sans paramètres. */
    private static List<PosteTravail> completerPostes(List<PosteTravail> postes, Iterable<AffectationArticle> affectations) {
        List<PosteTravail> complets = new ArrayList<>(postes);
        Set<String> connus = new HashSet<>();
        postes.forEach(p -> connus.add(p.code()));
        for (AffectationArticle a : affectations) {
            if (a.poste() != null && connus.add(a.poste())) {
                complets.add(PosteTravail.simple(a.poste()));
            }
        }
        return complets;
    }

    private static ResumeOrganisation resume(Organisation o, List<Rejet> rejets) {
        long approvisionneurs = o.affectations().stream().map(AffectationArticle::approvisionneur)
                .filter(Objects::nonNull).distinct().count();
        List<Rejet> echantillon = rejets.subList(0, Math.min(ResumeImport.MAX_REJETS_DETAILLES, rejets.size()));
        return new ResumeOrganisation(o.affectations().size(), (int) approvisionneurs, o.postes().size(),
                rejets.size(), List.copyOf(echantillon));
    }

    /** Index de chaque colonne reconnue ; la colonne clé est obligatoire. */
    static Map<String, Integer> colonnes(Tableau tableau, Map<String, List<String>> synonymes, String cle) {
        Map<String, Integer> index = new HashMap<>();
        Set<Integer> prises = new HashSet<>();
        synonymes.forEach((champ, noms) -> {
            for (String nom : noms) {
                int i = tableau.colonne(nom);
                if (i >= 0 && prises.add(i)) {
                    index.put(champ, i);
                    break;
                }
            }
        });
        if (!index.containsKey(cle)) {
            throw new ExtractionInvalideException("Colonne « " + synonymes.get(cle).getFirst()
                    + " » introuvable ; en-têtes reconnus : " + String.join(", ", synonymes.get(cle)));
        }
        return index;
    }

    private static String valeur(Tableau.Ligne ligne, Map<String, Integer> index, String champ) {
        Integer i = index.get(champ);
        if (i == null) {
            return null;
        }
        String v = ligne.valeur(i);
        return v == null || v.isBlank() ? null : v.strip();
    }

    private static Double nombre(Tableau.Ligne ligne, Map<String, Integer> index, String champ) {
        String brut = valeur(ligne, index, champ);
        return brut == null ? null : Conversions.nombre(brut).doubleValue();
    }
}
