"use strict";
/*
 * Kit des rituels : le classeur Excel que l'équipe garde d'une semaine à l'autre (calendrier, ordres du jour, grilles du
 * point quotidien et des indicateurs hebdomadaires, plan d'actions, problèmes A3, escalades) et la présentation
 * PowerPoint de la revue hebdomadaire, préremplis avec les chiffres du jour. Tout est produit dans le navigateur :
 * rien ne quitte le poste tant que l'utilisateur n'envoie pas lui-même les fichiers.
 *
 * Fonctions pures (données → feuilles ou diapositives), testées sous Node (src/test/js).
 */
(function (racine) {
  /** Libellé dans la langue de l'interface ; les données (noms, titres, fournisseurs) ne passent pas par là. */
  const t = s => racine.koobI18n?.t(s) ?? s;
  const fmt0 = new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 0 });
  const fmt1 = new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 1 });
  const pct = new Intl.NumberFormat("fr-FR", { style: "percent", maximumFractionDigits: 0 });

  const STATUTS = { A_FAIRE: "À faire", EN_COURS: "En cours", FAITE: "Faite", ABANDONNEE: "Abandonnée" };
  const STATUTS_DECISION = { PROPOSEE: "Proposée", VALIDEE: "Validée", APPLIQUEE: "Appliquée", ABANDONNEE: "Abandonnée" };
  const RITUELS = { QUOTIDIEN: "Point quotidien", HEBDOMADAIRE: "Revue hebdomadaire", MENSUEL: "Revue mensuelle", GEMBA: "Gemba walk", AUTRE: "Autre" };
  const PHASES = { PLAN: "Plan : analyser", DO: "Do : contre-mesures", CHECK: "Check : mesurer", ACT: "Act : standardiser", CLOS: "Clos" };

  /** Ordres du jour : [point, minutes, contenu]. Les mêmes que sur les pages imprimables des rituels. */
  const ORDRES = {
    quotidien: [["Sécurité, qualité", 2, "tour de table, incidents d'hier"], ["Ruptures", 4, "références qui menacent de manquer"],
      ["Réceptions", 3, "livraisons en retard ou à avancer"], ["Plan d'actions", 4, "en retard, dues aujourd'hui ou demain"],
      ["Nouvelles actions", 2, "quoi, qui, pour quand"]],
    hebdomadaire: [["Indicateurs", 10, "tendance depuis l'import précédent"], ["Commandes", 10, "à passer, fournisseurs à recadrer"],
      ["Rééchelonnement", 10, "commandes en cours à décaler ou annuler"], ["Plan d'actions", 10, "retards, charge de chacun"],
      ["Escalade", 5, "ce qui monte en revue mensuelle"]],
    mensuel: [["Résultats du mois", 15, "stock, surstock, dormant, service, trésorerie"], ["Ce qui a changé", 10, "dérives de consommation, nouvelles références"],
      ["Décisions", 15, "à valider, gains obtenus contre gains attendus"], ["Problèmes A3", 15, "avancement PDCA, contre-mesures en retard"],
      ["Escalades", 10, "arbitrages remontés par la revue hebdomadaire"], ["Plan d'actions", 10, "retards, charge de chacun, actions à arrêter"]],
  };
  const total = points => points.reduce((s, p) => s + p[1], 0);

  function euros(v) {
    if (v == null || Number.isNaN(v)) return "—";
    const a = Math.abs(v);
    if (a >= 1e6) return fmt1.format(v / 1e6) + " M€";
    if (a >= 1e4) return fmt0.format(v / 1e3) + " k€";
    return fmt0.format(v) + " €";
  }
  const jour = iso => iso ? `${iso.slice(8, 10)}/${iso.slice(5, 7)}/${iso.slice(0, 4)}` : "";
  const arrondi = (v, n = 0) => v == null || !Number.isFinite(v) ? null : Math.round(v * 10 ** n) / 10 ** n;
  const enPct = v => v == null ? null : arrondi(v * 100, 1);
  const nombre = s => { const n = Number(String(s ?? "").replace(",", ".").trim()); return s != null && String(s).trim() !== "" && Number.isFinite(n) ? n : s ?? ""; };

  /** Numéro de semaine ISO 8601 (la semaine 1 contient le premier jeudi de l'année). */
  function semaineIso(iso) {
    const d = new Date(iso + "T12:00:00Z");
    d.setUTCDate(d.getUTCDate() + 3 - (d.getUTCDay() + 6) % 7);
    const premierJeudi = new Date(Date.UTC(d.getUTCFullYear(), 0, 4));
    return 1 + Math.round(((d - premierJeudi) / 864e5 - 3 + (premierJeudi.getUTCDay() + 6) % 7) / 7);
  }
  function plusJours(iso, n) { const d = new Date(iso + "T12:00:00Z"); d.setUTCDate(d.getUTCDate() + n); return d.toISOString().slice(0, 10); }
  const jourSemaine = iso => new Date(iso + "T12:00:00Z").getUTCDay();
  const lundi = iso => plusJours(iso, -((jourSemaine(iso) + 6) % 7));
  /** Les n prochains jours ouvrés (lundi à vendredi) à partir du jour donné, compris. */
  function joursOuvres(depuis, n) {
    const liste = [];
    for (let d = depuis; liste.length < n; d = plusJours(d, 1)) if (jourSemaine(d) % 6 !== 0) liste.push(d);
    return liste;
  }
  const NOMS_JOURS = ["Dimanche", "Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi"];

  const ouverte = a => a.statut === "A_FAIRE" || a.statut === "EN_COURS";
  /** Ce que le point quotidien regarde : ruptures menacées et réceptions à relancer. */
  function aRelancer(e) {
    return e?.commandesChargees ? e.articles.flatMap(s => s.lignes.filter(l => l.dateActuelle < e.au || l.action === "AVANCER")) : [];
  }
  const urgentes = p => p ? p.lignes.filter(l => l.urgente) : [];
  /** Actions ouvertes, les plus en retard d'abord, celles sans échéance à la fin. */
  const parEcheance = actions => actions.filter(ouverte).sort((a, b) => (a.echeance ?? "9999").localeCompare(b.echeance ?? "9999"));

  /* ---------- Classeur ---------- */

  /** Feuilles du classeur (format de koobClasseur.ecrire) ; champs = ce que l'équipe a saisi sur les pages des rituels. */
  function feuilles(d, champs = {}) {
    const j = d.bilan.jour, s = d.analyse.synthese;
    const equipe = champs.equipe || "";
    const ligneOrdre = (rituel, points) => points.map(([point, min, contenu]) => [t(rituel), t(point), min, t(contenu)]);

    const lisezMoi = [
      [t("Kit des rituels koob")],
      [t("Préparé le"), jour(j), t("Données au"), jour(s.au)],
      [t("Équipe ou secteur"), equipe],
      [],
      [t("Rituel"), t("Fréquence"), t("Durée (min)"), t("Participants"), t("Animateur"), t("Support")],
      [t("Point quotidien"), t("Chaque jour ouvré, même heure"), total(ORDRES.quotidien), t("appro, magasin, planning"), champs.animateurQuotidien || "", t("Feuille « Point quotidien »")],
      [t("Revue hebdomadaire"), t("Chaque semaine, même jour"), total(ORDRES.hebdomadaire), champs.participantsHebdo || t("appro, planning, magasin, production"), champs.animateurHebdo || "", t("Feuille « Indicateurs hebdo » et présentation PowerPoint")],
      [t("Revue mensuelle"), t("Chaque mois, première semaine"), total(ORDRES.mensuel), t("direction, appro, production, finance"), "", t("Revue mensuelle imprimée depuis koob")],
      [t("Gemba walk"), t("Chaque semaine"), 30, t("responsable et équipe, sur le terrain"), "", t("Feuille « Plan d'actions »")],
      [],
      [t("Règles du jeu")],
      [t("Commencer et finir à l'heure, debout pour le point quotidien.")],
      [t("Une action se décrit par quoi, qui et pour quand ; sans les trois, ce n'est pas une action.")],
      [t("Ce que l'équipe ne règle pas seule monte au rituel suivant : quotidien, puis hebdomadaire, puis mensuel.")],
      [t("Un problème qui revient trois fois ouvre une fiche A3 : cause racine, contre-mesures, mesure de l'effet.")],
      [t("Les chiffres viennent de koob : réimporter l'extraction ERP avant la revue hebdomadaire.")],
    ];

    const ordres = [[t("Rituel"), t("Point"), t("Durée (min)"), t("Contenu")],
      ...ligneOrdre("Point quotidien", ORDRES.quotidien), ...ligneOrdre("Revue hebdomadaire", ORDRES.hebdomadaire), ...ligneOrdre("Revue mensuelle", ORDRES.mensuel)];

    const relances = aRelancer(d.echelonnement).length;
    const quotidien = [[t("Date"), t("Jour"), t("S : jours sans accident"), t("Q : non-conformités d'hier"), t("C : valeur du stock (€)"),
      t("D : ruptures menacées"), t("D : réceptions à relancer"), t("P : actions en retard"), t("Animateur"), t("Commentaire")],
      ...joursOuvres(j, 20).map((x, i) => i === 0
        ? [jour(x), t(NOMS_JOURS[jourSemaine(x)]), nombre(champs.joursSansAccident), nombre(champs.nonConformites), arrondi(s.valeurStockActuel),
          urgentes(d.proposition).length, relances, d.bilan.nbEnRetard, champs.animateurQuotidien || "", ""]
        : [jour(x), t(NOMS_JOURS[jourSemaine(x)])])];

    const h = d.historique ?? [];
    const hebdo = [[t("Semaine"), t("Du"), t("Valeur du stock (€)"), t("Surstock (€)"), t("Stock dormant (€)"), t("Service obtenu (%)"),
      t("Ruptures menacées"), t("Commandes à passer (€)"), t("Actions en retard"), t("Échéances tenues (%)"), t("Commentaire")],
      ...h.slice(0, -1).slice(-12).map(p => [semaineIso(p.au), jour(lundi(p.au)), arrondi(p.valeurStock), arrondi(p.surstockValeur),
        arrondi(p.stockDormantValeur), enPct(p.tauxServiceObserve), null, null, null, null, t("import du") + " " + jour(p.au)]),
      [semaineIso(j), jour(lundi(j)), arrondi(h.at(-1)?.valeurStock ?? s.valeurStockActuel), arrondi(h.at(-1)?.surstockValeur ?? s.surstockValeur),
        arrondi(h.at(-1)?.stockDormantValeur ?? s.stockDormantValeur), enPct(h.at(-1)?.tauxServiceObserve), d.proposition?.nbUrgentes ?? null,
        arrondi(d.proposition?.valeurTotale), d.bilan.nbEnRetard, enPct(d.bilan.tauxTenue), ""],
      ...Array.from({ length: 12 }, (_, i) => { const x = plusJours(lundi(j), 7 * (i + 1)); return [semaineIso(x), jour(x)]; })];

    const actions = [[t("Action"), t("Article"), t("Site"), t("Qui"), t("Pour quand"), t("Statut"), t("Rituel"), t("Faite le"), t("Commentaire")],
      ...[...parEcheance(d.actions), ...d.actions.filter(a => !ouverte(a))].map(a => [a.titre, a.code ?? "", a.site ?? "", a.responsable ?? "",
        jour(a.echeance), t(STATUTS[a.statut] ?? a.statut), t(RITUELS[a.rituel] ?? a.rituel ?? ""), jour(a.faiteLe), a.commentaire ?? ""])];

    const a3 = [[t("Problème"), t("Responsable"), t("Article"), t("Site"), t("Phase PDCA"), t("Cause racine"), t("Contre-mesures ouvertes"),
      t("En retard"), t("À compléter")],
      ...(d.a3 ?? []).map(x => [x.fiche.titre, x.fiche.responsable ?? "", x.fiche.code ?? "", x.fiche.site ?? "", t(PHASES[x.phase] ?? x.phase),
        x.fiche.causeRacine ?? "", x.nbOuvertes, x.nbEnRetard, x.aCompleter.map(t).join(" ; ")])];

    const escalade = [[t("Date"), t("Sujet"), t("Remonté par"), t("Qui porte"), t("Décision attendue"), t("Décidé en revue mensuelle")],
      ...(champs.escaladeHebdo ? [[jour(j), champs.escaladeHebdo, t("Revue hebdomadaire"), "", "", ""]] : [])];

    return [
      { nom: t("Lisez-moi"), lignes: lisezMoi, largeurs: [26, 30, 14, 40, 18, 44] },
      { nom: t("Ordres du jour"), lignes: ordres, largeurs: [22, 24, 12, 52], entete: true },
      { nom: t("Point quotidien"), lignes: quotidien, largeurs: [12, 11, 14, 14, 16, 14, 14, 14, 16, 40], entete: true },
      { nom: t("Indicateurs hebdo"), lignes: hebdo, largeurs: [10, 12, 16, 14, 16, 14, 14, 18, 14, 16, 30], entete: true },
      { nom: t("Plan d'actions"), lignes: actions, largeurs: [48, 14, 12, 18, 12, 12, 20, 12, 40], entete: true },
      { nom: t("Problèmes A3"), lignes: a3, largeurs: [40, 18, 14, 12, 22, 40, 14, 12, 50], entete: true },
      { nom: t("Escalade"), lignes: escalade, largeurs: [12, 48, 20, 18, 30, 24], entete: true },
    ];
  }

  /* ---------- Présentation de la revue hebdomadaire ---------- */

  /** Écart à l'import précédent, en clair. */
  function ecart(apres, avant, format, mauvaiseHausse) {
    if (apres == null || avant == null) return { detail: "" };
    const e = apres - avant;
    if (Math.abs(e) < 1e-9) return { detail: t("stable depuis l'import précédent") };
    return { detail: `${e > 0 ? "+" : ""}${format(e)} ${t("depuis l'import précédent")}`, ton: (e > 0) === mauvaiseHausse ? "rouge" : "vert" };
  }

  /** Diapositives (format de koobDiapos.presentation) de la revue hebdomadaire. */
  function diapos(d, champs = {}) {
    const j = d.bilan.jour, s = d.analyse.synthese, b = d.bilan, p = d.proposition, e = d.echelonnement, f = d.fournisseurs;
    const h = d.historique ?? [], apres = h.at(-1), avant = h.length > 1 ? h.at(-2) : null;
    const pts = v => fmt1.format(v * 100) + " pt";
    const valeur = apres?.valeurStock ?? s.valeurStockActuel, surstock = apres?.surstockValeur ?? s.surstockValeur;
    const service = apres?.tauxServiceObserve;
    const liste = [];

    liste.push({ couverture: true, titre: t("Revue hebdomadaire appro et planning"), sousTitre: [
      `${t("Semaine")} ${semaineIso(j)} · ${t("le")} ${jour(j)}`,
      [champs.equipe, champs.animateurHebdo ? `${t("animée par")} ${champs.animateurHebdo}` : ""].filter(Boolean).join(" · "),
      champs.participantsHebdo ? `${t("Participants :")} ${champs.participantsHebdo}` : "",
      `${t("Données au")} ${jour(s.au)}`].filter(Boolean) });

    liste.push({ titre: `${t("Ordre du jour")} · ${total(ORDRES.hebdomadaire)} min`, tableau: {
      entetes: [t("Point"), t("Durée"), t("Contenu")], poids: [3, 1, 6],
      lignes: ORDRES.hebdomadaire.map(([point, min, contenu]) => [t(point), `${min} min`, t(contenu)]) } });

    liste.push({ titre: t("Indicateurs de la semaine"), chiffres: [
      { libelle: t("Valeur du stock"), valeur: t(euros(valeur)), ...ecart(valeur, avant?.valeurStock, euros, true) },
      { libelle: t("Surstock"), valeur: t(euros(surstock)), ...ecart(surstock, avant?.surstockValeur, euros, true) },
      { libelle: t("Service obtenu"), valeur: service == null ? "—" : t(pct.format(service)), ...ecart(service, avant?.tauxServiceObserve, pts, false) },
      { libelle: t("Actions en retard"), valeur: t(fmt0.format(b.nbEnRetard)), detail: `${t("sur")} ${fmt0.format(b.nbOuvertes)} ${t("ouvertes")}`, ton: b.nbEnRetard ? "rouge" : "vert" },
    ], puces: [
      p ? `${t("Ruptures menacées :")} ${fmt0.format(p.nbUrgentes)}` : t("Proposition de commandes indisponible"),
      p ? `${t("Commandes à passer :")} ${euros(p.valeurTotale)}` : "",
      `${t("Stock dormant :")} ${euros(apres?.stockDormantValeur ?? s.stockDormantValeur)}`,
      b.tauxTenue != null ? `${t("Échéances tenues sur 30 jours :")} ${pct.format(b.tauxTenue)}` : "",
    ].filter(Boolean) });

    liste.push({ titre: t("Commandes à passer, par fournisseur"), tableau: {
      entetes: [t("Fournisseur"), t("Lignes"), t("Urgentes"), t("Valeur")], poids: [5, 1, 1, 2], vide: t("Rien à commander."),
      lignes: (p?.fournisseurs ?? []).map(x => [x.fournisseur || "—", fmt0.format(x.nbLignes), x.nbUrgentes ? fmt0.format(x.nbUrgentes) : "—", euros(x.valeur)]) },
      note: f?.receptionsChargees && f.fournisseurs.length
        ? `${t("Fournisseurs à recadrer :")} ${f.fournisseurs.slice(0, 5).map(x => x.mesure.fournisseur
          + (x.mesure.tauxALHeure == null ? "" : ` (${pct.format(x.mesure.tauxALHeure)} ${t("à l'heure")})`)).join(", ")}` : "" });

    liste.push({ titre: t("Commandes en cours à rééchelonner"), tableau: {
      entetes: [t("Article"), t("Site"), t("Fournisseur"), t("Échéances à revoir"), t("Annulées"), t("Trésorerie libérée")], poids: [3, 1, 3, 2, 1, 2],
      vide: e?.commandesChargees ? t("Aucune échéance à décaler, avancer ou annuler.") : t("Aucune commande ouverte chargée."),
      lignes: (e?.commandesChargees ? e.articles.filter(x => x.nbModifiees > 0) : []).map(x => [x.code, x.site ?? "", x.fournisseur ?? "",
        `${fmt0.format(x.nbModifiees)} / ${fmt0.format(x.nbEcheances)}`, x.nbAnnulees ? fmt0.format(x.nbAnnulees) : "—", euros(x.tresorerieLiberee)]) } });

    const ouvertes = parEcheance(d.actions);
    liste.push({ titre: t("Plan d'actions"), tableau: {
      entetes: [t("Action"), t("Qui"), t("Pour quand"), t("Statut")], poids: [6, 2, 2, 2], vide: t("Aucune action ouverte."),
      lignes: ouvertes.map(a => [a.titre + (a.code ? ` (${a.code})` : ""), a.responsable || t("à désigner"),
        a.echeance ? jour(a.echeance) + (a.echeance < j ? " · " + t("en retard") : "") : "—", t(STATUTS[a.statut])]) },
      note: `${fmt0.format(b.nbOuvertes)} ${t("ouvertes")} · ${fmt0.format(b.nbEnRetard)} ${t("en retard")} · ${fmt0.format(b.nbAEcheanceSemaine)} ${t("à échéance cette semaine")}`
        + (b.responsables.length ? " · " + b.responsables.map(c => `${c.responsable || t("à désigner")} ${fmt0.format(c.nbOuvertes)}`).join(", ") : "") });

    if (d.a3?.length) {
      liste.push({ titre: t("Problèmes A3"), tableau: {
        entetes: [t("Problème"), t("Responsable"), t("Phase PDCA"), t("Contre-mesures ouvertes"), t("En retard")], poids: [5, 2, 2, 2, 1],
        lignes: d.a3.map(x => [x.fiche.titre, x.fiche.responsable || "—", t(PHASES[x.phase] ?? x.phase), fmt0.format(x.nbOuvertes), x.nbEnRetard ? fmt0.format(x.nbEnRetard) : "—"]) } });
    }

    const enCours = (d.decisions ?? []).filter(x => x.statut === "PROPOSEE" || x.statut === "VALIDEE");
    liste.push({ titre: t("Escalade en revue mensuelle"), puces: [champs.escaladeHebdo || t("Ce que l'équipe ne peut pas régler seule : arbitrage, budget, décision de la direction…")],
      tableau: { entetes: [t("Décision en cours"), t("Statut"), t("Gain / an")], poids: [6, 2, 2], vide: t("Aucune décision proposée ou validée."),
        lignes: enCours.map(x => [x.titre, t(STATUTS_DECISION[x.statut] ?? x.statut), euros(x.attendu?.gainAnnuel)]) } });

    liste.push({ titre: t("Nouvelles actions"), tableau: { entetes: [t("Quoi"), t("Qui"), t("Pour quand")], poids: [6, 2, 2], lignes: Array.from({ length: 6 }, () => ["", "", ""]) },
      note: t("Une action se décrit par quoi, qui et pour quand ; sans les trois, ce n'est pas une action.") });
    return liste;
  }

  const api = { feuilles, diapos, ORDRES, semaineIso, joursOuvres, lundi, euros };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobKitRituels = api;
})(typeof window !== "undefined" ? window : globalThis);
