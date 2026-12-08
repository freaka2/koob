package com.koob.domaine.port.sortant;

import com.koob.domaine.modele.acces.CodeAcces;
import com.koob.domaine.modele.acces.Espace;

import java.util.List;

/** Conservation des codes d'accès et des métadonnées des espaces (jamais de donnée de stock ni de clé). */
public interface RegistreAcces {

    List<CodeAcces> codes();

    void enregistrer(CodeAcces code);

    List<Espace> espaces();

    void enregistrer(Espace espace);

    void supprimerEspace(String id);
}
