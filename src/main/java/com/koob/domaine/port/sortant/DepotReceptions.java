package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.appro.ReceptionAchat;

import java.util.List;

/** Réceptions de commandes d'achat, effacées à chaque nouvel import d'articles et de mouvements. */
public interface DepotReceptions {

    /** Aucune réception : koob fonctionne alors avec les délais de l'ERP. */
    DepotReceptions VIDE = new DepotReceptions() {
        @Override
        public void remplacer(List<ReceptionAchat> receptions) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ReceptionAchat> toutes() {
            return List.of();
        }

        @Override
        public String version() {
            return "aucune-reception";
        }
    };

    void remplacer(List<ReceptionAchat> receptions);

    List<ReceptionAchat> toutes();

    /** Comme {@link EntrepotCube#version()} : change à chaque remplacement, {@code null} si inconnu. */
    default String version() {
        return null;
    }
}
