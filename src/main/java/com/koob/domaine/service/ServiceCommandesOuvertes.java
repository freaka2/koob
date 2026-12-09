package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.Rejet;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.appro.ApercuCommandes;
import com.koob.domaine.modele.appro.ChampCommande;
import com.koob.domaine.modele.appro.CommandeOuverte;
import com.koob.domaine.modele.appro.ResumeCommandes;
import com.koob.domaine.port.entrant.ImporterCommandesOuvertes;
import com.koob.domaine.port.sortant.DepotCommandesOuvertes;
import com.koob.domaine.port.sortant.EntrepotCube;
import com.koob.domaine.port.sortant.LecteurTableau;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Charge les commandes d'achat ouvertes : reconnaît les colonnes, rattache chaque échéance à un article déjà importé
 * et rejette ce qui ne peut pas être projeté (sans date, sans quantité restante).
 */
public final class ServiceCommandesOuvertes implements ImporterCommandesOuvertes {

    private static final String FICHIER = "commandes ouvertes";
    private static final int LIGNES_APERCU = 5;

    private final LecteurTableau lecteur;
    private final EntrepotCube entrepot;
    private final DepotCommandesOuvertes depot;

    public ServiceCommandesOuvertes(LecteurTableau lecteur, EntrepotCube entrepot, DepotCommandesOuvertes depot) {
        this.lecteur = lecteur;
        this.entrepot = entrepot;
        this.depot = depot;
    }

    @Override
    public ApercuCommandes apercuCommandes(FichierExtraction fichier) {
        Tableau tableau = lecteur.lire(fichier);
        List<List<String>> premieres = new ArrayList<>();
        int nbLignes = 0;
        for (Tableau.Ligne ligne : tableau.lignes()) {
            if (premieres.size() < LIGNES_APERCU) {
                premieres.add(ligne.champs());
            }
            nbLignes++;
        }
        return new ApercuCommandes(tableau.entetes(), premieres, nbLignes, proposer(tableau));
    }

    /** Pour chaque champ, le premier synonyme présent parmi les en-têtes, sans réutiliser une colonne. */
    static Map<ChampCommande, String> proposer(Tableau tableau) {
        Map<ChampCommande, String> proposition = new EnumMap<>(ChampCommande.class);
        Set<Integer> prises = new HashSet<>();
        for (ChampCommande champ : ChampCommande.values()) {
            for (String synonyme : champ.synonymes()) {
                int index = tableau.colonne(synonyme);
                if (index >= 0 && prises.add(index)) {
                    proposition.put(champ, tableau.entetes().get(index));
                    break;
                }
            }
        }
        return proposition;
    }

    @Override
    public ResumeCommandes importerCommandes(FichierExtraction fichier, Map<ChampCommande, String> colonnes) {
        List<Article> articles = entrepot.articles();
        if (articles.isEmpty()) {
            throw new ExtractionInvalideException("Importez d'abord les articles et les mouvements, puis les commandes ouvertes");
        }
        Tableau tableau = lecteur.lire(fichier);
        Map<ChampCommande, String> choisies = colonnes == null || colonnes.isEmpty() ? proposer(tableau) : colonnes;
        Map<ChampCommande, Integer> index = new EnumMap<>(ChampCommande.class);
        List<String> manquants = new ArrayList<>();
        for (ChampCommande champ : ChampCommande.values()) {
            String nom = choisies.get(champ);
            int i = nom == null || nom.isBlank() ? -1 : tableau.colonne(nom);
            if (i >= 0) {
                index.put(champ, i);
            } else if (champ.obligatoire()) {
                manquants.add(champ.libelle());
            }
        }
        if (!manquants.isEmpty()) {
            throw new ExtractionInvalideException("Colonnes non trouvées dans le fichier des commandes ouvertes : "
                    + String.join(", ", manquants));
        }

        Map<String, List<String>> sitesParCode = new HashMap<>();
        Map<CleArticle, BigDecimal> prix = new HashMap<>();
        articles.forEach(a -> {
            sitesParCode.computeIfAbsent(a.code(), c -> new ArrayList<>()).add(a.site());
            prix.put(new CleArticle(a.code(), a.site()), a.prixUnitaire());
        });

        List<CommandeOuverte> commandes = new ArrayList<>();
        List<Rejet> rejets = new ArrayList<>();
        Map<String, Integer> inconnus = new TreeMap<>();
        int soldees = 0;
        for (Tableau.Ligne ligne : tableau.lignes()) {
            String code = valeur(ligne, index, ChampCommande.ARTICLE);
            String site = valeur(ligne, index, ChampCommande.SITE);
            String codeConnu = ServiceReceptions.codeConnu(code, sitesParCode);
            if (codeConnu == null) {
                inconnus.merge(code == null ? "(vide)" : code, 1, Integer::sum);
                continue;
            }
            List<String> sites = sitesParCode.get(codeConnu);
            if (site == null) {
                if (sites.size() != 1) {
                    rejets.add(new Rejet(FICHIER, ligne.numero(), "Article " + codeConnu
                            + " présent sur plusieurs sites : la colonne Site est nécessaire"));
                    continue;
                }
                site = sites.getFirst();
            } else if (!sites.contains(site)) {
                inconnus.merge(codeConnu + " (site " + site + ")", 1, Integer::sum);
                continue;
            }
            try {
                String brut = valeur(ligne, index, ChampCommande.QUANTITE);
                BigDecimal quantite = brut == null ? null : Conversions.nombre(brut).abs();
                if (quantite != null && quantite.signum() == 0) {
                    soldees++;
                    continue;
                }
                commandes.add(new CommandeOuverte(codeConnu, site, valeur(ligne, index, ChampCommande.FOURNISSEUR),
                        valeur(ligne, index, ChampCommande.COMMANDE), valeur(ligne, index, ChampCommande.POSTE),
                        quantite, dateOuNulle(valeur(ligne, index, ChampCommande.DATE_PREVUE)),
                        dateOuNulle(valeur(ligne, index, ChampCommande.DATE_COMMANDE))));
            } catch (DateTimeParseException | IllegalArgumentException e) {
                rejets.add(new Rejet(FICHIER, ligne.numero(), e.getMessage()));
            }
        }
        inconnus.forEach((code, nb) -> rejets.add(new Rejet(FICHIER, 0,
                nb + " échéance(s) sur l'article " + code + ", absent du fichier articles")));
        if (soldees > 0) {
            rejets.add(new Rejet(FICHIER, 0, soldees + " ligne(s) entièrement livrée(s), ignorée(s)"));
        }
        if (commandes.isEmpty()) {
            throw new ExtractionInvalideException("Aucune commande ouverte exploitable : vérifiez les colonnes et les codes articles"
                    + (rejets.isEmpty() ? "" : " (" + rejets.getFirst().motif() + ")"));
        }
        depot.remplacerCommandesOuvertes(commandes);
        Set<String> fournisseurs = new HashSet<>();
        Set<CleArticle> cles = new HashSet<>();
        double valeur = 0;
        for (CommandeOuverte c : commandes) {
            if (c.fournisseur() != null) {
                fournisseurs.add(c.fournisseur());
            }
            cles.add(c.cleArticle());
            valeur += c.quantite().doubleValue() * prix.getOrDefault(c.cleArticle(), BigDecimal.ZERO).doubleValue();
        }
        int total = rejets.size();
        List<Rejet> echantillon = rejets.subList(0, Math.min(ResumeImport.MAX_REJETS_DETAILLES, total));
        return new ResumeCommandes(commandes.size(), cles.size(), fournisseurs.size(), valeur, total, echantillon);
    }

    private static String valeur(Tableau.Ligne ligne, Map<ChampCommande, Integer> index, ChampCommande champ) {
        Integer i = index.get(champ);
        if (i == null) {
            return null;
        }
        String v = ligne.valeur(i);
        return v == null || v.isBlank() ? null : v.strip();
    }

    private static LocalDate dateOuNulle(String brut) {
        return brut == null ? null : Conversions.date(brut);
    }
}
