package com.koob.domaine.modele.probleme;

import java.util.List;

/**
 * Ce que l'utilisateur saisit sur la fiche A3 : le problème, son analyse et le verdict. Les contre-mesures, elles,
 * sont des actions du plan, ajoutées une à une.
 */
public record SaisieA3(String titre, String responsable, String code, String site, String contexte,
                       String situation, Objectif objectif, List<String> pourquoi, String causeRacine,
                       Efficacite efficacite, String resultat, String standardisation) {
}
