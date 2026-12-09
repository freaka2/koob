package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.FichierExtraction;
import com.koob.domaine.modele.appro.ApercuCommandes;
import com.koob.domaine.modele.appro.ChampCommande;
import com.koob.domaine.modele.appro.ResumeCommandes;

import java.util.Map;

/** Cas d'usage : charger les commandes d'achat ouvertes, pour en revoir l'échelonnement. */
public interface ImporterCommandesOuvertes {

    ApercuCommandes apercuCommandes(FichierExtraction fichier);

    /**
     * Remplace les commandes ouvertes chargées.
     *
     * @param colonnes colonne de chaque champ ; vide = reconnaissance automatique des en-têtes
     */
    ResumeCommandes importerCommandes(FichierExtraction fichier, Map<ChampCommande, String> colonnes);
}
