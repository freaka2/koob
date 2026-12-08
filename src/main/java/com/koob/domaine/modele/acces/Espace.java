package com.koob.domaine.modele.acces;

import java.time.Instant;

/**
 * Espace de travail isolé : son propre cube et ses propres réglages, chiffrés avec une clé que seul son
 * utilisateur détient. Ces métadonnées ne contiennent aucune donnée de stock.
 *
 * @param codeId      code d'accès qui l'a ouvert ; nul pour un espace de démonstration
 * @param importMaxMo taille maximale d'un envoi de fichiers ; 0 = pas d'envoi (démonstration sur l'exemple)
 */
public record Espace(String id, String codeId, Instant creeLe, Instant expireLe, Instant dernierAcces,
                     int importMaxMo) {

    public boolean demonstration() {
        return codeId == null;
    }

    public Espace accede(Instant maintenant) {
        return new Espace(id, codeId, creeLe, expireLe, maintenant, importMaxMo);
    }
}
