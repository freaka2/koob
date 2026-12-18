// Tests de la fiche « cas client » anonymisée (avant / après d'un accompagnement) : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

createRequire(import.meta.url)("../../main/resources/static/cas-client.js");
const C = globalThis.koobCasClient;

/** Réponse de /api/suivi : référence de départ, dernier relevé, quatre mois mesurés. */
const SUIVI = {
  engagement: { client: "Fonderie Martin", debut: "2026-01-01", dureeMois: 6,
    reference: { au: "2026-01-01", valeurStock: 2375132, surstockValeur: 1246204, stockDormantValeur: 152283, tauxService: 0.9076 } },
  moisEnCours: 4,
  actuel: { au: "2026-04-30", valeurStock: 2065332, surstockValeur: 859451, stockDormantValeur: 160000, tauxService: 0.9576 },
};

test("les montants sont arrondis à deux chiffres significatifs", () => {
  assert.equal(C.arrondi(2375132), 2400000);
  assert.equal(C.arrondi(859451), 860000);
  assert.equal(C.arrondi(152283), 150000);
  assert.equal(C.arrondi(-309800), -310000);
  assert.equal(C.arrondi(0), 0);
  assert.equal(C.arrondi(null), null);
  assert.equal(C.arrondi(NaN), null);
});

test("l'écart relatif est arrondi au pour cent et absent sans point de départ positif", () => {
  assert.equal(C.variation(200, 174), -0.13);
  assert.equal(C.variation(0, 10), null);
  assert.equal(C.variation(-5, 10), null);
  assert.equal(C.variation(100, null), null);
});

test("avant / après : montants arrondis, service en points entiers, sens du progrès", () => {
  const r = C.resultats(SUIVI);
  assert.deepEqual(r.map(x => x.code), ["VALEUR_STOCK", "SURSTOCK", "STOCK_DORMANT", "TAUX_SERVICE"]);
  assert.deepEqual(r[0], { code: "VALEUR_STOCK", libelle: "Valeur du stock", taux: false, avant: 2400000, apres: 2100000, ecart: -0.13, progres: true });
  assert.equal(r[2].ecart, 0.05);
  assert.equal(r[2].progres, false, "un dormant qui monte n'est pas un progrès");
  assert.deepEqual(r[3], { code: "TAUX_SERVICE", libelle: "Taux de service", taux: true, avant: 91, apres: 96, ecart: 5, progres: true });
  assert.equal(C.tresorerie(SUIVI), 310000);
});

test("sans montants, seules les proportions restent ; un indicateur masqué disparaît", () => {
  const r = C.resultats(SUIVI, { montants: false, masques: ["STOCK_DORMANT"] });
  assert.deepEqual(r.map(x => x.code), ["VALEUR_STOCK", "SURSTOCK", "TAUX_SERVICE"]);
  assert.ok(r.filter(x => !x.taux).every(x => x.avant === null && x.apres === null));
  assert.deepEqual(C.resultats({ engagement: {} }), []);
  assert.deepEqual(C.resultats(null), []);
});

test("le titre met en avant la valeur du stock et le service, sans jamais vanter un recul", () => {
  const r = C.resultats(SUIVI);
  assert.equal(C.titreAuto(r, 4), "−13 % de valeur du stock et +5 points de service en 4 mois");
  assert.equal(C.titreAuto(r.filter(x => x.code === "SURSTOCK" || x.code === "STOCK_DORMANT"), 4), "−31 % de surstock en 4 mois");
  assert.equal(C.titreAuto([], 0), "Un accompagnement de la chaîne d'approvisionnement");
  const t = s => ({ "en 3 mois": "in 3 months", "Un accompagnement de la chaîne d'approvisionnement": "A supply chain engagement" })[s] ?? s;
  assert.equal(C.titreAuto([], 3, t), "A supply chain engagement in 3 months");
});

test("les noms à ne jamais citer sont trouvés sans casse ni accent, sur des mots entiers", () => {
  const noms = ["Fonderie Martin", "Dupont", "SA", ""];
  assert.deepEqual(C.fuites(["Chez la FONDERIE MARTIN, le stock…"], noms), ["Fonderie Martin"]);
  assert.deepEqual(C.fuites(["Témoignage de M. Dupônt."], noms), ["Dupont"]);
  assert.deepEqual(C.fuites(["Comme Dupontel le disait"], noms), [], "pas dans un autre mot");
  assert.deepEqual(C.fuites(["Une SA de 80 salariés"], noms), [], "un nom de moins de trois caractères est ignoré");
  assert.deepEqual(C.fuites(["Fonderie", "Martin"], noms), [], "les mots du nom pris séparément ne suffisent pas");
});

test("le texte à copier reprend titre, profil, résultats, leviers et témoignage", () => {
  const r = C.resultats(SUIVI, { masques: ["SURSTOCK", "STOCK_DORMANT"] });
  const txt = C.texte({ titre: "Titre", secteur: "Fonderie", taille: "MOYENNE", contexte: "Départ.", leviers: "• Rituels",
    temoignage: "Enfin clair.", fonction: "DG" }, r, { format: v => `${v / 1e6} M€` });
  assert.equal(txt, ["Titre", "Fonderie · 50 à 249 salariés", "", "Départ.", "", "Valeur du stock : 2.4 M€ → 2.1 M€ (−13 %)",
    "Taux de service : 91 % → 96 % (+5 points)", "", "• Rituels", "", "« Enfin clair. » — DG"].join("\n"));
});
