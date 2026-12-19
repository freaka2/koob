package com.koob.domaine.service;

import com.koob.domaine.modele.acces.Contact;
import com.koob.domaine.port.entrant.PublierSecurite;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * Fichier {@code security.txt} (RFC 9116) : contact pour signaler une faille, et date d'expiration recalculée à
 * chaque lecture (un an plus tard), pour que le fichier ne se périme jamais sur un serveur oublié.
 */
public final class ServiceSecurite implements PublierSecurite {

    static final Duration VALIDITE = Duration.ofDays(365);

    private final String contact;
    private final Clock horloge;

    /** @param contact adresse e-mail ou page https ; vide = pas de fichier */
    public ServiceSecurite(String contact, Clock horloge) {
        this.contact = contact == null ? "" : contact.strip();
        this.horloge = horloge;
        if (!this.contact.isEmpty() && !Contact.valide(this.contact)) {
            throw new IllegalArgumentException("Contact de sécurité invalide : une adresse e-mail "
                    + "(securite@exemple.fr) ou une adresse https est attendue, pas « " + this.contact + " »");
        }
    }

    @Override
    public Optional<String> securiteTxt() {
        if (contact.isEmpty()) {
            return Optional.empty();
        }
        String uri = Contact.email(contact) ? "mailto:" + contact : contact;
        String expire = horloge.instant().plus(VALIDITE).truncatedTo(ChronoUnit.DAYS).toString();
        return Optional.of("Contact: " + uri + "\nExpires: " + expire + "\nPreferred-Languages: fr, en\n");
    }
}
