package com.koob.domaine.modele.maturite;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvitationMaturiteTest {

    @Test
    void les_champs_sont_nettoyes_et_l_adresse_est_facultative() {
        InvitationMaturite i = new InvitationMaturite("  Acme ", null, " Camille ", "  ", null);

        assertThat(i).isEqualTo(new InvitationMaturite("Acme", "", "Camille", "", ""));
    }

    @Test
    void seule_une_adresse_simple_entre_dans_le_lien_mailto() {
        assertThat(InvitationMaturite.adresseValide("camille.conseil+koob@cabinet-exemple.fr")).isTrue();
        for (String a : new String[] {"camille", "@exemple.fr", "a@b", "a@b.", "a@.fr", "a@b..fr", "a@@b.fr",
                "a b@c.fr", "a@c.fr?cc=x@y.fr", "a@c.fr&body=x", "a@c.fr\nBcc:x@y.fr", "é@c.fr", "<a@c.fr>",
                "a\"@c.fr", "a@c.fr;b@c.fr", "x".repeat(250) + "@c.fr"}) {
            assertThat(InvitationMaturite.adresseValide(a)).as(a).isFalse();
        }
        assertThatThrownBy(() -> new InvitationMaturite("Acme", null, null, "a@c.fr?bcc=x@y.fr", null))
                .hasMessageContaining("Adresse e-mail invalide");
    }

    @Test
    void les_longueurs_sont_bornees() {
        assertThatThrownBy(() -> new InvitationMaturite("x".repeat(121), null, null, null, null))
                .hasMessageContaining("Nom trop long");
        assertThatThrownBy(() -> new InvitationMaturite("Acme", null, null, null, "x".repeat(1001)))
                .hasMessageContaining("Message trop long");
    }
}
