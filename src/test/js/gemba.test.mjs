// Tests du gemba walk (tournée terrain préparée par les données) : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

createRequire(import.meta.url)("../../main/resources/static/gemba.js");
const G = globalThis.koobGemba;

/** Article de /api/analyse réduit à ce que la tournée lit. */
const art = (code, o = {}) => ({ code, site: "1000", designation: "Article " + code, unite: "PC", prix: 10, stockFinal: 100, classeAbc: "B",
  magasinActuel: "MAG1", emplacementCible: "MAGASIN", sansConsommation: false, disponibiliteObservee: 1, valeurConsommationAnnuelle: 1000,
  gains: { surstockValeur: 0, dormant: false }, ...o });

const ARTICLES = [
  art("S1", { gains: { surstockValeur: 500, dormant: false } }),
  art("S2", { gains: { surstockValeur: 900, dormant: false }, magasinActuel: "MAG2" }),
  art("D1", { gains: { surstockValeur: 1000, dormant: true }, stockFinal: 50 }),
  art("R1", { disponibiliteObservee: 0.8, classeAbc: "A" }),
  art("R2", { disponibiliteObservee: 0.5, classeAbc: "C" }),
  art("E1", { emplacementCible: "BORD_DE_LIGNE", magasinActuel: "MAG1" }),
  art("E2", { emplacementCible: "MAGASIN", magasinActuel: "BDL-03", sansConsommation: true }),
  art("A1", { classeAbc: "A", stockFinal: 1000 }),
  art("X1", { site: "2000", gains: { surstockValeur: 99999, dormant: false } }),
];

test("la tournée retient pour chaque motif les articles les plus parlants, sur un site, dans l'ordre des magasins", () => {
  const t = G.preparer(ARTICLES, { site: "1000", aujourdhui: "2026-12-18", donneesAu: "2026-11-30", nbParMotif: { SURSTOCK: 2, CONTROLE: 1 } });
  assert.equal(t.site, "1000");
  assert.equal(t.donneesAu, "2026-11-30");
  const parCode = Object.fromEntries(t.lignes.map(l => [l.code, l.motifs]));
  assert.ok(!("X1" in parCode), "un autre site n'est pas visité");
  assert.deepEqual(parCode.S2, ["SURSTOCK"]);
  assert.deepEqual(parCode.D1, ["DORMANT"], "un dormant n'est pas compté en surstock");
  assert.deepEqual(parCode.R1, ["RUPTURE"], "classe A d'abord pour les ruptures");
  assert.deepEqual(parCode.E1, ["EMPLACEMENT"]);
  assert.ok(!("E2" in parCode), "un article sans consommation n'a pas d'emplacement à revoir");
  assert.deepEqual(parCode.A1, ["CONTROLE"]);
  assert.deepEqual(t.lignes.map(l => l.magasin), [...t.lignes.map(l => l.magasin)].sort(), "par magasin");
  assert.ok(t.lignes.every(l => l.constate === null && l.observation === "" && l.actionId === null));
});

test("un article déjà retenu laisse sa place au suivant et garde ses autres motifs, sauf le contrôle", () => {
  const t = G.preparer([art("R1", { disponibiliteObservee: 0.8, classeAbc: "A", emplacementCible: "BORD_DE_LIGNE", gains: { surstockValeur: 5, dormant: false } })],
    { aujourdhui: "2026-12-18" });
  assert.deepEqual(t.lignes.map(l => l.motifs), [["SURSTOCK", "RUPTURE", "EMPLACEMENT"]]);
});

test("l'emplacement actuel se lit dans le nom du magasin", () => {
  assert.equal(G.emplacementActuel({ magasinActuel: "bdl1" }), "BORD_DE_LIGNE");
  assert.equal(G.emplacementActuel({ magasinActuel: "MAG1" }), "MAGASIN");
  assert.equal(G.emplacementActuel({ magasinActuel: "ZONE-P" }, "zone"), "BORD_DE_LIGNE");
  assert.equal(G.emplacementActuel({}), null);
  assert.deepEqual(G.sites(ARTICLES), ["1000", "2000"]);
});

test("écart, exactitude et bilan de la tournée", () => {
  const l = (theo, constate, o = {}) => ({ stockTheorique: theo, constate, prix: 10, observation: "", actionId: null, ...o });
  assert.equal(G.ecart(l(100, 98)), -2);
  assert.equal(G.exact(l(100, 98)), true, "2 % tolérés");
  assert.equal(G.exact(l(100, 97)), false);
  assert.equal(G.exact(l(0, 0)), true);
  assert.equal(G.exact(l(0, 1)), false);
  assert.equal(G.exact(l(100, null)), null);
  const b = G.bilan({ lignes: [l(100, 98), l(100, 110, { observation: "Palette en trop" }), l(50, 40, { actionId: "action-x" }), l(10, null)] });
  assert.deepEqual(b, { nbLignes: 4, nbComptees: 3, nbExactes: 1, exactitude: 1 / 3, valeurEcartsAbsolus: 20 + 100 + 100,
    valeurEcartNet: -20 + 100 - 100, nbObservations: 1, nbActions: 1 });
  assert.equal(G.bilan({ lignes: [] }).exactitude, null);
});

test("une observation devient une action du plan, rituel gemba, échéance donnée", () => {
  const ligne = { code: "200580", site: "1000", unite: "PC", stockTheorique: 100, constate: 94, motifs: ["SURSTOCK", "EMPLACEMENT"],
    observation: "Trois palettes non étiquetées\nau fond de l'allée C" };
  const a = G.action(ligne, { echeance: "2026-12-25" });
  assert.equal(a.titre, "200580 · Trois palettes non étiquetées");
  assert.equal(a.rituel, "GEMBA");
  assert.equal(a.echeance, "2026-12-25");
  assert.equal(a.code, "200580");
  assert.match(a.commentaire, /Écart constaté : -6 PC/);
  assert.match(a.commentaire, /Motif de visite : Surstock, Emplacement à revoir/);
  assert.equal(G.action({ ...ligne, observation: "  " }), null);
  assert.ok(G.action({ ...ligne, observation: "x".repeat(400) }).titre.length <= 300);
});

test("une tournée relue du navigateur ne garde que les champs connus, aux formats attendus", () => {
  const t = G.relire({ version: 1, creeLe: "2026-12-18", site: "1000", intrus: "<script>", lignes: [
    { code: "A", motifs: ["SURSTOCK", "PIRATE"], constate: "12", observation: 3, actionId: "javascript:alert(1)", prix: Infinity },
    { code: "B", actionId: "action-ok-123", constate: 5 }, null, { pasDeCode: true }] });
  assert.equal(t.lignes.length, 2);
  assert.ok(!("intrus" in t));
  assert.deepEqual(t.lignes[0].motifs, ["SURSTOCK"]);
  assert.equal(t.lignes[0].constate, null);
  assert.equal(t.lignes[0].observation, "");
  assert.equal(t.lignes[0].actionId, null);
  assert.equal(t.lignes[0].prix, null);
  assert.equal(t.lignes[1].actionId, "action-ok-123");
  assert.equal(G.relire({ version: 2, lignes: [] }), null);
  assert.equal(G.relire(null), null);
  assert.equal(G.relire({ version: 1, lignes: new Array(101).fill({ code: "x" }) }), null);
});
