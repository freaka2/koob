package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.historique.PhotoArticles;
import com.koob.domaine.modele.historique.PointHistorique;

import java.util.List;
import java.util.Optional;

/** Conservation des indicateurs clés de chaque import. */
public interface DepotHistorique {

    List<PointHistorique> lister();

    /** Ajoute le point, ou remplace celui de même identifiant. */
    void enregistrer(PointHistorique point);

    /** Supprime le point et l'état de ses articles. */
    void supprimer(String id);

    /** Conserve l'état des articles d'un import, sous l'identifiant de son point ; remplace le précédent. */
    void enregistrerArticles(PhotoArticles photo);

    /** État des articles d'un import ; vide pour un import enregistré avant cette fonction. */
    Optional<PhotoArticles> articles(String id);
}
