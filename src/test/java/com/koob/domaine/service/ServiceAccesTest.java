package com.koob.domaine.service;

import com.koob.domaine.modele.acces.AccesRefuseException;
import com.koob.domaine.modele.acces.CodeAcces;
import com.koob.domaine.modele.acces.DemandeCode;
import com.koob.domaine.modele.acces.Espace;
import com.koob.domaine.modele.acces.ReglesHebergement;
import com.koob.domaine.port.sortant.CoffreEspaces;
import com.koob.domaine.port.sortant.RegistreAcces;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceAccesTest {

    static final class Horloge extends Clock {
        Instant maintenant = Instant.parse("2026-12-08T10:00:00Z");

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return maintenant; }
    }

    static final class Registre implements RegistreAcces {
        final Map<String, CodeAcces> codes = new HashMap<>();
        final Map<String, Espace> espaces = new HashMap<>();

        @Override public List<CodeAcces> codes() { return new ArrayList<>(codes.values()); }
        @Override public void enregistrer(CodeAcces code) { codes.put(code.id(), code); }
        @Override public List<Espace> espaces() { return new ArrayList<>(espaces.values()); }
        @Override public void enregistrer(Espace espace) { espaces.put(espace.id(), espace); }
        @Override public void supprimerEspace(String id) { espaces.remove(id); }
    }

    static final class Coffre implements CoffreEspaces {
        final Map<String, String> cles = new HashMap<>();
        int ouverts;

        @Override public String creer(String id) {
            String cle = "cle-secrete-" + id.toLowerCase();
            cles.put(id, cle);
            return cle;
        }

        @Override public Ouverture ouvrir(String id, String cle) {
            if (!cle.equals(cles.get(id))) {
                throw AccesRefuseException.nonAuthentifie("Clé incorrecte");
            }
            ouverts++;
            return () -> ouverts--;
        }

        @Override public void detruire(String id) { cles.remove(id); }
        @Override public long taille(String id) { return 0; }
        byte[] correspondances;
        @Override public java.util.Optional<byte[]> lireCorrespondances() { return java.util.Optional.ofNullable(correspondances); }
        @Override public void enregistrerCorrespondances(byte[] contenu) { correspondances = contenu; }
    }

    Horloge horloge;
    Registre registre;
    Coffre coffre;
    ServiceAcces service;

    @BeforeEach
    void preparer() {
        horloge = new Horloge();
        registre = new Registre();
        coffre = new Coffre();
        service = new ServiceAcces(registre, coffre, regles(true), horloge);
    }

    static ReglesHebergement regles(boolean demo) {
        return new ReglesHebergement(true, "jeton-admin-suffisamment-long", demo, Duration.ofHours(24),
                Duration.ofDays(30), 100);
    }

    @Test
    void un_code_ouvre_un_nombre_limite_d_espaces_et_n_est_jamais_conserve_en_clair() {
        var cree = service.creerCode(new DemandeCode("Démo client", 30, 2, 50));

        assertThat(cree.code()).matches("[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}");
        assertThat(registre.codes.toString()).doesNotContain(cree.code()).doesNotContain(cree.code().replace("-", ""));

        // Saisie tolérante : minuscules, espaces au lieu des tirets
        var e1 = service.creerEspace(cree.code().toLowerCase().replace("-", " "));
        var e2 = service.creerEspace(cree.code());
        assertThat(e1.espace().importMaxMo()).isEqualTo(50);
        assertThat(e1.espace().expireLe()).isEqualTo(horloge.maintenant.plus(Duration.ofDays(30)));
        assertThat(e1.jeton()).isNotEqualTo(e2.jeton());
        assertThatThrownBy(() -> service.creerEspace(cree.code()))
                .isInstanceOf(AccesRefuseException.class).hasMessageContaining("tous ses espaces");
    }

    @Test
    void la_cle_donne_acces_a_son_espace_et_a_lui_seul() {
        var code = service.creerCode(new DemandeCode("A", 30, 5, 50)).code();
        var a = service.creerEspace(code);
        var b = service.creerEspace(code);

        try (var session = service.entrer(a.jeton())) {
            assertThat(session.espace().id()).isEqualTo(a.espace().id());
            assertThat(coffre.ouverts).isEqualTo(1);
        }
        assertThat(coffre.ouverts).isZero();

        String cleDeB = b.jeton().split("\\.")[1];
        assertThatThrownBy(() -> service.entrer(a.espace().id() + "." + cleDeB))
                .isInstanceOf(AccesRefuseException.class).hasMessageContaining("Clé incorrecte");
        assertThatThrownBy(() -> service.entrer(null)).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> service.entrer("n'importe quoi")).isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void code_inconnu_expire_ou_revoque_refuse() {
        assertThatThrownBy(() -> service.creerEspace("AAAA-BBBB-CCCC-DDDD"))
                .isInstanceOf(AccesRefuseException.class).hasMessageContaining("inconnu");

        var cree = service.creerCode(new DemandeCode("Essai", 7, 3, 50));
        var espace = service.creerEspace(cree.code());
        service.revoquerCode(cree.details().id());
        assertThatThrownBy(() -> service.creerEspace(cree.code())).hasMessageContaining("plus valable");
        assertThatThrownBy(() -> service.entrer(espace.jeton())).isInstanceOf(AccesRefuseException.class);

        var autre = service.creerCode(new DemandeCode("Autre", 7, 3, 50));
        horloge.maintenant = horloge.maintenant.plus(Duration.ofDays(8));
        assertThatThrownBy(() -> service.creerEspace(autre.code())).hasMessageContaining("plus valable");
    }

    @Test
    void la_purge_supprime_les_espaces_expires_inactifs_ou_revoques() {
        var court = service.creerCode(new DemandeCode("Court", 2, 3, 50));
        var long_ = service.creerCode(new DemandeCode("Long", 200, 3, 50));
        service.creerEspace(court.code());
        var actif = service.creerEspace(long_.code());
        service.creerEspace(null);

        horloge.maintenant = horloge.maintenant.plus(Duration.ofDays(3));
        service.entrer(actif.jeton()).close();
        assertThat(service.purger()).isEqualTo(2); // le code court a expiré, la démonstration (24 h) aussi
        assertThat(registre.espaces).containsOnlyKeys(actif.espace().id());
        assertThat(coffre.cles).containsOnlyKeys(actif.espace().id());

        horloge.maintenant = horloge.maintenant.plus(Duration.ofDays(31)); // 31 jours sans utilisation
        assertThat(service.purger()).isEqualTo(1);
        assertThat(registre.espaces).isEmpty();
    }

    @Test
    void demonstration_sans_code_seulement_si_permise_et_sans_envoi_de_fichiers() {
        var demo = service.creerEspace("  ");
        assertThat(demo.espace().demonstration()).isTrue();
        assertThat(demo.espace().importMaxMo()).isZero();
        assertThat(demo.espace().expireLe()).isEqualTo(horloge.maintenant.plus(Duration.ofHours(24)));

        var sansDemo = new ServiceAcces(registre, coffre, regles(false), horloge);
        assertThatThrownBy(() -> sansDemo.creerEspace(null))
                .isInstanceOf(AccesRefuseException.class).hasMessageContaining("code d'accès est nécessaire");
    }

    @Test
    void l_utilisateur_peut_supprimer_son_espace() {
        var demo = service.creerEspace(null);
        service.supprimerEspace(demo.jeton());
        assertThat(registre.espaces).isEmpty();
        assertThat(coffre.cles).isEmpty();
        assertThatThrownBy(() -> service.entrer(demo.jeton())).hasMessageContaining("inconnu");
    }

    @Test
    void administration_protegee_par_jeton() {
        service.verifierAdmin("jeton-admin-suffisamment-long");
        assertThatThrownBy(() -> service.verifierAdmin("mauvais")).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> service.verifierAdmin(null)).isInstanceOf(AccesRefuseException.class);

        var sansAdmin = new ServiceAcces(registre, coffre,
                new ReglesHebergement(true, "", true, Duration.ofHours(1), Duration.ofDays(1), 10), horloge);
        assertThatThrownBy(() -> sansAdmin.verifierAdmin("")).hasMessageContaining("désactivée");
    }

    @Test
    void contact_pour_un_code_d_essai() {
        assertThat(service.etat().contact()).as("non configuré").isNull();
        var avecMail = new ServiceAcces(registre, coffre, new ReglesHebergement(true, "", true, Duration.ofHours(1),
                Duration.ofDays(1), 10, "  contact@exemple.fr "), horloge);
        assertThat(avecMail.etat().contact()).isEqualTo("contact@exemple.fr");
        var avecFormulaire = new ServiceAcces(registre, coffre, new ReglesHebergement(true, "", true, Duration.ofHours(1),
                Duration.ofDays(1), 10, "https://exemple.fr/essai"), horloge);
        assertThat(avecFormulaire.etat().contact()).isEqualTo("https://exemple.fr/essai");

        for (String invalide : List.of("pas un contact", "javascript:alert(1)", "http://exemple.fr",
                "a@b.fr?cc=autre@c.fr", "https://exemple.fr/\"><script>")) {
            assertThatThrownBy(() -> new ReglesHebergement(true, "", true, Duration.ofHours(1), Duration.ofDays(1), 10,
                    invalide)).as(invalide).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void capacite_du_serveur_plafonnee() {
        var petit = new ServiceAcces(registre, coffre,
                new ReglesHebergement(true, "", true, Duration.ofHours(1), Duration.ofDays(1), 2), horloge);
        petit.creerEspace(null);
        petit.creerEspace(null);
        assertThatThrownBy(() -> petit.creerEspace(null)).hasMessageContaining("complet");
    }
}
