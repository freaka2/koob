package com.koob.domaine.port.entrant;

import java.util.Optional;

/** Cas d'usage : dire où signaler une faille de sécurité de la version hébergée (RFC 9116). */
public interface PublierSecurite {

    /** Contenu de {@code /.well-known/security.txt} ; vide si aucun contact n'est configuré. */
    Optional<String> securiteTxt();
}
