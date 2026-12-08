package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.Rejet;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.appro.ApercuReceptions;
import com.koob.domaine.modele.appro.ChampReception;
import com.koob.domaine.modele.appro.ReceptionAchat;
import com.koob.domaine.modele.appro.ResumeReceptions;
import com.koob.domaine.port.entrant.ImporterReceptions;
import com.koob.domaine.port.sortant.DepotReceptions;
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
 * Charge les réceptions de commandes d'achat : reconnaît les colonnes, rattache chaque ligne à un article
 * déjà importé et rejette ce qui ne peut pas servir à mesurer un délai.
 */
public final class ServiceReceptions implements ImporterReceptions {

    private static final String FICHIER = "réceptions";
    private static final int LIGNES_APERCU = 5;

    private final LecteurTableau lecteur;
    private final EntrepotCube entrepot;
    private final DepotReceptions depot;

    public ServiceReceptions(LecteurTableau lecteur, EntrepotCube entrepot, DepotReceptions depot) {
        this.lecteur = lecteur;
        this.entrepot = entrepot;
        this.depot = depot;
    }

    @Override
    public ApercuReceptions apercu(FichierExtraction fichier) {
        Tableau tableau = lecteur.lire(fichier);
        List<List<String>> premieres = new ArrayList<>();
        int nbLignes = 0;
        for (Tableau.Ligne ligne : tableau.lignes()) {
            if (premieres.size() < LIGNES_APERCU) {
                premieres.add(ligne.champs());
            }
            nbLignes++;
        }
        return new ApercuReceptions(tableau.entetes(), premieres, nbLignes, proposer(tableau));
    }

    /** Pour chaque champ, le premier synonyme présent parmi les en-têtes, sans réutiliser une colonne. */
    static Map<ChampReception, String> proposer(Tableau tableau) {
        Map<ChampReception, String> proposition = new EnumMap<>(ChampReception.class);
        Set<Integer> prises = new HashSet<>();
        for (ChampReception champ : ChampReception.values()) {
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
    public ResumeReceptions importer(FichierExtraction fichier, Map<ChampReception, String> colonnes) {
        List<Article> articles = entrepot.articles();
        if (articles.isEmpty()) {
            throw new ExtractionInvalideException("Importez d'abord les articles et les mouvements, puis les réceptions");
        }
        Tableau tableau = lecteur.lire(fichier);
        Map<ChampReception, String> choisies = colonnes == null || colonnes.isEmpty() ? proposer(tableau) : colonnes;
        Map<ChampReception, Integer> index = new EnumMap<>(ChampReception.class);
        List<String> manquants = new ArrayList<>();
        for (ChampReception champ : ChampReception.values()) {
            String nom = choisies.get(champ);
            int i = nom == null || nom.isBlank() ? -1 : tableau.colonne(nom);
            if (i >= 0) {
                index.put(champ, i);
            } else if (champ.obligatoire()) {
                manquants.add(champ.libelle());
            }
        }
        if (!manquants.isEmpty()) {
            throw new ExtractionInvalideException("Colonnes non trouvées dans le fichier des réceptions : " + String.join(", ", manquants));
        }

        Map<String, List<String>> sitesParCode = new HashMap<>();
        articles.forEach(a -> sitesParCode.computeIfAbsent(a.code(), c -> new ArrayList<>()).add(a.site()));

        List<ReceptionAchat> receptions = new ArrayList<>();
        List<Rejet> rejets = new ArrayList<>();
        Map<String, Integer> inconnus = new TreeMap<>();
        for (Tableau.Ligne ligne : tableau.lignes()) {
            String code = valeur(ligne, index, ChampReception.ARTICLE);
            String site = valeur(ligne, index, ChampReception.SITE);
            String codeConnu = codeConnu(code, sitesParCode);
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
                LocalDate datePrevue = index.containsKey(ChampReception.DATE_PREVUE)
                        ? dateOuNulle(valeur(ligne, index, ChampReception.DATE_PREVUE)) : null;
                String brutQuantite = valeur(ligne, index, ChampReception.QUANTITE);
                BigDecimal quantite = brutQuantite == null ? null : Conversions.nombre(brutQuantite).abs();
                receptions.add(new ReceptionAchat(codeConnu, site, valeur(ligne, index, ChampReception.FOURNISSEUR),
                        valeur(ligne, index, ChampReception.COMMANDE),
                        dateOuNulle(valeur(ligne, index, ChampReception.DATE_COMMANDE)), datePrevue,
                        dateOuNulle(valeur(ligne, index, ChampReception.DATE_RECEPTION)), quantite));
            } catch (DateTimeParseException | IllegalArgumentException e) {
                rejets.add(new Rejet(FICHIER, ligne.numero(), e.getMessage()));
            }
        }
        inconnus.forEach((code, nb) -> rejets.add(new Rejet(FICHIER, 0,
                nb + " réception(s) sur l'article " + code + ", absent du fichier articles")));
        if (receptions.isEmpty()) {
            throw new ExtractionInvalideException("Aucune réception exploitable : vérifiez les colonnes et les codes articles"
                    + (rejets.isEmpty() ? "" : " (" + rejets.getFirst().motif() + ")"));
        }
        depot.remplacer(receptions);
        Set<String> fournisseurs = new HashSet<>();
        Set<CleArticle> cles = new HashSet<>();
        receptions.forEach(r -> {
            fournisseurs.add(r.fournisseur());
            cles.add(r.cleArticle());
        });
        int total = rejets.size();
        List<Rejet> echantillon = rejets.subList(0, Math.min(ResumeImport.MAX_REJETS_DETAILLES, total));
        return new ResumeReceptions(receptions.size(), fournisseurs.size(), cles.size(), total, echantillon);
    }

    private static String valeur(Tableau.Ligne ligne, Map<ChampReception, Integer> index, ChampReception champ) {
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

    /** Le code tel quel, ou sans ses zéros de tête (codes SAP sur 18 chiffres) ; nul s'il est inconnu. */
    static String codeConnu(String code, Map<String, List<String>> sitesParCode) {
        if (code == null) {
            return null;
        }
        if (sitesParCode.containsKey(code)) {
            return code;
        }
        if (code.chars().allMatch(Character::isDigit)) {
            String sansZeros = code.replaceFirst("^0+(?=.)", "");
            return sitesParCode.containsKey(sansZeros) ? sansZeros : null;
        }
        return null;
    }
}
