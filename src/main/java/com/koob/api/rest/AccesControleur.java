package com.koob.api.rest;

import com.koob.api.web.FiltreAcces;
import com.koob.domaine.modele.acces.CodeAcces;
import com.koob.domaine.modele.acces.CodeCree;
import com.koob.domaine.modele.acces.DemandeCode;
import com.koob.domaine.modele.acces.Espace;
import com.koob.domaine.modele.acces.EspaceCree;
import com.koob.domaine.modele.acces.EtatHebergement;
import com.koob.domaine.port.entrant.GererAcces;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Version hébergée : ouverture d'espaces par code d'accès, et administration des codes. */
@RestController
public class AccesControleur {

    static final String EN_TETE_ADMIN = "X-Koob-Admin";

    private final GererAcces acces;

    public AccesControleur(GererAcces acces) {
        this.acces = acces;
    }

    @GetMapping("/api/hebergement")
    public EtatHebergement etat() {
        return acces.etat();
    }

    public record DemandeEspace(String code) {
    }

    /**
     * Espace tel que la page le voit. {@code demonstration} est écrit explicitement : Jackson ne sérialise que les
     * composants d'un record, pas ses autres méthodes.
     */
    public record VueEspace(String id, String codeId, Instant creeLe, Instant expireLe, Instant dernierAcces,
                            int importMaxMo, boolean demonstration) {
        static VueEspace de(Espace e) {
            return new VueEspace(e.id(), e.codeId(), e.creeLe(), e.expireLe(), e.dernierAcces(), e.importMaxMo(),
                    e.demonstration());
        }
    }

    public record VueEspaceCree(String jeton, VueEspace espace) {
    }

    @PostMapping("/api/espaces")
    @ResponseStatus(HttpStatus.CREATED)
    public VueEspaceCree creerEspace(@RequestBody(required = false) DemandeEspace demande) {
        EspaceCree cree = acces.creerEspace(demande == null ? null : demande.code());
        return new VueEspaceCree(cree.jeton(), VueEspace.de(cree.espace()));
    }

    /** L'espace de la requête, ouvert par {@link FiltreAcces}. */
    @GetMapping("/api/espace")
    public VueEspace monEspace(@RequestAttribute(FiltreAcces.ATTRIBUT_ESPACE) Espace espace) {
        return VueEspace.de(espace);
    }

    @DeleteMapping("/api/espace")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerMonEspace(@RequestHeader(value = FiltreAcces.EN_TETE, required = false) String jeton) {
        acces.supprimerEspace(jeton);
    }

    /** Table de correspondance des pseudonymes, chiffrée par le navigateur (204 s'il n'y en a pas encore). */
    @GetMapping("/api/espace/correspondances")
    public ResponseEntity<byte[]> correspondances() {
        return acces.correspondances()
                .map(c -> ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).body(c))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping(value = "/api/espace/correspondances", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void enregistrerCorrespondances(HttpServletRequest requete) throws IOException {
        if (requete.getContentLengthLong() > GererAcces.CORRESPONDANCES_MAX_OCTETS) {
            throw new IllegalArgumentException("Table de correspondance trop volumineuse (64 Mo au plus)");
        }
        acces.enregistrerCorrespondances(requete.getInputStream().readNBytes(GererAcces.CORRESPONDANCES_MAX_OCTETS + 1));
    }

    // ---- Administration (jeton d'administration dans l'en-tête X-Koob-Admin) ----

    public record LigneEspace(String id, String codeId, String codeLibelle, Instant creeLe, Instant expireLe,
                              Instant dernierAcces, boolean demonstration, long octets) {
    }

    @GetMapping("/api/admin/codes")
    public List<CodeAcces> codes(@RequestHeader(value = EN_TETE_ADMIN, required = false) String admin) {
        acces.verifierAdmin(admin);
        return acces.codes();
    }

    @PostMapping("/api/admin/codes")
    @ResponseStatus(HttpStatus.CREATED)
    public CodeCree creerCode(@RequestHeader(value = EN_TETE_ADMIN, required = false) String admin,
                              @RequestBody DemandeCode demande) {
        acces.verifierAdmin(admin);
        return acces.creerCode(demande);
    }

    @DeleteMapping("/api/admin/codes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoquer(@RequestHeader(value = EN_TETE_ADMIN, required = false) String admin, @PathVariable String id) {
        acces.verifierAdmin(admin);
        acces.revoquerCode(id);
    }

    @GetMapping("/api/admin/espaces")
    public List<LigneEspace> espaces(@RequestHeader(value = EN_TETE_ADMIN, required = false) String admin) {
        acces.verifierAdmin(admin);
        Map<String, String> libelles = acces.codes().stream().collect(Collectors.toMap(CodeAcces::id, CodeAcces::libelle));
        return acces.espaces().stream()
                .map(e -> new LigneEspace(e.id().substring(0, 6) + "…", e.codeId(), libelles.get(e.codeId()), e.creeLe(),
                        e.expireLe(), e.dernierAcces(), e.demonstration(), acces.taille(e.id())))
                .toList();
    }

    @PostMapping("/api/admin/purge")
    public Map<String, Integer> purger(@RequestHeader(value = EN_TETE_ADMIN, required = false) String admin) {
        acces.verifierAdmin(admin);
        return Map.of("supprimes", acces.purger());
    }
}
