package com.koob.domaine.modele.acces;

/**
 * Espace qui vient d'être ouvert. Le jeton (« identifiant.clé ») n'est montré qu'une fois à son utilisateur :
 * koob ne garde pas la clé, perdue elle ne peut pas être régénérée.
 */
public record EspaceCree(String jeton, Espace espace) {
}
