package com.koob.domaine.modele.probleme;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.koob.domaine.modele.Identifiants;

/**
 * Une résolution de problème au format A3 : le problème tient sur une feuille, de son contexte à sa solution
 * généralisée. Les contre-mesures sont des actions du plan d'actions, suivies dans les rituels comme les autres.
 *
 * @param code            article concerné ; vide pour un problème général
 * @param site            site de l'article ; vide pour tous les sites
 * @param contexte        pourquoi ce problème compte (client, coût, sécurité)
 * @param situation       ce qui se passe aujourd'hui, chiffres à l'appui
 * @param pourquoi        les « 5 pourquoi » : chaque réponse est la cause de la précédente
 * @param causeRacine     cause sur laquelle agir
 * @param contreMesures   identifiants des actions du plan qui traitent la cause, dans l'ordre où elles ont été posées
 * @param efficacite      verdict après les contre-mesures ; nul tant qu'il n'est pas posé
 * @param resultat        ce que montre l'indicateur après les contre-mesures
 * @param standardisation ce qui est généralisé : standard, autres articles, autres sites
 */
public record FicheA3(String id, String titre, String responsable, String code, String site, String contexte,
                      String situation, Objectif objectif, List<String> pourquoi, String causeRacine,
                      List<String> contreMesures, Efficacite efficacite, String resultat, String standardisation,
                      Instant creeLe, Instant modifieLe) {

    public static final int LONGUEUR_TITRE_MAX = 200;
    public static final int LONGUEUR_RESPONSABLE_MAX = 80;
    public static final int LONGUEUR_TEXTE_MAX = 2000;
    public static final int LONGUEUR_POURQUOI_MAX = 300;
    /** La méthode en compte cinq ; au-delà, l'analyse tourne en rond. */
    public static final int NB_POURQUOI_MAX = 5;
    public static final int NB_CONTRE_MESURES_MAX = 30;

    public FicheA3 {
        Identifiants.exiger(id, "fiche A3");
        if (titre == null || titre.isBlank()) {
            throw new IllegalArgumentException("Une fiche A3 doit nommer le problème");
        }
        titre = texte(titre, LONGUEUR_TITRE_MAX, "Titre");
        responsable = texte(responsable, LONGUEUR_RESPONSABLE_MAX, "Responsable");
        code = texte(code, LONGUEUR_RESPONSABLE_MAX, "Code article");
        site = code.isEmpty() ? "" : texte(site, LONGUEUR_RESPONSABLE_MAX, "Site");
        contexte = texte(contexte, LONGUEUR_TEXTE_MAX, "Contexte");
        situation = texte(situation, LONGUEUR_TEXTE_MAX, "Situation actuelle");
        objectif = objectif == null ? Objectif.VIDE : objectif;
        pourquoi = pourquoi(pourquoi);
        causeRacine = texte(causeRacine, LONGUEUR_TEXTE_MAX, "Cause racine");
        contreMesures = contreMesures(contreMesures);
        resultat = texte(resultat, LONGUEUR_TEXTE_MAX, "Résultat");
        standardisation = texte(standardisation, LONGUEUR_TEXTE_MAX, "Standardisation");
    }

    /** Texte nettoyé (espaces en tête et en fin retirés, nul devient vide) et borné. */
    static String texte(String valeur, int longueurMax, String nom) {
        String t = valeur == null ? "" : valeur.strip();
        if (t.length() > longueurMax) {
            throw new IllegalArgumentException(nom + " trop long (" + longueurMax + " caractères au plus)");
        }
        return t;
    }

    /** Les réponses aux « pourquoi » dans l'ordre, les cases vides de fin retirées ; un trou au milieu reste vide. */
    private static List<String> pourquoi(List<String> reponses) {
        List<String> liste = new ArrayList<>();
        if (reponses != null) {
            for (String r : reponses) {
                liste.add(texte(r, LONGUEUR_POURQUOI_MAX, "Réponse à un « pourquoi »"));
            }
        }
        while (!liste.isEmpty() && liste.getLast().isEmpty()) {
            liste.removeLast();
        }
        if (liste.size() > NB_POURQUOI_MAX) {
            throw new IllegalArgumentException("Cinq « pourquoi » au plus");
        }
        return List.copyOf(liste);
    }

    private static List<String> contreMesures(List<String> ids) {
        if (ids == null) {
            return List.of();
        }
        if (ids.size() > NB_CONTRE_MESURES_MAX) {
            throw new IllegalArgumentException("Trop de contre-mesures (" + NB_CONTRE_MESURES_MAX
                    + " au plus) : découpez le problème");
        }
        return ids.stream().map(i -> Identifiants.exiger(i, "action")).distinct().toList();
    }

    /** La même fiche avec d'autres contre-mesures. */
    public FicheA3 avecContreMesures(List<String> ids, Efficacite verdict, Instant le) {
        return new FicheA3(id, titre, responsable, code, site, contexte, situation, objectif, pourquoi, causeRacine,
                ids, verdict, resultat, standardisation, creeLe, le);
    }
}
