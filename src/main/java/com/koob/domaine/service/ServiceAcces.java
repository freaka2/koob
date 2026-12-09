package com.koob.domaine.service;

import com.koob.domaine.modele.acces.AccesRefuseException;
import com.koob.domaine.modele.acces.CodeAcces;
import com.koob.domaine.modele.acces.CodeCree;
import com.koob.domaine.modele.acces.DemandeCode;
import com.koob.domaine.modele.acces.Espace;
import com.koob.domaine.modele.acces.EspaceCree;
import com.koob.domaine.modele.acces.EtatHebergement;
import com.koob.domaine.modele.acces.ReglesHebergement;
import com.koob.domaine.port.entrant.GererAcces;
import com.koob.domaine.port.sortant.CoffreEspaces;
import com.koob.domaine.port.sortant.RegistreAcces;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Codes d'accès donnés à la main et espaces de travail chiffrés de la version hébergée.
 *
 * <p>Le code en clair n'est jamais conservé (seulement son empreinte SHA-256), ni la clé d'un espace : un
 * espace dont la clé est perdue est illisible, y compris pour l'administrateur.</p>
 */
public final class ServiceAcces implements GererAcces {

    /** Alphabet de Crockford : sans I, L, O ni U, pour un code facile à dicter et à recopier. */
    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final Duration MAJ_DERNIER_ACCES = Duration.ofMinutes(1);

    private final RegistreAcces registre;
    private final CoffreEspaces coffre;
    private final ReglesHebergement regles;
    private final Clock horloge;
    private final SecureRandom aleatoire = new SecureRandom();

    public ServiceAcces(RegistreAcces registre, CoffreEspaces coffre, ReglesHebergement regles, Clock horloge) {
        this.registre = registre;
        this.coffre = coffre;
        this.regles = regles;
        this.horloge = horloge;
    }

    @Override
    public EtatHebergement etat() {
        String contact = regles.actif() && !regles.contact().isEmpty() ? regles.contact() : null;
        return new EtatHebergement(regles.actif(), regles.actif() && regles.demoLibre(), regles.actif() && regles.adminActif(),
                contact);
    }

    // ---- Espaces ----

    @Override
    public synchronized EspaceCree creerEspace(String code) {
        exigerHebergement();
        Instant maintenant = horloge.instant();
        if (registre.espaces().size() >= regles.espacesMax()) {
            throw AccesRefuseException.interdit("Le serveur de démonstration est complet pour le moment : réessayez plus tard");
        }
        String codeId;
        Instant expireLe;
        int importMaxMo;
        if (code == null || code.isBlank()) {
            if (!regles.demoLibre()) {
                throw AccesRefuseException.nonAuthentifie("Un code d'accès est nécessaire");
            }
            codeId = null;
            expireLe = maintenant.plus(regles.dureeDemo());
            importMaxMo = 0;
        } else {
            String empreinte = empreinte(normaliser(code));
            CodeAcces trouve = registre.codes().stream()
                    .filter(c -> MessageDigest.isEqual(c.empreinte().getBytes(StandardCharsets.US_ASCII),
                            empreinte.getBytes(StandardCharsets.US_ASCII)))
                    .findFirst()
                    .orElseThrow(() -> AccesRefuseException.nonAuthentifie("Code d'accès inconnu"));
            if (trouve.revoque() || trouve.expire(maintenant)) {
                throw AccesRefuseException.nonAuthentifie("Ce code d'accès n'est plus valable");
            }
            if (trouve.espacesCrees() >= trouve.espacesMax()) {
                throw AccesRefuseException.interdit("Ce code a déjà ouvert tous ses espaces (" + trouve.espacesMax() + ")");
            }
            registre.enregistrer(trouve.avecEspaceCree());
            codeId = trouve.id();
            expireLe = trouve.expireLe();
            importMaxMo = trouve.importMaxMo();
        }
        String id = aleatoire(20);
        String cle = coffre.creer(id);
        Espace espace = new Espace(id, codeId, maintenant, expireLe, maintenant, importMaxMo);
        registre.enregistrer(espace);
        return new EspaceCree(id + "." + cle, espace);
    }

    @Override
    public Session entrer(String jeton) {
        exigerHebergement();
        String[] parties = decouper(jeton);
        Instant maintenant = horloge.instant();
        Espace espace = espace(parties[0])
                .orElseThrow(() -> AccesRefuseException.nonAuthentifie("Espace inconnu ou supprimé"));
        if (!accessible(espace, maintenant)) {
            throw AccesRefuseException.nonAuthentifie("Cet espace a expiré : ses données vont être supprimées");
        }
        CoffreEspaces.Ouverture ouverture = coffre.ouvrir(espace.id(), parties[1]);
        if (Duration.between(espace.dernierAcces(), maintenant).compareTo(MAJ_DERNIER_ACCES) > 0) {
            synchronized (this) {
                espace(espace.id()).ifPresent(e -> registre.enregistrer(e.accede(maintenant)));
            }
        }
        return new Session() {
            @Override
            public Espace espace() {
                return espace;
            }

            @Override
            public void close() {
                ouverture.close();
            }
        };
    }

    @Override
    public void supprimerEspace(String jeton) {
        String id;
        try (Session session = entrer(jeton)) {
            id = session.espace().id();
        }
        detruire(id);
    }

    // ---- Administration ----

    @Override
    public void verifierAdmin(String jetonAdmin) {
        exigerHebergement();
        if (!regles.adminActif()) {
            throw AccesRefuseException.nonAuthentifie("Administration désactivée : aucun jeton d'administration n'est configuré");
        }
        if (jetonAdmin == null || !MessageDigest.isEqual(
                empreinte(jetonAdmin).getBytes(StandardCharsets.US_ASCII),
                empreinte(regles.jetonAdmin()).getBytes(StandardCharsets.US_ASCII))) {
            throw AccesRefuseException.nonAuthentifie("Jeton d'administration incorrect");
        }
    }

    @Override
    public synchronized CodeCree creerCode(DemandeCode demande) {
        exigerHebergement();
        Instant maintenant = horloge.instant();
        String brut = aleatoire(16);
        String code = String.join("-", brut.substring(0, 4), brut.substring(4, 8), brut.substring(8, 12), brut.substring(12));
        CodeAcces details = new CodeAcces(aleatoire(8).toLowerCase(Locale.ROOT), demande.libelle(), empreinte(brut),
                maintenant, maintenant.plus(Duration.ofDays(demande.dureeJours())), demande.espacesMax(),
                demande.importMaxMo(), false, 0);
        registre.enregistrer(details);
        return new CodeCree(code, details);
    }

    @Override
    public List<CodeAcces> codes() {
        return registre.codes().stream().sorted(Comparator.comparing(CodeAcces::creeLe).reversed()).toList();
    }

    @Override
    public synchronized void revoquerCode(String id) {
        CodeAcces code = registre.codes().stream().filter(c -> c.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Code inconnu : " + id));
        registre.enregistrer(code.revoquer());
    }

    @Override
    public List<Espace> espaces() {
        return registre.espaces().stream().sorted(Comparator.comparing(Espace::creeLe).reversed()).toList();
    }

    @Override
    public long taille(String idEspace) {
        return coffre.taille(idEspace);
    }

    @Override
    public Optional<byte[]> correspondances() {
        exigerHebergement();
        return coffre.lireCorrespondances();
    }

    @Override
    public void enregistrerCorrespondances(byte[] contenu) {
        exigerHebergement();
        if (contenu == null || contenu.length == 0) {
            throw new IllegalArgumentException("Table de correspondance vide");
        }
        if (contenu.length > CORRESPONDANCES_MAX_OCTETS) {
            throw new IllegalArgumentException("Table de correspondance trop volumineuse (64 Mo au plus)");
        }
        coffre.enregistrerCorrespondances(contenu);
    }

    @Override
    public int purger() {
        if (!regles.actif()) {
            return 0;
        }
        Instant maintenant = horloge.instant();
        List<Espace> aSupprimer = registre.espaces().stream().filter(e -> !accessible(e, maintenant)).toList();
        aSupprimer.forEach(e -> detruire(e.id()));
        return aSupprimer.size();
    }

    // ---- Interne ----

    /** Ni expiré, ni inactif trop longtemps, ni ouvert par un code révoqué. */
    private boolean accessible(Espace espace, Instant maintenant) {
        if (!maintenant.isBefore(espace.expireLe())
                || espace.dernierAcces().plus(regles.inactiviteMax()).isBefore(maintenant)) {
            return false;
        }
        if (espace.codeId() == null) {
            return true;
        }
        return registre.codes().stream().filter(c -> c.id().equals(espace.codeId())).findFirst()
                .map(c -> !c.revoque())
                .orElse(false);
    }

    private synchronized void detruire(String id) {
        coffre.detruire(id);
        registre.supprimerEspace(id);
    }

    private Optional<Espace> espace(String id) {
        return registre.espaces().stream().filter(e -> e.id().equals(id)).findFirst();
    }

    private void exigerHebergement() {
        if (!regles.actif()) {
            throw new IllegalStateException("Fonction réservée à la version hébergée");
        }
    }

    private static String[] decouper(String jeton) {
        if (jeton == null) {
            throw AccesRefuseException.nonAuthentifie("Clé d'accès absente : ouvrez votre espace avec votre lien ou votre clé");
        }
        String[] parties = jeton.strip().split("\\.", 2);
        if (parties.length != 2 || !parties[0].matches("[0-9A-Z]{20}") || !parties[1].matches("[A-Za-z0-9_-]{20,100}")) {
            throw AccesRefuseException.nonAuthentifie("Clé d'accès mal formée");
        }
        return parties;
    }

    /** Majuscules, sans séparateurs ; O, I et L lus comme 0, 1 et 1 (erreurs de recopie courantes). */
    static String normaliser(String code) {
        return code.toUpperCase(Locale.ROOT).replaceAll("[\\s-]", "")
                .replace('O', '0').replace('I', '1').replace('L', '1');
    }

    private String aleatoire(int longueur) {
        StringBuilder sb = new StringBuilder(longueur);
        for (int i = 0; i < longueur; i++) {
            sb.append(ALPHABET.charAt(aleatoire.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    static String empreinte(String texte) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(texte.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
