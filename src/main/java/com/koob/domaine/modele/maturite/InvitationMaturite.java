package com.koob.domaine.modele.maturite;

/**
 * Ce que le consultant indique pour envoyer le questionnaire à distance : à qui, de la part de qui, où renvoyer les
 * réponses, et un mot d'accompagnement.
 *
 * @param contact adresse e-mail où le répondant renvoie son code ; facultative (il peut aussi le recopier)
 */
public record InvitationMaturite(String entreprise, String repondant, String consultant, String contact,
                                 String message) {

    public static final int LONGUEUR_NOM_MAX = EvaluationMaturite.LONGUEUR_NOM_MAX;
    public static final int LONGUEUR_CONTACT_MAX = 254;
    public static final int LONGUEUR_MESSAGE_MAX = 1000;

    public InvitationMaturite {
        entreprise = nettoyer(entreprise);
        repondant = nettoyer(repondant);
        consultant = nettoyer(consultant);
        contact = nettoyer(contact);
        message = nettoyer(message);
        if (entreprise.length() > LONGUEUR_NOM_MAX || repondant.length() > LONGUEUR_NOM_MAX
                || consultant.length() > LONGUEUR_NOM_MAX) {
            throw new IllegalArgumentException("Nom trop long (" + LONGUEUR_NOM_MAX + " caractères au plus)");
        }
        if (message.length() > LONGUEUR_MESSAGE_MAX) {
            throw new IllegalArgumentException("Message trop long (" + LONGUEUR_MESSAGE_MAX + " caractères au plus)");
        }
        if (!contact.isEmpty() && !adresseValide(contact)) {
            throw new IllegalArgumentException("Adresse e-mail invalide : " + contact);
        }
    }

    private static String nettoyer(String texte) {
        return texte == null ? "" : texte.strip();
    }

    /**
     * Adresse simple, mise telle quelle dans un lien {@code mailto:} : lettres et chiffres ASCII, « . _ + - », un seul
     * « @ » avec au moins un caractère avant et un point dans le domaine.
     */
    static boolean adresseValide(String adresse) {
        int arobase = adresse.indexOf('@');
        if (adresse.length() > LONGUEUR_CONTACT_MAX || arobase <= 0 || arobase != adresse.lastIndexOf('@')) {
            return false;
        }
        String domaine = adresse.substring(arobase + 1);
        boolean caracteresPermis = adresse.chars().allMatch(c -> c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z'
                || c >= '0' && c <= '9' || c == '.' || c == '_' || c == '+' || c == '-' || c == '@');
        return caracteresPermis && domaine.indexOf('.') > 0 && !domaine.endsWith(".") && !domaine.contains("..");
    }
}
