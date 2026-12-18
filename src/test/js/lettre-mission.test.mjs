// Tests de la lettre de mission (honoraires, échéancier, durée, relecture) : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
require("../../main/resources/static/lettre-mission.js");
const L = globalThis.koobLettreMission;

const PROPOSITION = { client: "Atelier Martin", auteur: "A. Conseil", tarif: 900, lignes: [
  { libelle: "Diagnostic", jours: 2, forfait: 0, mois: 0, inclus: true },
  { libelle: "Gemba walk", jours: 1.5, forfait: 0, mois: 0, inclus: true },
  { libelle: "Suivi mensuel", jours: 0, forfait: 600, mois: 6, inclus: true },
  { libelle: "Revue trimestrielle", jours: 0, forfait: 250, mois: 3, inclus: true },
  { libelle: "Formation", jours: 3, forfait: 0, mois: 0, inclus: false },
] };

test("les honoraires reprennent les prestations retenues : jours × tarif, forfait × mois, TVA", () => {
  const h = L.honoraires(PROPOSITION);
  assert.deepEqual(h.lignes.map(l => l.libelle), ["Diagnostic", "Gemba walk", "Suivi mensuel", "Revue trimestrielle"]);
  assert.equal(h.totalJours, 3150);
  assert.equal(h.totalForfaits, 4350);
  assert.equal(h.totalHT, 7500);
  assert.equal(h.tva, 1500);
  assert.equal(h.ttc, 9000);
  assert.equal(h.nbJours, 3.5);
  assert.equal(L.honoraires(PROPOSITION, { tva: 0 }).ttc, 7500);
  assert.equal(L.honoraires(PROPOSITION, { tva: 5 }).tauxTva, 0.2, "taux hors bornes : 20 %");
});

test("les valeurs aberrantes de la proposition ne donnent pas de montant négatif", () => {
  const h = L.honoraires({ tarif: -900, lignes: [{ libelle: "X", jours: 2, forfait: -5, mois: 2.7, inclus: true }, null, "y"] });
  assert.equal(h.totalHT, 0);
  assert.equal(L.honoraires(null).totalHT, 0);
  assert.equal(L.honoraires({ tarif: 900, lignes: [{ libelle: "S", forfait: 100, mois: 2.7, inclus: true }] }).totalHT, 200, "mois entiers");
});

test("l'échéancier fait l'acompte, le solde des journées et les mensualités, pour le total HT", () => {
  const h = L.honoraires(PROPOSITION), e = L.echeancier(h);
  assert.deepEqual(e.slice(0, 2).map(x => [x.code, x.montant]), [["ACOMPTE", 945], ["SOLDE", 2205]]);
  assert.deepEqual(e.filter(x => x.code === "MOIS").map(x => x.montant), [850, 850, 850, 600, 600, 600]);
  assert.equal(Math.round(e.reduce((s, x) => s + x.montant, 0) * 100) / 100, h.totalHT);
  assert.deepEqual(L.echeancier(h, { acompte: 1 }).slice(0, 1).map(x => [x.code, x.montant]), [["ACOMPTE", 3150]]);
  assert.equal(L.echeancier(h, { acompte: 1 }).filter(x => x.code === "SOLDE").length, 0, "pas de solde nul");
  assert.equal(L.echeancier(h, { acompte: 0 }).filter(x => x.code === "ACOMPTE").length, 0);
  assert.equal(L.echeancier(L.honoraires({ tarif: 900, lignes: [] })).length, 0);
});

test("la mission finit la veille du même jour, autant de mois plus tard que le plus long engagement", () => {
  const h = L.honoraires(PROPOSITION);
  assert.equal(L.fin("2027-01-15", h), "2027-07-14");
  assert.equal(L.fin("2027-01-01", h), "2027-06-30");
  const jours = L.honoraires({ tarif: 900, lignes: [{ libelle: "D", jours: 2, inclus: true }] });
  assert.equal(L.fin("2027-01-31", jours, 1), "2027-02-28", "jour ramené au dernier du mois");
  assert.equal(L.fin("2027-11-10", jours, 3), "2028-02-09", "passage d'année");
  assert.equal(L.fin("2027-02-30", h), null);
  assert.equal(L.fin("demain", h), null);
  assert.equal(L.moisEcheance("2027-11-30", 3), "2028-01");
  assert.equal(L.moisEcheance("x", 1), null);
});

test("la relecture ne garde que des réglages valides et des textes bornés", () => {
  const r = L.relire({ client: "A".repeat(500), debut: "2027-13-01", tva: 2, acompte: -1, delaiPaiement: 400, delaiJours: 0,
    contexte: "Mon contexte", donnees: "", resiliation: 42, autre: "x", __proto__: { piege: 1 } });
  assert.equal(r.client.length, 120);
  assert.equal(r.debut, null);
  assert.equal(r.tva, 0.2);
  assert.equal(r.acompte, 0.3);
  assert.equal(r.delaiPaiement, 30);
  assert.equal(r.delaiJours, 3);
  assert.equal(r.contexte, "Mon contexte");
  assert.equal(r.donnees, "", "clause retirée");
  assert.equal(r.resiliation, null, "clause proposée");
  assert.equal("autre" in r, false);
  assert.equal(r.piege, undefined);
  assert.equal(L.relire({ debut: "2027-03-01", tva: 0.055 }).debut, "2027-03-01");
  assert.equal(L.relire("x").tva, 0.2);
});
