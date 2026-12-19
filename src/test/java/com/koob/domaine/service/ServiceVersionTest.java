package com.koob.domaine.service;

import com.koob.domaine.modele.version.EtatVersion;
import com.koob.domaine.modele.version.VersionPubliee;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceVersionTest {

    private static final String PAGE = "https://github.com/freaka2/koob/releases/tag/v0.4.0";
    private static final String DEPOT = "https://github.com/freaka2/koob";

    private final AtomicInteger demandes = new AtomicInteger();

    private ServiceVersion service(String actuelle, VersionPubliee publiee) {
        return new ServiceVersion(actuelle, DEPOT, () -> {
            demandes.incrementAndGet();
            return Optional.ofNullable(publiee);
        });
    }

    @Test
    void l_etat_ne_demande_rien_a_l_exterieur() {
        EtatVersion etat = service("0.3.0", new VersionPubliee("0.4.0", PAGE)).etat();

        assertThat(etat).isEqualTo(new EtatVersion("0.3.0", true, null, null, false, DEPOT));
        assertThat(demandes).hasValue(0);
    }

    @Test
    void signale_une_version_plus_recente() {
        EtatVersion etat = service("0.3.0", new VersionPubliee("0.4.0", PAGE)).verifier();

        assertThat(etat).isEqualTo(new EtatVersion("0.3.0", true, "0.4.0", PAGE, true, DEPOT));
    }

    @Test
    void rien_de_nouveau_avec_la_derniere_version() {
        assertThat(service("0.4.0", new VersionPubliee("0.4.0", PAGE)).verifier().nouvelle()).isFalse();
        assertThat(service("0.10.0", new VersionPubliee("0.9.3", PAGE)).verifier().nouvelle()).isFalse();
    }

    @Test
    void sans_version_installee_connue_la_verification_est_coupee() {
        ServiceVersion sansVersion = service("  ", new VersionPubliee("0.4.0", PAGE));

        assertThat(sansVersion.etat().verifiable()).isFalse();
        assertThat(sansVersion.verifier()).isEqualTo(new EtatVersion(null, false, null, null, false, DEPOT));
        assertThat(service(null, null).etat().actuelle()).isNull();
        assertThat(demandes).hasValue(0);
    }

    @Test
    void source_injoignable_la_derniere_version_reste_inconnue() {
        assertThat(service("0.3.0", null).verifier()).isEqualTo(new EtatVersion("0.3.0", true, null, null, false, DEPOT));
        assertThat(demandes).hasValue(1);
    }

    @Test
    void l_adresse_du_code_source_est_une_adresse_https_sans_barre_finale() {
        assertThat(new ServiceVersion(null, " https://git.koob.example/koob/koob// ", Optional::empty).etat().codeSource())
                .isEqualTo("https://git.koob.example/koob/koob");
        for (String invalide : new String[] {null, "", "http://git.koob.example/koob", "javascript:alert(1)",
                "https://git.koob.example/koob\"><script>", "https://a b"}) {
            assertThatThrownBy(() -> new ServiceVersion(null, invalide, Optional::empty))
                    .as(invalide).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void compare_les_numeros_nombre_par_nombre() {
        assertThat(ServiceVersion.comparer("0.10.0", "0.9.9")).isPositive();
        assertThat(ServiceVersion.comparer("v1.2", "1.2.0")).isZero();
        assertThat(ServiceVersion.comparer("1.2.1-beta", "1.2.0")).isPositive();
        assertThat(ServiceVersion.comparer("1.0", "1.0.1")).isNegative();
        assertThat(ServiceVersion.comparer("illisible", "0.0.1")).isNegative();
        assertThat(ServiceVersion.comparer("0.0.1", "illisible")).isPositive();
        assertThat(ServiceVersion.comparer(null, "")).isZero();
        assertThat(ServiceVersion.comparer("99999999999.0", "1.0")).isPositive();
    }
}
