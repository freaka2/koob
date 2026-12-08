package com.koob.domaine.modele.acces;

/** Ce que l'administrateur règle en créant un code d'accès. */
public record DemandeCode(String libelle, int dureeJours, int espacesMax, int importMaxMo) {

    public DemandeCode {
        if (libelle == null || libelle.isBlank()) {
            throw new IllegalArgumentException("Le libellé du code est obligatoire (à qui le donnez-vous ?)");
        }
        libelle = libelle.strip();
        if (libelle.length() > 120) {
            throw new IllegalArgumentException("Libellé trop long (120 caractères au plus)");
        }
        if (dureeJours < 1 || dureeJours > 366) {
            throw new IllegalArgumentException("La durée doit être comprise entre 1 et 366 jours");
        }
        if (espacesMax < 1 || espacesMax > 50) {
            throw new IllegalArgumentException("Le nombre d'espaces doit être compris entre 1 et 50");
        }
        if (importMaxMo < 1 || importMaxMo > 1024) {
            throw new IllegalArgumentException("La taille d'import doit être comprise entre 1 et 1024 Mo");
        }
    }
}
