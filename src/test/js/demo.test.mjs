// Tests du compte rendu de démonstration (e-mail de suite, prospect avancé) : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
require("../../main/resources/static/prospects.js");
require("../../main/resources/static/demo.js");
const D = globalThis.koobCompteRenduDemo, P = globalThis.koobProspects;

const SYNTHESE = { valeurStockActuel: 2065332, surstockValeur: 859451, nbArticlesEnSurstock: 44, tresorerieLiberee: 981146,
  tauxServiceObserveGlobal: 0.9576, stockDormantValeur: 121826, nbArticlesDormants: 10 };
const FORMAT = { euros: v => `${Math.round(v / 1000)} k€`, pourcent: v => `${(v * 100).toFixed(1)} %`, date: d => d.split("-").reverse().join("/") };

test("les chiffres cités viennent de la synthèse, dans l'ordre du catalogue ; un chiffre absent est omis", () => {
  const c = D.chiffres(SYNTHESE, ["SERVICE", "SURSTOCK", "GAIN"]);
  assert.deepEqual(c.map(x => x.code), ["SURSTOCK", "SERVICE"]);
  assert.equal(c[0].nombre, 44);
  assert.equal(c[0].detail, "articles concernés");
  assert.deepEqual(D.chiffres(null), []);
  assert.deepEqual(D.chiffres(SYNTHESE).map(x => x.code), D.PAR_DEFAUT);
});

test("l'e-mail reprend chiffres, réactions, priorités, questions et suite ; les rubriques vides sont omises", () => {
  const cr = D.relire({ entreprise: "Fonderie Martin", contact: "Monsieur Martin", date: "2026-12-18",
    reactions: "Le surstock\n- Les dormants\n\n", priorites: "", objections: "• Temps de l'équipe", suite: "Remise de la proposition",
    suiteLe: "2026-12-22", signature: "Aurore\n06 00", chiffres: ["SURSTOCK", "SERVICE"] });
  const m = D.courriel(cr, D.chiffres(SYNTHESE, cr.chiffres), FORMAT);
  assert.equal(m.objet, "Suite à notre démonstration du 18/12/2026 · Fonderie Martin");
  assert.equal(m.corps, ["Bonjour Monsieur Martin,", "", "Merci pour le temps accordé le 18/12/2026. Voici ce que nous avons vu ensemble sur vos données.",
    "", "Les chiffres clés :", "- Surstock : 859 k€ (44 articles concernés)", "- Taux de service observé : 95.8 %",
    "", "Ce qui vous a fait réagir :", "- Le surstock", "- Les dormants",
    "", "Vos questions, et nos réponses :", "- Temps de l'équipe",
    "", "Prochaine étape : Remise de la proposition (22/12/2026).", "", "Bien cordialement,", "Aurore", "06 00"].join("\n"));
  const vide = D.courriel(D.relire({}), [], FORMAT);
  assert.equal(vide.objet, "Suite à notre démonstration");
  assert.match(vide.corps, /^Bonjour,\n\nMerci pour le temps accordé\./);
  assert.ok(!vide.corps.includes("Prochaine étape"));
});

test("le lien de messagerie n'a pas de destinataire et encode objet et corps", () => {
  const l = D.mailto({ objet: "A & B ?", corps: "ligne 1\nligne 2 #" });
  assert.equal(l, "mailto:?subject=A%20%26%20B%20%3F&body=ligne%201%0Aligne%202%20%23");
});

test("le prospect passe en démonstration faite, jamais en arrière ni s'il est clos ; suite, relance et notes suivent", () => {
  const p = P.valider({ id: "prospect-a", entreprise: "A", etape: "RDV", prochaineAction: "Caler la démo", notes: "Salon" });
  const cr = D.relire({ date: "2026-12-18", participants: "DG", reactions: "Un\nDeux\nTrois\nQuatre", suite: "Proposition", suiteLe: "2026-12-22" });
  const m = D.pourProspect(p, cr, { etapes: P.ETAPES, aujourdhui: "2026-12-19" });
  assert.deepEqual(m, { etape: "DEMO", prochaineAction: "Proposition", relance: "2026-12-22",
    notes: "Salon\n\nDémonstration du 2026-12-18 (DG)\n- Un\n- Deux\n- Trois" });
  assert.equal(D.pourProspect({ ...p, etape: "PROPOSITION" }, cr, { etapes: P.ETAPES, aujourdhui: "2026-12-19" }).etape, "PROPOSITION");
  assert.equal(D.pourProspect({ ...p, etape: "PERDU" }, cr, { etapes: P.ETAPES, aujourdhui: "2026-12-19" }).etape, "PERDU");
  const sansSuite = D.pourProspect(p, D.relire({}), { etapes: P.ETAPES, aujourdhui: "2026-12-19" });
  assert.equal(sansSuite.prochaineAction, "Caler la démo");
  assert.equal(sansSuite.notes, "Salon\n\nDémonstration du 2026-12-19");
  assert.ok(D.pourProspect({ ...p, notes: "x".repeat(1999) }, cr, { etapes: P.ETAPES, aujourdhui: "2026-12-19" }).notes.length <= 2000);
  assert.doesNotThrow(() => P.modifier(p, m, "2026-12-19"));
});

test("un compte rendu relu ne garde que les champs connus, bornés et valides", () => {
  const cr = D.relire({ prospectId: "javascript:x", date: "18/12/2026", suiteLe: "2026-02-30x", reactions: "r".repeat(3000), chiffres: ["SURSTOCK", "PIRATE"], intrus: 1 });
  assert.equal(cr.prospectId, null);
  assert.equal(cr.date, null);
  assert.equal(cr.suiteLe, null);
  assert.equal(cr.reactions.length, 2000);
  assert.deepEqual(cr.chiffres, ["SURSTOCK"]);
  assert.ok(!("intrus" in cr));
  assert.deepEqual(D.relire(null).chiffres, D.PAR_DEFAUT);
});
