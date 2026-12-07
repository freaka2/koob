package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
import com.koob.domaine.modele.Extraction;
import com.koob.domaine.modele.ExtractionInvalideException;
import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.MouvementStock;
import com.koob.domaine.modele.NatureFichier;
import com.koob.domaine.modele.Rejet;
import com.koob.domaine.modele.ResumeImport;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.MappingIntrouvableException;
import com.koob.domaine.port.entrant.ImporterExtraction;
import com.koob.domaine.port.sortant.DepotMappings;
import com.koob.domaine.port.sortant.EntrepotCube;
import com.koob.domaine.port.sortant.LecteurTableau;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lit les fichiers bruts, les traduit dans le modèle interne avec le mapping choisi,
 * applique les règles de cohérence, puis remplace le contenu de l'entrepôt.
 */
public final class ServiceImport implements ImporterExtraction {

    private final DepotMappings mappings;
    private final LecteurTableau lecteur;
    private final EntrepotCube entrepot;

    public ServiceImport(DepotMappings mappings, LecteurTableau lecteur, EntrepotCube entrepot) {
        this.mappings = mappings;
        this.lecteur = lecteur;
        this.entrepot = entrepot;
    }

    @Override
    public ResumeImport importer(String idMapping, List<FichierExtraction> fichiers) {
        Mapping mapping = mappings.obtenir(idMapping).orElseThrow(() -> new MappingIntrouvableException(idMapping));
        var applicateur = new AppliqueurMapping(mapping);

        Map<NatureFichier, Tableau> tableaux = new EnumMap<>(NatureFichier.class);
        for (FichierExtraction fichier : fichiers) {
            if (tableaux.put(fichier.nature(), lecteur.lire(fichier)) != null) {
                throw new ExtractionInvalideException("Un seul fichier " + fichier.nature().name().toLowerCase() + " est attendu");
            }
        }
        for (NatureFichier nature : List.of(NatureFichier.ARTICLES, NatureFichier.MOUVEMENTS)) {
            if (!tableaux.containsKey(nature)) {
                throw new ExtractionInvalideException("Fichier " + nature.name().toLowerCase() + " manquant");
            }
        }
        Extraction extraction = applicateur.appliquer(tableaux.get(NatureFichier.ARTICLES), tableaux.get(NatureFichier.MOUVEMENTS));
        return charger(extraction);
    }

    private ResumeImport charger(Extraction extraction) {
        var rejets = new ArrayList<>(extraction.rejets());

        // Un article en double (même code, même site) : on garde la dernière occurrence.
        Map<CleArticle, Article> articles = new LinkedHashMap<>();
        for (Article article : extraction.articles()) {
            if (articles.put(article.cle(), article) != null) {
                rejets.add(new Rejet("articles", 0,
                        "Article " + article.code() + " en double sur le site " + article.site() + " : dernière ligne retenue"));
            }
        }

        // Un mouvement doit porter sur un article connu, sinon il ne peut être ni valorisé ni classé.
        List<MouvementStock> mouvements = new ArrayList<>(extraction.mouvements().size());
        Map<CleArticle, Integer> inconnus = new LinkedHashMap<>();
        for (MouvementStock mouvement : extraction.mouvements()) {
            if (articles.containsKey(mouvement.cleArticle())) {
                mouvements.add(mouvement);
            } else {
                inconnus.merge(mouvement.cleArticle(), 1, Integer::sum);
            }
        }
        inconnus.forEach((cle, nb) -> rejets.add(new Rejet("mouvements", 0,
                nb + " mouvement(s) sur l'article " + cle.code() + " (site " + cle.site() + ") absent du fichier articles")));

        if (articles.isEmpty()) {
            throw new ExtractionInvalideException("L'extraction ne contient aucun article exploitable");
        }
        entrepot.remplacer(List.copyOf(articles.values()), mouvements);
        return ResumeImport.de(articles.size(), mouvements.size(), rejets);
    }
}
