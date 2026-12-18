"use strict";
/*
 * Audit 5S du bord de ligne, mené pendant le gemba walk : vingt critères (quatre par pilier) notés de 0 à 4 par zone,
 * un constat écrit et une photo par audit. Les audits successifs d'une zone montrent l'avant/après ; les critères
 * faibles deviennent des actions du plan.
 *
 * Gardé dans ce navigateur. Testé sous Node (src/test/js).
 */
(function (racine) {
  const CLE = "koob.audit5s";
  const VERSION = 1;
  const MAX_AUDITS = 300;
  const NOTE_MAX = 4;
  /** Une note ≤ ce seuil fait proposer une action. */
  const SEUIL_FAIBLE = 1;
  const ID = /^audit5s-[a-z0-9-]{1,80}$/;
  const PHOTO = /^data:image\/jpeg;base64,[A-Za-z0-9+/]+=*$/;
  const PHOTO_MAX = 200000;

  const PILIERS = [
    { code: "S1", libelle: "Trier", question: "Ne garder au poste que ce qui sert", criteres: [
      ["S1A", "Aucun article inutile au bord de ligne (cassé, périmé, d'un autre poste)"],
      ["S1B", "Le stock au poste ne dépasse pas le besoin défini (quantité ou durée)"],
      ["S1C", "Pas d'outillage ni de document inutile sur le poste"],
      ["S1D", "Une zone d'attente des articles à trier existe et se vide régulièrement"]] },
    { code: "S2", libelle: "Ranger", question: "Une place pour chaque chose, chaque chose à sa place", criteres: [
      ["S2A", "Chaque emplacement est identifié (adresse et référence)"],
      ["S2B", "Chaque article est à son emplacement, rien au sol ni dans les allées"],
      ["S2C", "Les quantités minimum et maximum sont visibles à l'emplacement"],
      ["S2D", "Les articles les plus utilisés sont les plus accessibles"]] },
    { code: "S3", libelle: "Nettoyer", question: "Nettoyer pour voir les anomalies", criteres: [
      ["S3A", "Sol, rayonnages et contenants propres"],
      ["S3B", "Les emballages vides sont évacués au fil de l'eau"],
      ["S3C", "Les anomalies (fuite, casse, étiquette illisible) sont signalées"],
      ["S3D", "Le matériel de nettoyage est disponible et rangé"]] },
    { code: "S4", libelle: "Standardiser", question: "Rendre la règle visible et commune", criteres: [
      ["S4A", "Les règles du bord de ligne sont affichées (plan, standard en photo)"],
      ["S4B", "Qui réapprovisionne, quand et comment est défini"],
      ["S4C", "Marquages au sol et codes couleur sont homogènes"],
      ["S4D", "Toutes les équipes appliquent le même standard"]] },
    { code: "S5", libelle: "Maintenir", question: "Faire durer, en faire une habitude", criteres: [
      ["S5A", "Les audits 5S ont lieu au rythme prévu"],
      ["S5B", "Les actions des audits précédents sont réalisées"],
      ["S5C", "Le résultat du dernier audit est affiché sur la zone"],
      ["S5D", "Les équipes proposent elles-mêmes des améliorations"]] },
  ].map(p => ({ ...p, criteres: p.criteres.map(([code, libelle]) => ({ code, libelle })) }));
  const CRITERES = Object.fromEntries(PILIERS.flatMap(p => p.criteres.map(c => [c.code, { ...c, pilier: p.code }])));

  /** Repères de notation, de 0 à 4. */
  const ECHELLE = ["Absent", "Rarement", "En partie", "Presque toujours", "Toujours"];

  /** Niveau d'après le score sur 100. */
  const NIVEAUX = [[80, "EXEMPLAIRE", "Exemplaire"], [60, "ETABLI", "Établi"], [40, "ENGAGE", "Engagé"], [0, "A_LANCER", "À lancer"]];
  function niveau(score) {
    if (score == null) return null;
    const [, code, libelle] = NIVEAUX.find(([seuil]) => score >= seuil);
    return { code, libelle };
  }

  const noteValide = v => Number.isInteger(v) && v >= 0 && v <= NOTE_MAX;
  const moyenne100 = notes => notes.length ? Math.round(notes.reduce((s, n) => s + n, 0) / (notes.length * NOTE_MAX) * 1000) / 10 : null;

  /**
   * Scores sur 100 : par pilier, somme des notes / (4 × critères notés) ; global, même calcul sur tous les critères
   * notés. Un critère « sans objet » (non noté) ne compte pas ; un pilier sans note n'a pas de score.
   */
  function scores(audit) {
    const notes = audit?.notes ?? {};
    const parPilier = Object.fromEntries(PILIERS.map(p => [p.code, moyenne100(p.criteres.map(c => notes[c.code]).filter(noteValide))]));
    const toutes = Object.keys(CRITERES).map(c => notes[c]).filter(noteValide);
    const global = moyenne100(toutes);
    return { parPilier, global, niveau: niveau(global), nbNotes: toutes.length };
  }

  /** Critères notés au plus à SEUIL_FAIBLE, du plus faible au moins faible, dans l'ordre des piliers à note égale. */
  function faibles(audit) {
    const notes = audit?.notes ?? {};
    return Object.values(CRITERES).filter(c => noteValide(notes[c.code]) && notes[c.code] <= SEUIL_FAIBLE)
      .map(c => ({ ...c, note: notes[c.code] }))
      .sort((a, b) => a.note - b.note);
  }

  /** Audits d'une zone, du plus ancien au plus récent (date, puis ordre de création). */
  function historique(audits, zone) {
    const z = normaliserZone(zone);
    return audits.map((a, i) => [a, i]).filter(([a]) => normaliserZone(a.zone) === z)
      .sort(([a, i], [b, j]) => a.date.localeCompare(b.date) || i - j).map(([a]) => a);
  }
  const normaliserZone = z => String(z ?? "").trim().replace(/\s+/g, " ").toLowerCase();

  /**
   * Avant/après d'une zone : premier et dernier audit, écart de score global et par pilier (en points). null s'il y a
   * moins de deux audits.
   */
  function evolution(audits, zone) {
    const h = historique(audits, zone);
    if (h.length < 2) return null;
    const avant = h[0], apres = h[h.length - 1], sa = scores(avant), sb = scores(apres);
    const ecart = (x, y) => x == null || y == null ? null : Math.round((y - x) * 10) / 10;
    return { avant, apres, nbAudits: h.length, global: ecart(sa.global, sb.global),
      parPilier: Object.fromEntries(PILIERS.map(p => [p.code, ecart(sa.parPilier[p.code], sb.parPilier[p.code])])) };
  }

  /** Une ligne par zone : dernier audit, son score et l'écart avec le premier ; zones les plus faibles d'abord. */
  function zones(audits) {
    const noms = new Map();
    for (const a of audits) { const z = normaliserZone(a.zone); if (z && !noms.has(z)) noms.set(z, a.zone.trim()); }
    return [...noms.values()].map(zone => {
      const h = historique(audits, zone), dernier = h[h.length - 1], s = scores(dernier), e = evolution(audits, zone);
      return { zone: dernier.zone.trim(), dernier, score: s.global, niveau: s.niveau, nbAudits: h.length, ecart: e?.global ?? null };
    }).sort((a, b) => (a.score ?? -1) - (b.score ?? -1) || a.zone.localeCompare(b.zone));
  }

  /** Action du plan pour un critère faible : titre « zone · critère », rituel gemba, constat en commentaire. */
  function action(audit, codeCritere, { echeance, t = x => x } = {}) {
    const c = CRITERES[codeCritere];
    if (!c || !noteValide(audit?.notes?.[codeCritere])) return null;
    const p = PILIERS.find(x => x.code === c.pilier);
    const commentaire = [`${t("Audit 5S du")} ${audit.date} · ${t(p.libelle)} · ${t("note")} ${audit.notes[codeCritere]}/${NOTE_MAX}`,
      audit.constats?.trim() ?? ""].filter(Boolean).join("\n");
    return { titre: `${audit.zone.trim()} · ${t(c.libelle)}`.slice(0, 300), responsable: "", echeance, rituel: "GEMBA", code: "", site: "",
      commentaire: commentaire.slice(0, 2000), statut: null };
  }

  const DATE = /^\d{4}-\d{2}-\d{2}$/;
  /** Audit relu depuis le navigateur : champs connus, notes entières de 0 à 4 sur des critères connus ; sinon null. */
  function relireAudit(brut) {
    if (!brut || typeof brut !== "object" || typeof brut.id !== "string" || !ID.test(brut.id)) return null;
    const zone = typeof brut.zone === "string" ? brut.zone.trim().slice(0, 80) : "";
    if (!zone || typeof brut.date !== "string" || !DATE.test(brut.date)) return null;
    const texte = (v, n) => typeof v === "string" ? v.slice(0, n) : "";
    const notes = {};
    if (brut.notes && typeof brut.notes === "object") for (const c of Object.keys(CRITERES)) if (noteValide(brut.notes[c])) notes[c] = brut.notes[c];
    const actions = {};
    if (brut.actions && typeof brut.actions === "object")
      for (const c of Object.keys(CRITERES)) { const v = brut.actions[c]; if (typeof v === "string" && /^action-[\w-]{1,120}$/.test(v)) actions[c] = v; }
    const photo = typeof brut.photo === "string" && brut.photo.length <= PHOTO_MAX && PHOTO.test(brut.photo) ? brut.photo : null;
    return { id: brut.id, zone, date: brut.date, auditeur: texte(brut.auditeur, 80), notes, constats: texte(brut.constats, 2000), photo, actions };
  }
  function relire(brut) {
    if (!brut || brut.version !== VERSION || !Array.isArray(brut.audits)) return [];
    const vus = new Set();
    return brut.audits.slice(0, MAX_AUDITS).map(relireAudit).filter(a => a && !vus.has(a.id) && vus.add(a.id));
  }

  function nouvelId(maintenant = Date.now(), alea = Math.random()) {
    return `audit5s-${maintenant.toString(36)}-${Math.floor(alea * 36 ** 6).toString(36)}`;
  }

  const stockage = () => { try { return racine.localStorage ?? null; } catch (_) { return null; } };
  /** Les audits sont gardés à part pour chaque espace en ligne (comme la tournée du gemba walk). */
  function cle() {
    const jeton = racine.koobEspace?.jeton?.();
    return typeof jeton === "string" && jeton ? CLE + "." + jeton.slice(0, 16) : CLE;
  }
  function charger() { try { return relire(JSON.parse(stockage()?.getItem(cle()) ?? "null")); } catch (_) { return []; } }
  /** Enregistre ; renvoie false si le navigateur manque de place (photos trop nombreuses). */
  function enregistrer(audits) {
    try { stockage()?.setItem(cle(), JSON.stringify({ version: VERSION, audits: audits.slice(0, MAX_AUDITS) })); return true; } catch (_) { return false; }
  }

  const api = { CLE, cle, VERSION, PILIERS, CRITERES, ECHELLE, NOTE_MAX, SEUIL_FAIBLE, PHOTO_MAX, niveau, scores, faibles, historique,
    evolution, zones, action, relireAudit, relire, nouvelId, charger, enregistrer };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  racine.koobAudit5S = api;
})(typeof window !== "undefined" ? window : globalThis);
