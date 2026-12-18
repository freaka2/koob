// Tests de l'audit 5S du bord de ligne (scores, avant/après, actions, relecture) : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
require("../../main/resources/static/audit-5s.js");
const A = globalThis.koobAudit5S;

const toutes = n => Object.fromEntries(Object.keys(A.CRITERES).map(c => [c, n]));
const audit = (id, zone, date, notes, plus = {}) => ({ id: "audit5s-" + id, zone, date, notes, auditeur: "", constats: "", photo: null, actions: {}, ...plus });

test("vingt critères, quatre par pilier, notés de 0 à 4", () => {
  assert.deepEqual(A.PILIERS.map(p => p.code), ["S1", "S2", "S3", "S4", "S5"]);
  assert.ok(A.PILIERS.every(p => p.criteres.length === 4));
  assert.equal(Object.keys(A.CRITERES).length, 20);
  assert.equal(A.ECHELLE.length, A.NOTE_MAX + 1);
});

test("les scores sur 100 ignorent les critères sans objet ; un pilier sans note n'a pas de score", () => {
  const s = A.scores(audit("a", "Ligne 1", "2027-01-10", { S1A: 4, S1B: 2, S1C: 0, S2A: 3, S3A: 9, S3B: 2.5, S4A: "4" }));
  assert.equal(s.parPilier.S1, 50, "(4 + 2 + 0) / 12");
  assert.equal(s.parPilier.S2, 75);
  assert.equal(s.parPilier.S3, null, "notes invalides ignorées");
  assert.equal(s.parPilier.S5, null);
  assert.equal(s.global, 56.3, "9 / 16, arrondi au dixième");
  assert.equal(s.nbNotes, 4);
  assert.equal(s.niveau.code, "ENGAGE");
  assert.equal(A.scores(audit("b", "Z", "2027-01-10", {})).global, null);
  assert.equal(A.scores(audit("b", "Z", "2027-01-10", {})).niveau, null);
  assert.deepEqual([0, 39.9, 40, 60, 80, 100].map(v => A.niveau(v).code), ["A_LANCER", "A_LANCER", "ENGAGE", "ETABLI", "EXEMPLAIRE", "EXEMPLAIRE"]);
});

test("les critères faibles sont ceux notés 0 ou 1, du plus faible au moins faible", () => {
  const f = A.faibles(audit("a", "Ligne 1", "2027-01-10", { S1A: 1, S2B: 0, S3C: 2, S4D: 1 }));
  assert.deepEqual(f.map(c => [c.code, c.note, c.pilier]), [["S2B", 0, "S2"], ["S1A", 1, "S1"], ["S4D", 1, "S4"]]);
});

test("l'avant/après d'une zone compare le premier et le dernier audit, sans tenir compte de la casse du nom", () => {
  const audits = [
    audit("c", "ligne 1 ", "2027-03-01", toutes(3)),
    audit("a", "Ligne 1", "2027-01-10", toutes(1)),
    audit("b", "Ligne  1", "2027-02-01", { ...toutes(2), S5A: undefined }),
    audit("d", "Magasin", "2027-01-15", toutes(4)),
  ];
  assert.deepEqual(A.historique(audits, "LIGNE 1").map(a => a.id), ["audit5s-a", "audit5s-b", "audit5s-c"]);
  const e = A.evolution(audits, "Ligne 1");
  assert.equal(e.nbAudits, 3);
  assert.equal(e.avant.id, "audit5s-a");
  assert.equal(e.apres.id, "audit5s-c");
  assert.equal(e.global, 50);
  assert.equal(e.parPilier.S3, 50);
  assert.equal(A.evolution(audits, "Magasin"), null, "un seul audit");
  const z = A.zones(audits);
  assert.deepEqual(z.map(x => [x.zone, x.score, x.nbAudits, x.ecart]), [["ligne 1", 75, 3, 50], ["Magasin", 100, 1, null]]);
});

test("un critère faible devient une action du plan, au rituel gemba", () => {
  const a = audit("a", "Ligne 1", "2027-01-10", { S2C: 0 }, { constats: "Pas d'étiquettes mini/maxi\nÀ voir avec l'équipe" });
  const act = A.action(a, "S2C", { echeance: "2027-01-17" });
  assert.equal(act.titre, "Ligne 1 · Les quantités minimum et maximum sont visibles à l'emplacement");
  assert.equal(act.rituel, "GEMBA");
  assert.equal(act.echeance, "2027-01-17");
  assert.equal(act.commentaire, "Audit 5S du 2027-01-10 · Ranger · note 0/4\nPas d'étiquettes mini/maxi\nÀ voir avec l'équipe");
  assert.equal(A.action(a, "S1A"), null, "critère non noté");
  assert.equal(A.action(a, "INCONNU"), null);
  assert.equal(A.action(a, "S2C", { t: s => s === "Ranger" ? "Set in order" : s }).commentaire.includes("Set in order"), true);
});

test("la relecture ne garde que des audits valides, des notes connues et des photos JPEG bornées", () => {
  const brut = { version: A.VERSION, audits: [
    { id: "audit5s-a", zone: "  Ligne 1 ", date: "2027-01-10", notes: { S1A: 4, S1B: 7, XX: 2, S2A: -1, S2B: 1.5 }, auditeur: "B".repeat(300),
      photo: "data:image/jpeg;base64,AAAA", actions: { S1A: "action-12", S1B: "javascript:x", XX: "action-1" }, piege: 1 },
    { id: "audit5s-a", zone: "Doublon", date: "2027-01-11" },
    { id: "autre-b", zone: "Z", date: "2027-01-10" },
    { id: "audit5s-c", zone: "", date: "2027-01-10" },
    { id: "audit5s-d", zone: "Z", date: "10/01/2027" },
    { id: "audit5s-e", zone: "Z", date: "2027-01-10", photo: "data:image/svg+xml;base64,AAAA" },
    { id: "audit5s-f", zone: "Z", date: "2027-01-10", photo: "data:image/jpeg;base64," + "A".repeat(A.PHOTO_MAX) },
    null, "x",
  ] };
  const r = A.relire(brut);
  assert.deepEqual(r.map(a => a.id), ["audit5s-a", "audit5s-e", "audit5s-f"]);
  assert.equal(r[0].zone, "Ligne 1");
  assert.deepEqual(r[0].notes, { S1A: 4 });
  assert.deepEqual(r[0].actions, { S1A: "action-12" });
  assert.equal(r[0].auditeur.length, 80);
  assert.equal(r[0].photo, "data:image/jpeg;base64,AAAA");
  assert.equal(r[0].piege, undefined);
  assert.equal(r[1].photo, null, "pas d'autre format que JPEG");
  assert.equal(r[2].photo, null, "photo trop lourde");
  assert.deepEqual(A.relire({ version: 99, audits: [] }), []);
  assert.deepEqual(A.relire(null), []);
  assert.match(A.nouvelId(0, 0.5), /^audit5s-0-[a-z0-9]+$/);
});

test("les audits sont rangés à part pour chaque espace en ligne", () => {
  assert.equal(A.cle(), "koob.audit5s");
  globalThis.koobEspace = { jeton: () => "abcdefghijklmnopqrstuvwxyz" };
  try { assert.equal(A.cle(), "koob.audit5s.abcdefghijklmnop"); } finally { delete globalThis.koobEspace; }
});
