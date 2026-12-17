package com.koob.api.rest;

import com.koob.domaine.modele.maturite.InvitationMaturite;
import com.koob.domaine.modele.maturite.ReferentielMaturite;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Le questionnaire de maturité en un seul fichier HTML, à envoyer au répondant : il s'ouvre sans connexion, calcule
 * le résultat et rend un code de réponses que koob importe. Le référentiel et l'invitation y sont posés en JSON.
 */
final class QuestionnaireAutonome {

    private static final String GABARIT = "/modeles/questionnaire-maturite.html";
    private static final String EMPLACEMENT = "__KOOB_CONFIG__";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private QuestionnaireAutonome() {
    }

    static String generer(ReferentielMaturite referentiel, InvitationMaturite invitation) {
        Map<String, Object> ref = new LinkedHashMap<>();
        ref.put("axes", referentiel.axes());
        ref.put("echelle", referentiel.echelle());
        ref.put("noteMax", ReferentielMaturite.NOTE_MAX);
        ref.put("seuilPriorite", ReferentielMaturite.SEUIL_PRIORITE);
        ref.put("nbPrioritesMax", ReferentielMaturite.NB_PRIORITES_MAX);
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("invitation", invitation);
        config.put("referentiel", ref);
        // Dans un bloc <script>, un « < » ouvrirait une balise (« </script> ») : il est écrit \u003c, que JSON.parse
        // relit à l'identique. « < » n'apparaît dans du JSON qu'à l'intérieur d'une chaîne.
        String json = JSON.writeValueAsString(config).replace("<", "\\u003c");
        return gabarit().replace(EMPLACEMENT, json);
    }

    /** Nom du fichier : lettres et chiffres ASCII de l'entreprise, le reste en tirets. */
    static String nomFichier(InvitationMaturite invitation) {
        String sansAccents = Normalizer.normalize(invitation.entreprise(), Normalizer.Form.NFD)
                .toLowerCase(Locale.ROOT);
        StringBuilder nom = new StringBuilder();
        for (char c : sansAccents.toCharArray()) {
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                nom.append(c);
            } else if (Character.getType(c) != Character.NON_SPACING_MARK && !nom.isEmpty()
                    && nom.charAt(nom.length() - 1) != '-') {
                nom.append('-');
            }
        }
        String court = nom.length() > 60 ? nom.substring(0, 60) : nom.toString();
        while (court.endsWith("-")) {
            court = court.substring(0, court.length() - 1);
        }
        return "questionnaire-maturite" + (court.isEmpty() ? "" : "-" + court) + ".html";
    }

    private static String gabarit() {
        try (InputStream in = QuestionnaireAutonome.class.getResourceAsStream(GABARIT)) {
            if (in == null) {
                throw new IllegalStateException("Gabarit du questionnaire absent : " + GABARIT);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
