package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.historique.PointHistorique;

import java.util.List;

/** Conservation des indicateurs clés de chaque import. */
public interface DepotHistorique {

    List<PointHistorique> lister();

    /** Ajoute le point, ou remplace celui de même identifiant. */
    void enregistrer(PointHistorique point);

    void supprimer(String id);
}
