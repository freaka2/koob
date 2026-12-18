package com.koob.infra.hebergement;

import com.koob.domaine.modele.acces.AccesRefuseException;
import com.koob.domaine.modele.mapping.Mapping;
import com.koob.domaine.port.sortant.CoffreEspaces;
import com.koob.infra.json.Chiffrement;
import com.koob.infra.json.DepotDecisionsJson;
import com.koob.infra.json.DepotHistoriqueJson;
import com.koob.infra.json.DepotNotesJson;
import com.koob.infra.json.DepotActionsJson;
import com.koob.infra.json.DepotEvaluationsJson;
import com.koob.infra.json.DepotFichesA3Json;
import com.koob.infra.json.DepotAccompagnementJson;
import com.koob.infra.json.DepotScenariosJson;
import com.koob.infra.mapping.DepotMappingsJson;
import com.koob.infra.organisation.DepotOrganisationJson;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Un répertoire par espace, dont tous les fichiers sont chiffrés en AES-256-GCM avec des clés dérivées de la clé
 * de l'espace. La clé n'est jamais écrite : seul un petit fichier témoin chiffré permet de vérifier qu'une clé
 * présentée est la bonne.
 *
 * <p>Un espace ouvert reste en mémoire tant qu'il sert, puis quelques minutes : sa clé dérivée et ses données
 * déchiffrées n'existent qu'en mémoire, pendant ce temps-là.</p>
 */
public final class CoffreEspacesFichiers implements CoffreEspaces {

    private static final String TEMOIN = "temoin.bin";
    private static final byte[] TEMOIN_CLAIR = "koob".getBytes(StandardCharsets.US_ASCII);
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private final Path racine;
    private final JsonMapper json;
    private final List<Mapping> mappingsPredefinis;
    private final int memoireMaxMo;
    private final Clock horloge;
    private final SecureRandom aleatoire = new SecureRandom();
    private final Map<String, Ouvert> ouverts = new ConcurrentHashMap<>();
    private final Map<String, Object> verrous = new ConcurrentHashMap<>();

    private static final class Ouvert {
        final byte[] empreinteCle;
        final EspaceCourant.Depots depots;
        int utilisateurs;
        Instant dernierUsage;

        Ouvert(byte[] empreinteCle, EspaceCourant.Depots depots, Instant maintenant) {
            this.empreinteCle = empreinteCle;
            this.depots = depots;
            this.dernierUsage = maintenant;
        }
    }

    public CoffreEspacesFichiers(Path racine, JsonMapper json, List<Mapping> mappingsPredefinis, int memoireMaxMo,
                                 Clock horloge) {
        this.racine = racine;
        this.json = json;
        this.mappingsPredefinis = List.copyOf(mappingsPredefinis);
        this.memoireMaxMo = memoireMaxMo;
        this.horloge = horloge;
    }

    @Override
    public String creer(String idEspace) {
        byte[] cle = new byte[32];
        aleatoire.nextBytes(cle);
        Path dossier = dossier(idEspace);
        try {
            Files.createDirectories(dossier);
            Files.write(dossier.resolve(TEMOIN), Chiffrement.aesGcm(cle).chiffrer(TEMOIN_CLAIR));
        } catch (IOException e) {
            throw new UncheckedIOException("Création de l'espace impossible", e);
        }
        return B64.encodeToString(cle);
    }

    @Override
    public Ouverture ouvrir(String idEspace, String cle) {
        byte[] octets = decoder(cle);
        byte[] empreinte = sha256(octets);
        Ouvert ouvert;
        synchronized (verrou(idEspace)) {
            ouvert = ouverts.get(idEspace);
            if (ouvert != null) {
                if (!MessageDigest.isEqual(ouvert.empreinteCle, empreinte)) {
                    throw AccesRefuseException.nonAuthentifie("Clé incorrecte pour cet espace");
                }
            } else {
                ouvert = new Ouvert(empreinte, charger(idEspace, octets), horloge.instant());
                ouverts.put(idEspace, ouvert);
            }
            ouvert.utilisateurs++;
        }
        EspaceCourant.definir(ouvert.depots);
        Ouvert final_ = ouvert;
        return () -> {
            EspaceCourant.effacer();
            synchronized (verrou(idEspace)) {
                final_.utilisateurs--;
                final_.dernierUsage = horloge.instant();
            }
        };
    }

    private EspaceCourant.Depots charger(String idEspace, byte[] cle) {
        Path dossier = dossier(idEspace);
        Path temoin = dossier.resolve(TEMOIN);
        if (!Files.exists(temoin)) {
            throw AccesRefuseException.nonAuthentifie("Espace inconnu ou supprimé");
        }
        Chiffrement chiffrement = Chiffrement.aesGcm(cle);
        try {
            if (!MessageDigest.isEqual(chiffrement.dechiffrer(Files.readAllBytes(temoin)), TEMOIN_CLAIR)) {
                throw AccesRefuseException.nonAuthentifie("Clé incorrecte pour cet espace");
            }
        } catch (IllegalStateException e) {
            throw AccesRefuseException.nonAuthentifie("Clé incorrecte pour cet espace");
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture de l'espace impossible", e);
        }
        return new EspaceCourant.Depots(
                new EntrepotChiffre(dossier, Chiffrement.deriver(cle, "koob/cube"), chiffrement, json, memoireMaxMo),
                new DepotMappingsJson(json, dossier.resolve("mappings"), mappingsPredefinis, chiffrement),
                new DepotScenariosJson(json, dossier.resolve("scenarios"), chiffrement),
                new DepotDecisionsJson(json, dossier.resolve("decisions"), chiffrement),
                new DepotOrganisationJson(json, dossier.resolve("organisation.bin"), chiffrement),
                new DepotHistoriqueJson(json, dossier.resolve("historique"), chiffrement),
                new DepotNotesJson(json, dossier.resolve("notes"), chiffrement),
                new DepotActionsJson(json, dossier.resolve("actions"), chiffrement),
                new DepotEvaluationsJson(json, dossier.resolve("maturite"), chiffrement),
                new DepotFichesA3Json(json, dossier.resolve("a3"), chiffrement),
                new DepotAccompagnementJson(json, dossier.resolve("accompagnement"), chiffrement),
                new Correspondances(dossier.resolve("correspondances.bin"), chiffrement));
    }

    @Override
    public Optional<byte[]> lireCorrespondances() {
        return EspaceCourant.exiger().correspondances().lire();
    }

    @Override
    public void enregistrerCorrespondances(byte[] contenu) {
        EspaceCourant.exiger().correspondances().enregistrer(contenu);
    }

    /** Libère la mémoire des espaces inutilisés depuis plus longtemps que le délai. */
    public void fermerInactifs(Duration delai) {
        Instant limite = horloge.instant().minus(delai);
        for (String id : List.copyOf(ouverts.keySet())) {
            synchronized (verrou(id)) {
                Ouvert o = ouverts.get(id);
                if (o != null && o.utilisateurs == 0 && !o.dernierUsage.isAfter(limite)) {
                    ouverts.remove(id);
                    o.depots.cube().close();
                }
            }
        }
    }

    /** Nombre d'espaces chargés en mémoire. */
    public int nbOuverts() {
        return ouverts.size();
    }

    @Override
    public void detruire(String idEspace) {
        synchronized (verrou(idEspace)) {
            Ouvert o = ouverts.remove(idEspace);
            if (o != null) {
                o.depots.cube().close();
            }
            Path dossier = dossier(idEspace);
            if (Files.exists(dossier)) {
                try (Stream<Path> chemins = Files.walk(dossier)) {
                    for (Path p : chemins.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(p);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException("Suppression de l'espace impossible", e);
                }
            }
        }
        verrous.remove(idEspace);
    }

    @Override
    public long taille(String idEspace) {
        Path dossier = dossier(idEspace);
        if (!Files.exists(dossier)) {
            return 0;
        }
        try (Stream<Path> chemins = Files.walk(dossier)) {
            return chemins.filter(Files::isRegularFile).mapToLong(p -> {
                try {
                    return Files.size(p);
                } catch (IOException e) {
                    return 0;
                }
            }).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    private Object verrou(String idEspace) {
        return verrous.computeIfAbsent(idEspace, k -> new Object());
    }

    /** L'identifiant vient du registre (20 caractères de l'alphabet de Crockford) : pas de traversée de chemin. */
    private Path dossier(String idEspace) {
        if (idEspace == null || !idEspace.matches("[0-9A-Z]{20}")) {
            throw new IllegalArgumentException("Identifiant d'espace invalide");
        }
        return racine.resolve(idEspace);
    }

    private static byte[] decoder(String cle) {
        try {
            byte[] octets = Base64.getUrlDecoder().decode(cle);
            if (octets.length != 32) {
                throw AccesRefuseException.nonAuthentifie("Clé d'accès mal formée");
            }
            return octets;
        } catch (IllegalArgumentException e) {
            throw AccesRefuseException.nonAuthentifie("Clé d'accès mal formée");
        }
    }

    private static byte[] sha256(byte[] octets) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(octets);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
