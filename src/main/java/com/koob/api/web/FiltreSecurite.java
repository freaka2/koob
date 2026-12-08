package com.koob.api.web;

import com.koob.domaine.port.entrant.GererAcces;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * En-têtes de sécurité sur toutes les réponses et, dans la version hébergée, limitation du débit par adresse IP :
 * appels à l'API, ouvertures d'espace, et échecs d'authentification (codes ou clés essayés au hasard).
 */
@Component
@Order(1)
public final class FiltreSecurite extends OncePerRequestFilter {

    /** Les pages ont leurs scripts et styles en ligne ; aucune ressource externe n'est chargée. */
    static final String CSP = "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
            + "img-src 'self' data: blob:; connect-src 'self'; object-src 'none'; base-uri 'none'; "
            + "form-action 'self'; frame-ancestors 'none'";

    private final GererAcces acces;
    private final LimiteurDebit limiteur;

    public FiltreSecurite(GererAcces acces, LimiteurDebit limiteur) {
        this.acces = acces;
        this.limiteur = limiteur;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain chaine)
            throws ServletException, IOException {
        reponse.setHeader("X-Content-Type-Options", "nosniff");
        reponse.setHeader("X-Frame-Options", "DENY");
        reponse.setHeader("Referrer-Policy", "no-referrer");
        reponse.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()");
        reponse.setHeader("Cross-Origin-Opener-Policy", "same-origin");
        reponse.setHeader("Content-Security-Policy", CSP);
        if (requete.isSecure()) {
            reponse.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        }
        String chemin = requete.getRequestURI();
        boolean api = chemin.startsWith("/api/");
        // Pages et scripts : revalidés à chaque chargement (Last-Modified), pour qu'une mise à jour, de la
        // pseudonymisation notamment, ne laisse pas tourner un ancien script gardé en cache.
        reponse.setHeader("Cache-Control", api ? "no-store" : "no-cache");
        if (!api || !acces.etat().actif()) {
            chaine.doFilter(requete, reponse);
            return;
        }
        String ip = requete.getRemoteAddr();
        if (limiteur.bloque(ip)) {
            reponse.setHeader("Retry-After", "900");
            Reponses.probleme(reponse, 429, "Trop de tentatives",
                    "Trop d'essais de code ou de clé depuis votre adresse : réessayez dans un quart d'heure.");
            return;
        }
        boolean creation = chemin.equals("/api/espaces") && "POST".equals(requete.getMethod());
        if (!limiteur.autoriser(ip, creation)) {
            reponse.setHeader("Retry-After", "60");
            Reponses.probleme(reponse, 429, "Trop de requêtes", "Trop de requêtes depuis votre adresse : patientez un peu.");
            return;
        }
        chaine.doFilter(requete, reponse);
        int statut = reponse.getStatus();
        if (statut == 401 || statut == 403) {
            limiteur.echec(ip);
        }
    }
}
