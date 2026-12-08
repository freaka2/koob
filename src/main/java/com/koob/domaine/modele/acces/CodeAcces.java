package com.koob.domaine.modele.acces;

import java.time.Instant;

/**
 * Code d'accès remis à la main par l'administrateur : il ouvre un ou plusieurs espaces de travail, pour une durée
 * et une taille d'import limitées. Le code lui-même n'est jamais conservé, seulement son empreinte.
 *
 * @param id             identifiant public, pour l'administration (le code ne se déduit pas de lui)
 * @param libelle        à qui ou pourquoi le code a été donné
 * @param empreinte      SHA-256 du code normalisé
 * @param espacesMax     espaces de travail (cubes) que le code peut ouvrir
 * @param importMaxMo    taille maximale d'un envoi de fichiers, en Mo
 * @param espacesCrees   espaces déjà ouverts avec ce code
 */
public record CodeAcces(String id, String libelle, String empreinte, Instant creeLe, Instant expireLe, int espacesMax,
                        int importMaxMo, boolean revoque, int espacesCrees) {

    public boolean expire(Instant maintenant) {
        return !maintenant.isBefore(expireLe);
    }

    public boolean utilisable(Instant maintenant) {
        return !revoque && !expire(maintenant) && espacesCrees < espacesMax;
    }

    public CodeAcces avecEspaceCree() {
        return new CodeAcces(id, libelle, empreinte, creeLe, expireLe, espacesMax, importMaxMo, revoque, espacesCrees + 1);
    }

    public CodeAcces revoquer() {
        return new CodeAcces(id, libelle, empreinte, creeLe, expireLe, espacesMax, importMaxMo, true, espacesCrees);
    }
}
