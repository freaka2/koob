package com.koob.domaine.modele.maturite;

import java.util.List;
import java.util.Optional;

/**
 * Le questionnaire d'auto-évaluation : cinq axes de quatre affirmations, pensés pour un dirigeant de PME industrielle,
 * à remplir en cinq minutes.
 *
 * @param echelle libellé de chaque réponse possible, de 0 à {@value #NOTE_MAX}
 */
public record ReferentielMaturite(List<AxeMaturite> axes, List<String> echelle, List<NiveauMaturite> niveaux) {

    /** Réponse la plus haute : « oui, systématiquement et mesuré ». */
    public static final int NOTE_MAX = 4;

    /** Un axe sous ce score est une priorité. */
    public static final double SEUIL_PRIORITE = 60;

    /** Nombre d'axes prioritaires retenus au plus. */
    public static final int NB_PRIORITES_MAX = 3;

    public static final ReferentielMaturite STANDARD = new ReferentielMaturite(List.of(
            new AxeMaturite("DONNEES", "Données et paramétrage",
                    "Ce que l'ERP sait des stocks, des délais et des paramètres de réapprovisionnement.",
                    "Fiabiliser les données de l'ERP : note de qualité, corrections à saisir, paramètres de "
                            + "réapprovisionnement recalculés article par article.",
                    List.of(
                            new QuestionMaturite("D1", "Le stock affiché par l'ERP correspond au stock physique "
                                    + "(inventaires tournants, écarts suivis)."),
                            new QuestionMaturite("D2", "Les délais fournisseurs saisis dans l'ERP sont ceux "
                                    + "réellement constatés."),
                            new QuestionMaturite("D3", "Les stocks de sécurité et les tailles de lot sont recalculés "
                                    + "au moins une fois par an."),
                            new QuestionMaturite("D4", "Les articles inactifs ou obsolètes sont repérés et bloqués "
                                    + "dans l'ERP."))),
            new AxeMaturite("PILOTAGE", "Pilotage des stocks",
                    "La politique de stock, ses objectifs et ses indicateurs.",
                    "Définir une politique de stock par segment ABC/XYZ, et suivre chaque mois surstock, dormants "
                            + "et taux de service.",
                    List.of(
                            new QuestionMaturite("P1", "La politique de stock diffère selon la valeur et la "
                                    + "régularité des articles (ABC/XYZ ou équivalent)."),
                            new QuestionMaturite("P2", "La valeur du stock, sa couverture et le stock dormant sont "
                                    + "suivis chaque mois."),
                            new QuestionMaturite("P3", "Un objectif de stock ou de BFR est fixé et partagé avec la "
                                    + "direction."),
                            new QuestionMaturite("P4", "Le taux de service (ou les ruptures) est mesuré et a une "
                                    + "cible."))),
            new AxeMaturite("APPRO", "Approvisionnement et fournisseurs",
                    "Comment les commandes sont déclenchées, suivies et tenues par les fournisseurs.",
                    "Mesurer la fiabilité des fournisseurs, commander au point de commande et rééchelonner les "
                            + "commandes en cours.",
                    List.of(
                            new QuestionMaturite("A1", "La ponctualité de chaque fournisseur est mesurée et partagée "
                                    + "avec lui."),
                            new QuestionMaturite("A2", "Les commandes sont déclenchées par un calcul (point de "
                                    + "commande, MRP), pas au jugé."),
                            new QuestionMaturite("A3", "Les commandes en cours sont revues, puis décalées ou "
                                    + "annulées quand le besoin change."),
                            new QuestionMaturite("A4", "Les retards de livraison sont connus avant de provoquer une "
                                    + "rupture."))),
            new AxeMaturite("RITUELS", "Rituels et management visuel",
                    "Les réunions courtes et régulières qui font vivre les décisions.",
                    "Installer un point quotidien, une revue hebdomadaire et une revue mensuelle, avec un plan "
                            + "d'actions unique suivi jusqu'au bout.",
                    List.of(
                            new QuestionMaturite("R1", "Un point quotidien court réunit l'équipe autour "
                                    + "d'indicateurs affichés."),
                            new QuestionMaturite("R2", "Une revue hebdomadaire traite les commandes, les retards et "
                                    + "les priorités."),
                            new QuestionMaturite("R3", "Une revue mensuelle (ou S&OP) arbitre les stocks avec la "
                                    + "direction."),
                            new QuestionMaturite("R4", "Chaque action décidée a un responsable et une échéance, et "
                                    + "elle est suivie jusqu'au bout."))),
            new AxeMaturite("TERRAIN", "Terrain et flux",
                    "Ce qui se voit dans l'atelier et le magasin.",
                    "Aller voir sur le terrain (gemba walk), ranger (5S) et organiser l'alimentation des postes.",
                    List.of(
                            new QuestionMaturite("T1", "L'encadrement va régulièrement sur le terrain observer les "
                                    + "flux (gemba walk)."),
                            new QuestionMaturite("T2", "Les emplacements sont rangés et identifiés : chaque article "
                                    + "a sa place (5S)."),
                            new QuestionMaturite("T3", "L'alimentation des postes est organisée (bord de ligne, "
                                    + "kanban, tournées)."),
                            new QuestionMaturite("T4", "Les goulots et les en-cours de production sont connus et "
                                    + "suivis.")))),
            List.of("Non", "Rarement, de façon informelle", "En partie", "Oui, le plus souvent",
                    "Oui, systématiquement et mesuré"),
            List.of(NiveauMaturite.values()));

    public ReferentielMaturite {
        axes = List.copyOf(axes);
        echelle = List.copyOf(echelle);
        niveaux = List.copyOf(niveaux);
    }

    public int nbQuestions() {
        return axes.stream().mapToInt(a -> a.questions().size()).sum();
    }

    public Optional<AxeMaturite> axeDe(String codeQuestion) {
        return axes.stream().filter(a -> a.questions().stream().anyMatch(q -> q.code().equals(codeQuestion)))
                .findFirst();
    }
}
