package com.koob.api.web;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Réponses d'erreur écrites directement par les filtres, au format RFC 9457 comme celles des contrôleurs. */
final class Reponses {

    private Reponses() {
    }

    static void probleme(HttpServletResponse reponse, int statut, String titre, String detail) throws IOException {
        reponse.setStatus(statut);
        reponse.setContentType("application/problem+json");
        reponse.setCharacterEncoding(StandardCharsets.UTF_8.name());
        reponse.getWriter().write("{\"status\":" + statut + ",\"title\":\"" + json(titre) + "\",\"detail\":\""
                + json(detail) + "\"}");
    }

    private static String json(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
