package com.koob.domaine.service;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.Tableau;
import com.koob.domaine.modele.mapping.ApercuFichier;
import com.koob.domaine.modele.mapping.ChampCible;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.modele.mapping.MappingIntrouvableException;
import com.koob.domaine.port.entrant.GererMappings;
import com.koob.domaine.port.sortant.DepotMappings;
import com.koob.domaine.port.sortant.LecteurTableau;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ServiceMapping implements GererMappings {

    static final int NB_LIGNES_APERCU = 10;
    /** Au-delà, une colonne n'est pas une liste de codes : on ne renvoie pas ses valeurs distinctes. */
    static final int MAX_VALEURS_DISTINCTES = 50;

    private final DepotMappings depot;
    private final LecteurTableau lecteur;

    public ServiceMapping(DepotMappings depot, LecteurTableau lecteur) {
        this.depot = depot;
        this.lecteur = lecteur;
    }

    @Override
    public List<Mapping> lister() {
        return depot.lister();
    }

    @Override
    public Mapping obtenir(String id) {
        return depot.obtenir(id).orElseThrow(() -> new MappingIntrouvableException(id));
    }

    @Override
    public Mapping enregistrer(Mapping mapping) {
        depot.obtenir(mapping.id()).filter(Mapping::predefini).ifPresent(existant -> {
            throw new IllegalArgumentException("Le mapping « " + existant.libelle()
                    + " » est prédéfini : dupliquez-le sous un autre identifiant pour l'adapter");
        });
        List<String> anomalies = mapping.anomalies();
        if (!anomalies.isEmpty()) {
            throw new IllegalArgumentException("Mapping incomplet : " + String.join(" ; ", anomalies));
        }
        Mapping utilisateur = mapping.avecPredefini(false);
        depot.enregistrer(utilisateur);
        return utilisateur;
    }

    @Override
    public void supprimer(String id) {
        Mapping mapping = obtenir(id);
        if (mapping.predefini()) {
            throw new IllegalArgumentException("Un mapping prédéfini ne peut pas être supprimé");
        }
        depot.supprimer(id);
    }

    @Override
    public ApercuFichier apercu(FichierExtraction fichier) {
        Tableau tableau = lecteur.lire(fichier);
        // Un seul passage sur le fichier : premières lignes, nombre de lignes et valeurs distinctes ensemble.
        int nbColonnes = tableau.entetes().size();
        List<List<String>> premieres = new ArrayList<>();
        List<Set<String>> distinctes = new ArrayList<>();
        for (int i = 0; i < nbColonnes; i++) {
            distinctes.add(new LinkedHashSet<>());
        }
        long nbLignes = 0;
        for (Tableau.Ligne ligne : tableau.lignes()) {
            if (premieres.size() < NB_LIGNES_APERCU) {
                premieres.add(ligne.champs());
            }
            nbLignes++;
            for (int i = 0; i < nbColonnes; i++) {
                Set<String> valeurs = distinctes.get(i);
                String valeur = ligne.valeur(i);
                if (valeurs.size() <= MAX_VALEURS_DISTINCTES && !valeur.isEmpty()) {
                    valeurs.add(valeur);
                }
            }
        }
        Map<String, List<String>> valeursDistinctes = new LinkedHashMap<>();
        for (int i = 0; i < nbColonnes; i++) {
            Set<String> valeurs = distinctes.get(i);
            if (!valeurs.isEmpty() && valeurs.size() <= MAX_VALEURS_DISTINCTES) {
                valeursDistinctes.put(tableau.entetes().get(i), valeurs.stream().sorted().toList());
            }
        }
        return new ApercuFichier(fichier.nature(), tableau.entetes(), premieres, Math.toIntExact(nbLignes),
                proposer(tableau, ChampCible.de(fichier.nature())), valeursDistinctes);
    }

    /** Pour chaque champ, la première colonne dont l'en-tête est un synonyme connu ; une colonne ne sert qu'une fois. */
    static Map<ChampCible, String> proposer(Tableau tableau, List<ChampCible> champs) {
        Map<ChampCible, String> proposition = new EnumMap<>(ChampCible.class);
        Set<Integer> utilisees = new HashSet<>();
        for (ChampCible champ : champs) {
            for (String synonyme : champ.synonymes()) {
                int index = tableau.colonne(synonyme);
                if (index >= 0 && utilisees.add(index)) {
                    proposition.put(champ, tableau.entetes().get(index));
                    break;
                }
            }
        }
        return proposition;
    }
}
