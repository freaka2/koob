// Tests des prospects du consultant (de la prise de contact à la signature) : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

createRequire(import.meta.url)("../../main/resources/static/prospects.js");
const P = globalThis.koobProspects;

test("un nouveau prospect est daté, identifié par son nom et commence au premier contact", () => {
  const p = P.nouveau({ entreprise: "  Fonderie Ça Va  ", contact: "M. Martin" }, { aujourdhui: "2026-12-01" });
  assert.equal(p.id, "prospect-fonderie-ca-va");
  assert.equal(p.entreprise, "Fonderie Ça Va");
  assert.equal(p.etape, "CONTACT");
  assert.deepEqual(p.historique, [{ etape: "CONTACT", le: "2026-12-01" }]);
  assert.equal(P.nouveau({ entreprise: "Fonderie ça va" }, { aujourdhui: "2026-12-01", existants: [p.id] }).id, "prospect-fonderie-ca-va-2");
  assert.equal(P.nouveau({ entreprise: "!!!" }, { aujourdhui: "2026-12-01" }).id, "prospect-sans-nom");
});

test("la saisie est vérifiée en liste blanche", () => {
  const base = { aujourdhui: "2026-12-01" };
  assert.throws(() => P.nouveau({ entreprise: " " }, base), /Entreprise : obligatoire/);
  assert.throws(() => P.nouveau({ entreprise: "X", etape: "GAGNE" }, base), /Étape inconnue/);
  assert.throws(() => P.nouveau({ entreprise: "X", montant: -5 }, base), /Montant/);
  assert.throws(() => P.nouveau({ entreprise: "X", montant: Infinity }, base), /Montant/);
  assert.throws(() => P.nouveau({ entreprise: "X", relance: "<img src=x>" }, base), /Relance : date invalide/);
  assert.throws(() => P.nouveau({ entreprise: "X", notes: "n".repeat(2001) }, base), /Notes : 2000 caractères au plus/);
  assert.throws(() => P.valider({ id: "javascript:alert(1)", entreprise: "X", etape: "CONTACT" }), /Identifiant invalide/);
  const p = P.valider({ id: "prospect-x", entreprise: "X", etape: "DEMO", intrus: 1, historique: [{ etape: "DEMO", le: "2026-12-01", pirate: 1 }, { etape: "?", le: "x" }] });
  assert.ok(!("intrus" in p));
  assert.deepEqual(p.historique, [{ etape: "DEMO", le: "2026-12-01" }]);
});

test("un changement d'étape est daté ; les autres modifications ne touchent pas l'historique", () => {
  let p = P.nouveau({ entreprise: "Négoce Durand" }, { aujourdhui: "2026-11-01" });
  p = P.modifier(p, { prochaineAction: "Envoyer l'estimation" }, "2026-11-02");
  assert.equal(p.historique.length, 1);
  p = P.modifier(p, { etape: "DEMO" }, "2026-11-20");
  assert.deepEqual(p.historique.map(h => h.etape), ["CONTACT", "DEMO"]);
  assert.equal(P.depuis(p), "2026-11-20");
  assert.equal(p.creeLe, "2026-11-01");
  assert.equal(p.modifieLe, "2026-11-20");
});

test("à relancer : relance datée arrivée, ou trois semaines sans nouvelles à la même étape", () => {
  const j = "2026-12-18";
  const p = (entreprise, o) => P.valider({ id: P.identifiant(entreprise), entreprise, etape: "RDV", historique: [{ etape: o.etape ?? "RDV", le: o.depuis ?? j }], creeLe: o.depuis ?? j, ...o });
  const liste = [
    p("A relancer hier", { relance: "2026-12-17" }),
    p("A relancer demain", { relance: "2026-12-19", depuis: "2026-01-01" }),
    p("Oublie", { depuis: "2026-11-01" }),
    p("Recent", { depuis: "2026-12-10" }),
    p("Signe", { etape: "SIGNE", relance: "2026-01-01" }),
  ];
  const r = P.relances(liste, j);
  assert.deepEqual(r.map(([x, n, m]) => [x.entreprise, n, m]), [["Oublie", 47 - 21, "SANS_NOUVELLES"], ["A relancer hier", 1, "RELANCE"]]);
});

test("synthèse : montant en jeu, pondéré par l'étape, signé, transformation et délai de signature", () => {
  const p = (id, etape, montant, historique = [{ etape, le: "2026-12-01" }], creeLe = "2026-12-01") =>
    P.valider({ id: "prospect-" + id, entreprise: id, etape, montant, historique, creeLe });
  const s = P.synthese([
    p("a", "DEMO", 10000), p("b", "PROPOSITION", 20000), p("c", "CONTACT", null),
    p("d", "SIGNE", 15000, [{ etape: "CONTACT", le: "2026-10-01" }, { etape: "SIGNE", le: "2026-11-30" }], "2026-10-01"),
    p("e", "PERDU", 9000), p("f", "PERDU", 0),
  ]);
  assert.equal(s.nbEnCours, 3);
  assert.equal(s.montantEnJeu, 30000);
  assert.equal(s.montantPondere, 10000 * 0.35 + 20000 * 0.5);
  assert.equal(s.montantSigne, 15000);
  assert.equal(s.tauxTransformation, 1 / 3);
  assert.equal(s.delaiSignature, 60);
  assert.equal(P.synthese([]).tauxTransformation, null);
  assert.equal(P.synthese([p("g", "SIGNE", 1000)]).delaiSignature, null, "signé dès sa saisie : pas de délai");
});

test("koob préremplit l'entreprise, le contact, le montant de la proposition et l'étape atteinte", () => {
  const proposition = { client: "Fonderie Martin", contact: "Mme Roux", tarif: 900, lignes: [
    { inclus: true, jours: 3, forfait: 0, mois: 0 }, { inclus: true, jours: 0, forfait: 600, mois: 6 }, { inclus: false, jours: 10, forfait: 0, mois: 0 }] };
  assert.deepEqual(P.depuisKoob({ proposition, estimation: { entreprise: "Autre" } }),
    { entreprise: "Fonderie Martin", contact: "Mme Roux", montant: 3 * 900 + 600 * 6, etape: "PROPOSITION" });
  assert.deepEqual(P.depuisKoob({ estimation: { entreprise: "Négoce Durand" } }), { entreprise: "Négoce Durand", contact: "", montant: null, etape: "ESTIMATION" });
  assert.deepEqual(P.depuisKoob({ prediagnostic: { entreprise: "Atelier", contact: "DG" } }), { entreprise: "Atelier", contact: "DG", montant: null, etape: "RDV" });
  assert.deepEqual(P.depuisKoob(), { entreprise: "", contact: "", montant: null, etape: "CONTACT" });
});
