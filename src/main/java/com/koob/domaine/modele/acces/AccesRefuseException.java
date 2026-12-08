package com.koob.domaine.modele.acces;

/** Accès refusé : jeton absent ou faux (non authentifié), ou action interdite à cet espace ou à ce code. */
public final class AccesRefuseException extends RuntimeException {

    private final boolean authentification;

    private AccesRefuseException(String message, boolean authentification) {
        super(message);
        this.authentification = authentification;
    }

    /** Identité non établie : jeton, clé, code ou jeton d'administration absent, faux ou expiré. */
    public static AccesRefuseException nonAuthentifie(String message) {
        return new AccesRefuseException(message, true);
    }

    /** Identité établie, mais action hors des droits (quota atteint, démonstration...). */
    public static AccesRefuseException interdit(String message) {
        return new AccesRefuseException(message, false);
    }

    public boolean authentification() {
        return authentification;
    }
}
