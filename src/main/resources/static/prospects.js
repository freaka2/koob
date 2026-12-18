"use strict";
/*
 * Prospects du consultant : de la première prise de contact à la signature, ce qui est en cours, ce qu'il faut
 * relancer et ce que vaut le portefeuille d'affaires.
 *
 * Gardé dans ce navigateur (localStorage), comme le portefeuille clients : rien ne part sans geste de l'utilisateur.
 * Ce fichier n'a pas de dépendance : il est testé sous Node (src/test/js).
 */
(function (racine) {
  const CLE = "koob.prospects";
  const NB_MAX = 500;
  /** Étapes de la vente, dans l'ordre, avec la probabilité de signer retenue pour le montant pondéré. */
  const ETAPES = {
    CONTACT: { libelle: "Premier contact", probabilite: 0.05 },
    ESTIMATION: { libelle: "Estimation envoyée", probabilite: 0.1 },
    RDV: { libelle: "Rendez-vous pris", probabilite: 0.2 },
    DEMO: { libelle: "Démonstration faite", probabilite: 0.35 },
    PROPOSITION: { libelle: "Proposition remise", probabilite: 0.5 },
    SIGNE: { libelle: "Signé", probabilite: 1 },
    PERDU: { libelle: "Perdu", probabilite: 0 },
  };
  const CLOSES = ["SIGNE", "PERDU"];
  /** Un prospect en cours sans relance datée, ou resté plus longtemps que ceci à la même étape, est à relancer. */
  const JOURS_SANS_NOUVELLES = 21;
  const DATE = /^\d{4}-\d{2}-\d{2}$/;

  class ProspectInvalide extends Error {}

  const fini = v => typeof v === "number" && Number.isFinite(v);
  const jours = (de, a) => Math.round((Date.parse(a + "T12:00:00Z") - Date.parse(de + "T12:00:00Z")) / 864e5);
  const texte = (v, n, nom, requis = false) => {
    if (v == null || v === "") { if (requis) throw new ProspectInvalide(`${nom} : obligatoire`); return ""; }
    if (typeof v !== "string") throw new ProspectInvalide(`${nom} : texte attendu`);
    const s = v.trim();
    if (requis && !s) throw new ProspectInvalide(`${nom} : obligatoire`);
    if (s.length > n) throw new ProspectInvalide(`${nom} : ${n} caractères au plus`);
    return s;
  };
  const date = (v, nom) => {
    if (v == null || v === "") return null;
    if (typeof v !== "string" || !DATE.test(v) || Number.isNaN(Date.parse(v))) throw new ProspectInvalide(`${nom} : date invalide`);
    return v;
  };

  /** Identifiant stable et lisible : le nom de l'entreprise sans accent, puis un suffixe pour les homonymes. */
  function identifiant(entreprise, existants = []) {
    const base = "prospect-" + (String(entreprise ?? "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase()
      .replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 60) || "sans-nom");
    let id = base, n = 2;
    while (existants.includes(id)) id = `${base}-${n++}`;
    return id;
  }

  /** Prospect vérifié en liste blanche : champs connus, textes bornés, dates et montants valides, étape connue. */
  function valider(p) {
    if (!p || typeof p !== "object") throw new ProspectInvalide("Prospect invalide");
    if (!Object.hasOwn(ETAPES, p.etape)) throw new ProspectInvalide("Étape inconnue");
    if (p.montant != null && !(fini(p.montant) && p.montant >= 0 && p.montant <= 1e8)) throw new ProspectInvalide("Montant : nombre positif attendu");
    if (typeof p.id !== "string" || !/^prospect-[a-z0-9-]{1,80}$/.test(p.id)) throw new ProspectInvalide("Identifiant invalide");
    const historique = Array.isArray(p.historique) ? p.historique.slice(-50).filter(h => h && Object.hasOwn(ETAPES, h.etape) && typeof h.le === "string" && DATE.test(h.le))
      .map(h => ({ etape: h.etape, le: h.le })) : [];
    return {
      id: p.id, entreprise: texte(p.entreprise, 120, "Entreprise", true), contact: texte(p.contact, 120, "Contact"),
      secteur: texte(p.secteur, 80, "Secteur"), source: texte(p.source, 80, "Origine"), etape: p.etape,
      montant: p.montant ?? null, prochaineAction: texte(p.prochaineAction, 200, "Prochaine action"), relance: date(p.relance, "Relance"),
      notes: texte(p.notes, 2000, "Notes"), historique, creeLe: date(p.creeLe, "Créé le"), modifieLe: date(p.modifieLe, "Modifié le"),
    };
  }

  /** Nouveau prospect saisi : à l'étape choisie (premier contact par défaut), daté du jour. */
  function nouveau(saisie, { aujourdhui, existants = [] }) {
    const etape = saisie.etape ?? "CONTACT";
    return valider({ ...saisie, id: identifiant(saisie.entreprise, existants), etape, historique: [{ etape, le: aujourdhui }],
      creeLe: aujourdhui, modifieLe: aujourdhui });
  }

  /** Modification : les champs saisis remplacent les anciens ; un changement d'étape est daté dans l'historique. */
  function modifier(p, saisie, aujourdhui) {
    const etape = saisie.etape ?? p.etape;
    const historique = etape !== p.etape ? [...p.historique, { etape, le: aujourdhui }] : p.historique;
    return valider({ ...p, ...saisie, id: p.id, etape, historique, creeLe: p.creeLe, modifieLe: aujourdhui });
  }

  /** Date d'entrée dans l'étape actuelle (la dernière de l'historique pour cette étape, sinon la création). */
  function depuis(p) {
    for (let i = p.historique.length - 1; i >= 0; i--) if (p.historique[i].etape === p.etape) return p.historique[i].le;
    return p.creeLe;
  }

  /**
   * Prospects en cours à relancer, du plus en retard au moins en retard : relance datée arrivée, ou aucune relance
   * datée et plus de trois semaines à la même étape. [prospect, jours de retard, motif].
   */
  function relances(liste, aujourdhui) {
    return liste.filter(p => !CLOSES.includes(p.etape)).flatMap(p => {
      if (p.relance) return p.relance <= aujourdhui ? [[p, jours(p.relance, aujourdhui), "RELANCE"]] : [];
      const d = depuis(p);
      const n = d ? jours(d, aujourdhui) : 0;
      return n > JOURS_SANS_NOUVELLES ? [[p, n - JOURS_SANS_NOUVELLES, "SANS_NOUVELLES"]] : [];
    }).sort((a, b) => b[1] - a[1] || a[0].entreprise.localeCompare(b[0].entreprise));
  }

  /**
   * Synthèse : prospects par étape ; en cours ; montant en jeu (somme des montants en cours) et montant pondéré par la
   * probabilité de l'étape ; signé ; taux de transformation = signés / (signés + perdus) ; délai moyen de signature
   * (jours de la création à l'entrée en « signé », pour les prospects suivis avant leur signature).
   */
  function synthese(liste) {
    const parEtape = Object.fromEntries(Object.keys(ETAPES).map(e => [e, 0]));
    liste.forEach(p => parEtape[p.etape]++);
    const enCours = liste.filter(p => !CLOSES.includes(p.etape));
    const signes = liste.filter(p => p.etape === "SIGNE");
    const delais = signes.filter(p => p.historique.some(h => h.etape !== "SIGNE")).map(p => p.creeLe && depuis(p) ? jours(p.creeLe, depuis(p)) : null).filter(fini);
    return {
      parEtape, nbEnCours: enCours.length,
      montantEnJeu: enCours.reduce((s, p) => s + (p.montant ?? 0), 0),
      montantPondere: enCours.reduce((s, p) => s + (p.montant ?? 0) * ETAPES[p.etape].probabilite, 0),
      montantSigne: signes.reduce((s, p) => s + (p.montant ?? 0), 0),
      tauxTransformation: signes.length + parEtape.PERDU ? signes.length / (signes.length + parEtape.PERDU) : null,
      delaiSignature: delais.length ? delais.reduce((s, d) => s + d, 0) / delais.length : null,
    };
  }

  /**
   * Saisie préremplie avec ce que koob garde dans ce navigateur : l'entreprise et le contact du pré-diagnostic ou de
   * l'estimation, le montant de la proposition en cours (jours × tarif + forfait × mois des prestations retenues) et
   * l'étape la plus avancée atteinte.
   */
  function depuisKoob({ estimation = null, prediagnostic = null, proposition = null } = {}) {
    const lignes = Array.isArray(proposition?.lignes) ? proposition.lignes.filter(l => l && l.inclus) : [];
    const tarif = fini(proposition?.tarif) ? proposition.tarif : 0;
    const montant = lignes.length ? lignes.reduce((s, l) => s + (fini(l.jours) ? l.jours : 0) * tarif + (fini(l.forfait) ? l.forfait : 0) * (fini(l.mois) ? l.mois : 0), 0) : null;
    const entreprise = proposition?.client || prediagnostic?.entreprise || estimation?.entreprise || "";
    const etape = lignes.length ? "PROPOSITION" : prediagnostic?.entreprise ? "RDV" : estimation?.entreprise ? "ESTIMATION" : "CONTACT";
    return { entreprise: String(entreprise).slice(0, 120), contact: String(proposition?.contact || prediagnostic?.contact || "").slice(0, 120),
      montant: montant == null ? null : Math.round(montant), etape };
  }

  /* ---------- Stockage dans ce navigateur ---------- */
  const stockage = () => { try { return racine.localStorage ?? null; } catch (_) { return null; } };
  function charger() {
    try {
      const brut = JSON.parse(stockage()?.getItem(CLE) ?? "[]");
      return Array.isArray(brut) ? brut.slice(0, NB_MAX).flatMap(p => { try { return [valider(p)]; } catch (_) { return []; } }) : [];
    } catch (_) { return []; }
  }
  function enregistrer(liste) {
    if (liste.length > NB_MAX) throw new ProspectInvalide("Cinq cents prospects au plus");
    stockage()?.setItem(CLE, JSON.stringify(liste));
  }

  const api = { CLE, NB_MAX, ETAPES, CLOSES, JOURS_SANS_NOUVELLES, ProspectInvalide, identifiant, valider, nouveau, modifier, depuis,
    relances, synthese, depuisKoob, charger, enregistrer };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobProspects = api;
})(typeof window !== "undefined" ? window : globalThis);
