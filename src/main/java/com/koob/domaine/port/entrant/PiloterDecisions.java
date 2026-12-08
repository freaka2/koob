package com.koob.domaine.port.entrant;

import com.koob.domaine.modele.decision.ChangementStatut;
import com.koob.domaine.modele.decision.Decision;
import com.koob.domaine.modele.decision.DemandeDecision;
import com.koob.domaine.modele.decision.ExportErp;
import com.koob.domaine.modele.decision.MesureDecision;

import java.util.List;

/**
 * Cas d'usage : journal des décisions de gestion, de la proposition en revue jusqu'à la mesure
 * des gains réalisés après application dans l'ERP.
 */
public interface PiloterDecisions {

    /** De la plus récente à la plus ancienne. */
    List<Decision> lister();

    Decision obtenir(String id);

    /** Fige les paramètres cibles du périmètre demandé dans une nouvelle décision « proposée ». */
    Decision proposer(DemandeDecision demande);

    Decision changerStatut(String id, ChangementStatut changement);

    void supprimer(String id);

    /** Compare le stock depuis la date d'application à la référence figée et vérifie le paramétrage ERP. */
    MesureDecision mesurer(String id);

    /** Fichier de chargement des nouveaux paramètres, avec les noms de colonnes du mapping ERP choisi. */
    ExportErp exporter(String id, String idMapping);
}
