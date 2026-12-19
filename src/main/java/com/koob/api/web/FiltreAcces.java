package com.koob.api.web;

import com.koob.domaine.modele.acces.AccesRefuseException;
import com.koob.domaine.modele.acces.Espace;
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
 * Version hébergée : chaque appel à l'API doit présenter le jeton de son espace (en-tête {@value #EN_TETE}).
 * L'espace est ouvert pour la durée de la requête, puis refermé. Les espaces de démonstration ne peuvent pas
 * envoyer de fichiers, et les envois des autres sont plafonnés par leur code d'accès.
 */
@Component
@Order(2)
public final class FiltreAcces extends OncePerRequestFilter {

    public static final String EN_TETE = "X-Koob-Acces";
    public static final String ATTRIBUT_ESPACE = "koob.espace";

    private final GererAcces acces;

    public FiltreAcces(GererAcces acces) {
        this.acces = acces;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest requete) {
        String chemin = requete.getRequestURI();
        String methode = requete.getMethod();
        return !acces.etat().actif()
                || !chemin.startsWith("/api/")
                || chemin.equals("/api/hebergement")
                || (chemin.equals("/api/version") && "GET".equals(methode))
                || chemin.startsWith("/api/admin/")
                || (chemin.equals("/api/espaces") && "POST".equals(methode))
                || (chemin.equals("/api/espace") && "DELETE".equals(methode));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain chaine)
            throws ServletException, IOException {
        GererAcces.Session session;
        try {
            session = acces.entrer(requete.getHeader(EN_TETE));
        } catch (AccesRefuseException e) {
            Reponses.probleme(reponse, e.authentification() ? 401 : 403, "Accès refusé", e.getMessage());
            return;
        }
        try (session) {
            Espace espace = session.espace();
            String type = requete.getContentType();
            if (type != null && type.toLowerCase().startsWith("multipart/")) {
                if (espace.importMaxMo() <= 0) {
                    String contact = acces.etat().contact();
                    Reponses.probleme(reponse, 403, "Action non autorisée", "Espace de démonstration : il travaille "
                            + "sur l'exemple fourni. Pour charger vos fichiers, demandez un code d'essai"
                            + (contact == null ? "." : " : " + contact));
                    return;
                }
                long taille = requete.getContentLengthLong();
                if (taille > (long) espace.importMaxMo() * 1024 * 1024) {
                    Reponses.probleme(reponse, 413, "Fichiers trop volumineux", "Votre code d'accès autorise des envois de "
                            + espace.importMaxMo() + " Mo au plus.");
                    return;
                }
            }
            requete.setAttribute(ATTRIBUT_ESPACE, espace);
            chaine.doFilter(requete, reponse);
        }
    }
}
