package com.koob.domaine.modele.maturite;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Map;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CodeReponsesTest {

    private static final SaisieEvaluation SAISIE = new SaisieEvaluation("Mécanique Dupré & fils", "Hélène, DG",
            LocalDate.of(2026, 12, 17), Map.of("D1", 3, "P2", 0, "T4", 4),
            "Ligne 1 : « stocks » en hausse\nLigne 2 = 100 % ; a+b ?");

    /** Un code construit à la main, comme le fait la page du questionnaire. */
    private static String code(String charge) {
        String donnees = Base64.getUrlEncoder().withoutPadding().encodeToString(charge.getBytes(StandardCharsets.UTF_8));
        CRC32 crc = new CRC32();
        crc.update(donnees.getBytes(StandardCharsets.US_ASCII));
        return "KOOB1." + donnees + "." + String.format("%08x", crc.getValue()) + ".FIN";
    }

    @Test
    void un_code_se_relit_a_l_identique_accents_et_ponctuation_compris() {
        String code = CodeReponses.encoder(SAISIE);

        assertThat(code).startsWith("KOOB1.").endsWith(".FIN").doesNotContain(" ", "\n");
        assertThat(CodeReponses.decoder(code)).isEqualTo(SAISIE);
    }

    @Test
    void le_code_se_retrouve_dans_un_e_mail_coupe_et_cite() {
        String code = CodeReponses.encoder(SAISIE);
        StringBuilder coupe = new StringBuilder();
        for (int i = 0; i < code.length(); i += 30) {
            coupe.append("> ").append(code, i, Math.min(code.length(), i + 30)).append("\r\n");
        }
        String courriel = "Bonjour,\n\nVoici mon auto-évaluation : 62 / 100.\n\nCode de mes réponses :\n" + coupe
                + "\nBien cordialement,\nHélène";

        assertThat(CodeReponses.decoder(courriel)).isEqualTo(SAISIE);
    }

    @Test
    void le_codage_de_la_page_est_compris_espaces_en_pour_cent_vingt_et_champs_vides() {
        // encodeURIComponent écrit l'espace %20 et laisse « ' » tel quel ; date et commentaire vides.
        SaisieEvaluation lue = CodeReponses.decoder(code("e=L'Atelier%20Bleu\nr=\nd=\nn=A1:2,R3:4\nc="));

        assertThat(lue).isEqualTo(new SaisieEvaluation("L'Atelier Bleu", null, null, Map.of("A1", 2, "R3", 4), null));
    }

    @Test
    void un_code_absent_incomplet_ou_abime_est_refuse() {
        String code = CodeReponses.encoder(SAISIE);
        String donnees = code.substring(6, code.lastIndexOf('.', code.length() - 5));

        assertThatThrownBy(() -> CodeReponses.decoder("Bonjour, voici mes réponses"))
                .hasMessageContaining("introuvable");
        assertThatThrownBy(() -> CodeReponses.decoder(code.substring(0, code.length() - 4)))
                .hasMessageContaining("incomplet");
        // Un caractère changé, un morceau perdu, un contrôle faux : le CRC ne correspond plus.
        String change = code.replaceFirst("KOOB1\\.(.)", "KOOB1." + (code.charAt(6) == 'A' ? "B" : "A"));
        assertThatThrownBy(() -> CodeReponses.decoder(change)).hasMessageContaining("abîmé");
        assertThatThrownBy(() -> CodeReponses.decoder("KOOB1." + donnees.substring(10) + code.substring(6 + donnees.length())))
                .hasMessageContaining("abîmé");
        assertThatThrownBy(() -> CodeReponses.decoder("KOOB1." + donnees + ".00000000.FIN")).hasMessageContaining("abîmé");
        assertThatThrownBy(() -> CodeReponses.decoder("KOOB1." + donnees + ".FIN")).hasMessageContaining("abîmé");
        assertThatThrownBy(() -> CodeReponses.decoder(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void un_contenu_mal_forme_est_refuse_meme_avec_un_controle_juste() {
        for (String charge : new String[] {
                "e=X\nn=D1:3\nz=intrus",           // clé inconnue
                "e=X\ne=Y\nn=D1:3",                // clé en double
                "e=X\nn=D1:3,D1:4",                // affirmation en double
                "e=X\nn=D1:-1",                    // note négative
                "e=X\nn=D1:999",                   // plus de deux chiffres
                "e=X\nn=D1:",                      // note vide
                "e=X\nn=:3",                       // code vide
                "e=X\nn=D1:3\nd=17/12/2026",       // date au mauvais format
                "e=%E9%ZZ\nn=D1:3",                // encodage URL invalide
                "sans signe égal"}) {
            assertThatThrownBy(() -> CodeReponses.decoder(code(charge))).as(charge).hasMessageContaining("abîmé");
        }
        // Octets qui ne sont pas de l'UTF-8.
        String donnees = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[] {(byte) 0xC3, (byte) 0x28});
        CRC32 crc = new CRC32();
        crc.update(donnees.getBytes(StandardCharsets.US_ASCII));
        assertThatThrownBy(() -> CodeReponses.decoder("KOOB1." + donnees + "." + String.format("%08x", crc.getValue()) + ".FIN"))
                .hasMessageContaining("abîmé");
    }

    @Test
    void les_tailles_sont_bornees() {
        assertThatThrownBy(() -> CodeReponses.decoder("x".repeat(CodeReponses.LONGUEUR_TEXTE_MAX + 1)))
                .hasMessageContaining("trop long");
        assertThatThrownBy(() -> CodeReponses.decoder(code("e=" + "a".repeat(CodeReponses.LONGUEUR_DONNEES_MAX))))
                .hasMessageContaining("abîmé");
        StringBuilder notes = new StringBuilder("n=");
        for (int i = 0; i <= CodeReponses.NB_NOTES_MAX; i++) {
            notes.append(i == 0 ? "" : ",").append("Q").append(i).append(":1");
        }
        assertThatThrownBy(() -> CodeReponses.decoder(code(notes.toString()))).hasMessageContaining("abîmé");
    }
}
