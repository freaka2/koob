package com.koob.domaine.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceSecuriteTest {

    private final Clock horloge = Clock.fixed(Instant.parse("2026-12-19T15:42:10Z"), ZoneOffset.UTC);

    @Test
    void sans_contact_pas_de_fichier() {
        assertThat(new ServiceSecurite("", horloge).securiteTxt()).isEmpty();
        assertThat(new ServiceSecurite(null, horloge).securiteTxt()).isEmpty();
    }

    @Test
    void une_adresse_e_mail_devient_un_lien_mailto_et_le_fichier_expire_dans_un_an() {
        assertThat(new ServiceSecurite(" securite@koob.example ", horloge).securiteTxt()).contains("""
                Contact: mailto:securite@koob.example
                Expires: 2027-12-19T00:00:00Z
                Preferred-Languages: fr, en
                """);
    }

    @Test
    void une_page_https_est_reprise_telle_quelle() {
        assertThat(new ServiceSecurite("https://koob.example/securite", horloge).securiteTxt())
                .hasValueSatisfying(t -> assertThat(t).startsWith("Contact: https://koob.example/securite\n"));
    }

    @Test
    void refuse_un_contact_qui_pourrait_injecter_des_lignes() {
        for (String invalide : new String[] {"pas une adresse", "http://koob.example", "a@b.fr\nPolicy: x",
                "https://koob.example\nContact: x", "javascript:alert(1)"}) {
            assertThatThrownBy(() -> new ServiceSecurite(invalide, horloge))
                    .as(invalide).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
