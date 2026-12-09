package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.appro.CommandeOuverte;

import java.util.List;

/** Commandes d'achat ouvertes, effacées à chaque nouvel import d'articles et de mouvements. */
public interface DepotCommandesOuvertes {

    /** Aucune commande ouverte connue. */
    DepotCommandesOuvertes VIDE = new DepotCommandesOuvertes() {
        @Override
        public void remplacerCommandesOuvertes(List<CommandeOuverte> commandes) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<CommandeOuverte> commandesOuvertes() {
            return List.of();
        }
    };

    void remplacerCommandesOuvertes(List<CommandeOuverte> commandes);

    List<CommandeOuverte> commandesOuvertes();
}
