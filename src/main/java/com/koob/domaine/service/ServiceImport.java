package com.koob.domaine.service;

import com.koob.domaine.modele.Article;
import com.koob.domaine.modele.CleArticle;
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
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Predicate;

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
        return charger(applicateur, tableaux.get(NatureFichier.ARTICLES), tableaux.get(NatureFichier.MOUVEMENTS));
    }

    /**
     * Les articles sont lus d'abord, en entier ; les mouvements passent ensuite du fichier à l'entrepôt ligne à
     * ligne, sans être gardés en mémoire : la taille d'une extraction n'est pas bornée par la mémoire du serveur.
     */
    private ResumeImport charger(AppliqueurMapping applicateur, Tableau tableauArticles, Tableau tableauMouvements) {
        List<Rejet> rejets = new ArrayList<>();

        // Un article en double (même code, même site) : on garde la dernière occurrence.
        Map<CleArticle, Article> articles = new LinkedHashMap<>();
        for (Article article : applicateur.articles(tableauArticles, rejets)) {
            if (articles.put(article.cle(), article) != null) {
                rejets.add(new Rejet("articles", 0,
                        "Article " + article.code() + " en double sur le site " + article.site() + " : dernière ligne retenue"));
            }
        }
        if (articles.isEmpty()) {
            throw new ExtractionInvalideException("L'extraction ne contient aucun article exploitable");
        }

        // Un mouvement doit porter sur un article connu, sinon il ne peut être ni valorisé ni classé.
        Iterable<MouvementStock> traduits = applicateur.mouvements(tableauMouvements, rejets);
        Map<CleArticle, Integer> inconnus = new LinkedHashMap<>();
        int[] retenus = {0};
        Iterable<MouvementStock> connus = () -> filtrer(traduits.iterator(), mouvement -> {
            if (articles.containsKey(mouvement.cleArticle())) {
                retenus[0]++;
                return true;
            }
            inconnus.merge(mouvement.cleArticle(), 1, Integer::sum);
            return false;
        });
        entrepot.remplacer(List.copyOf(articles.values()), connus);

        inconnus.forEach((cle, nb) -> rejets.add(new Rejet("mouvements", 0,
                nb + " mouvement(s) sur l'article " + cle.code() + " (site " + cle.site() + ") absent du fichier articles")));
        return ResumeImport.de(articles.size(), retenus[0], rejets);
    }

    private static <T> Iterator<T> filtrer(Iterator<T> source, Predicate<T> garder) {
        return new Iterator<>() {
            private T suivant;

            @Override
            public boolean hasNext() {
                while (suivant == null && source.hasNext()) {
                    T candidat = source.next();
                    if (garder.test(candidat)) {
                        suivant = candidat;
                    }
                }
                return suivant != null;
            }

            @Override
            public T next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                T element = suivant;
                suivant = null;
                return element;
            }
        };
    }
}
