// Tests du kit des rituels (classeur Excel et présentation PowerPoint écrits dans le navigateur) : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
require("../../main/resources/static/classeur.js");
require("../../main/resources/static/diapos.js");
require("../../main/resources/static/kit-rituels.js");
const C = globalThis.koobClasseur, D = globalThis.koobDiapos, K = globalThis.koobKitRituels;

/** Données d'une page des rituels, telles que les API les renvoient (vendredi 18 décembre 2026). */
function donnees({ nbActions = 3, a3 = true, proposition = true } = {}) {
  const actions = Array.from({ length: nbActions }, (_, i) => ({
    id: "a" + i, titre: `Action ${i} <urgent> & co`, responsable: i % 2 ? "Julie" : null, echeance: i === 0 ? null : `2026-12-${String(10 + i).padStart(2, "0")}`,
    statut: i === nbActions - 1 ? "FAITE" : "A_FAIRE", rituel: "HEBDOMADAIRE", code: i === 1 ? "REF-1" : null, site: null, commentaire: null, faiteLe: null }));
  return {
    analyse: { synthese: { au: "2026-12-15", valeurStockActuel: 1_234_567.4, surstockValeur: 210_000, stockDormantValeur: 45_000 } },
    historique: [
      { au: "2026-11-15", valeurStock: 1_300_000, surstockValeur: 250_000, stockDormantValeur: 50_000, tauxServiceObserve: 0.91 },
      { au: "2026-12-15", valeurStock: 1_234_567.4, surstockValeur: 210_000, stockDormantValeur: 45_000, tauxServiceObserve: 0.94 }],
    evolution: null,
    proposition: proposition ? { nbUrgentes: 2, valeurTotale: 18_500, lignes: [{ urgente: true }, { urgente: true }, { urgente: false }],
      fournisseurs: [{ fournisseur: "Acier & Fils", nbLignes: 3, nbUrgentes: 2, valeur: 18_500 }] } : null,
    echelonnement: { commandesChargees: true, au: "2026-12-15", articles: [{ code: "REF-2", site: "LYON", fournisseur: "Acier & Fils", nbModifiees: 1, nbEcheances: 2,
      nbAnnulees: 0, tresorerieLiberee: 3_200, lignes: [{ dateActuelle: "2026-12-01", action: "DECALER" }, { dateActuelle: "2027-01-10", action: "AVANCER" }] }] },
    fournisseurs: { receptionsChargees: true, fournisseurs: [{ mesure: { fournisseur: "Acier & Fils", tauxALHeure: 0.62 }, ecartMoyenJours: 4 }] },
    decisions: [{ titre: "Baisser le stock de sécurité des vis", statut: "VALIDEE", attendu: { gainAnnuel: 12_000 } }],
    actions,
    bilan: { jour: "2026-12-18", nbOuvertes: nbActions - 1, nbEnRetard: 1, nbAEcheanceSemaine: 1, tauxTenue: 0.75, responsables: [{ responsable: "Julie", nbOuvertes: 1, nbEnRetard: 0 }] },
    a3: a3 ? [{ fiche: { titre: "Ruptures répétées sur les vis", responsable: "Marc", code: "REF-1", site: "LYON", causeRacine: "Délai ERP faux" },
      phase: "DO", nbOuvertes: 1, nbEnRetard: 0, aCompleter: ["Résultat mesuré"] }] : [],
  };
}
const CHAMPS = { equipe: "Appro <Lyon>", animateurHebdo: "Sophie", joursSansAccident: "42", escaladeHebdo: "Budget magasin" };

/** Textes des diapositives, dans l'ordre, et contrôle que chaque XML est bien formé (balises équilibrées). */
async function diapositives(blob) {
  const parties = await C.parties(blob);
  const noms = [...parties.keys()].filter(n => /^ppt\/slides\/slide\d+\.xml$/.test(n)).sort((a, b) => parseInt(a.slice(16)) - parseInt(b.slice(16)));
  for (const [nom, xml] of parties) if (nom.endsWith(".xml") || nom.endsWith(".rels")) assert.ok(equilibre(xml), `${nom} mal formé`);
  return { parties, textes: noms.map(n => [...parties.get(n).matchAll(/<a:t>([^<]*)<\/a:t>/g)].map(m => m[1])) };
}
function equilibre(xml) {
  const pile = [];
  for (const [, ferme, nom, auto] of xml.replace(/<\?[^>]*\?>/g, "").matchAll(/<(\/?)([\w:]+)[^>]*?(\/?)>/g)) {
    if (auto) continue;
    if (!ferme) pile.push(nom); else if (pile.pop() !== nom) return false;
  }
  return pile.length === 0;
}

test("le classeur du kit se relit : feuilles, point du jour prérempli, semaines à venir", async () => {
  const { feuilles } = await C.lire(new Uint8Array(await C.ecrire(K.feuilles(donnees(), CHAMPS)).arrayBuffer()));
  assert.deepEqual(feuilles.map(f => f.nom), ["Lisez-moi", "Ordres du jour", "Point quotidien", "Indicateurs hebdo", "Plan d'actions", "Problèmes A3", "Escalade"]);
  const f = nom => feuilles.find(x => x.nom === nom).lignes;
  assert.deepEqual(f("Lisez-moi")[2], ["Équipe ou secteur", "Appro <Lyon>"]);
  assert.equal(f("Ordres du jour").length, 1 + 5 + 5 + 6);
  const q = f("Point quotidien");
  assert.equal(q.length, 21, "vingt jours ouvrés");
  assert.deepEqual(q[1].slice(0, 8), ["18/12/2026", "Vendredi", "42", "", "1234567", "2", "2", "1"]);
  assert.deepEqual(q[2].slice(0, 2), ["21/12/2026", "Lundi"], "le week-end est sauté");
  const h = f("Indicateurs hebdo");
  assert.equal(h.length, 1 + 1 + 1 + 12, "import précédent, semaine en cours, douze semaines à venir");
  assert.deepEqual(h[1].slice(0, 6), ["46", "09/11/2026", "1300000", "250000", "50000", "91"]);
  assert.deepEqual(h[2].slice(0, 10), ["51", "14/12/2026", "1234567", "210000", "45000", "94", "2", "18500", "1", "75"]);
  assert.deepEqual(h[3].slice(0, 2), ["52", "21/12/2026"]);
  const a = f("Plan d'actions");
  assert.deepEqual(a.slice(1).map(l => l[0]), ["Action 1 <urgent> & co", "Action 0 <urgent> & co", "Action 2 <urgent> & co"], "échéances d'abord, sans échéance ensuite, faites à la fin");
  assert.equal(f("Problèmes A3")[1][4], "Do : contre-mesures");
  assert.deepEqual(f("Escalade")[1].slice(0, 3), ["18/12/2026", "Budget magasin", "Revue hebdomadaire"]);
});

test("une valeur absente ou non numérique laisse la cellule vide sans abîmer le classeur", async () => {
  const d = donnees({ proposition: false });
  d.historique = [];
  d.bilan.tauxTenue = null;
  const { feuilles } = await C.lire(new Uint8Array(await C.ecrire(K.feuilles(d, { joursSansAccident: "beaucoup" })).arrayBuffer()));
  const q = feuilles[2].lignes, h = feuilles[3].lignes;
  assert.equal(q[1][2], "beaucoup");
  assert.equal(h.length, 1 + 1 + 12);
  assert.deepEqual(h[1].slice(0, 10), ["51", "14/12/2026", "1234567", "210000", "45000", "", "", "", "1"]);
  assert.equal((await C.parties(C.ecrire([{ nom: "N", lignes: [[NaN, Infinity, 1]] }]))).get("xl/worksheets/sheet1.xml").match(/<c /g).length, 1);
});

test("la présentation de la revue hebdomadaire : une diapositive par point, textes échappés, XML bien formé", async () => {
  const { parties, textes } = await diapositives(D.presentation(K.diapos(donnees(), CHAMPS), { pied: "koob · Revue" }));
  assert.equal(textes.length, 9);
  assert.match(parties.get("[Content_Types].xml"), /slide9\.xml/);
  assert.equal(textes[0][0], "Revue hebdomadaire appro et planning");
  assert.ok(textes[0].includes("Semaine 51 · le 18/12/2026"));
  assert.ok(textes[0].includes("Appro &lt;Lyon&gt; · animée par Sophie"), "les saisies de l'équipe sont échappées");
  assert.equal(textes[1][0], "Ordre du jour · 45 min");
  assert.ok(textes[2].includes("-65 k€ depuis l'import précédent"));
  assert.ok(textes[2].includes("+3 pt depuis l'import précédent"));
  assert.ok(textes[3].includes("Acier &amp; Fils"));
  assert.ok(textes[3].some(x => x.startsWith("Fournisseurs à recadrer : Acier &amp; Fils (62")));
  assert.ok(textes[5].includes("Action 1 &lt;urgent&gt; &amp; co (REF-1)"));
  assert.ok(textes[5].some(x => x.startsWith("14/12/2026 · en retard")) === false && textes[5].includes("11/12/2026 · en retard"));
  assert.equal(textes[6][0], "Problèmes A3");
  assert.ok(textes[7].includes("Budget magasin"));
  assert.ok(textes.every((t, i) => t.at(-1) === `koob · Revue · ${i + 1}/9`));
});

test("un plan d'actions trop long est coupé avec la mention du reste ; sans A3, pas de diapositive A3", async () => {
  const { textes } = await diapositives(D.presentation(K.diapos(donnees({ nbActions: 40, a3: false }), {})));
  assert.equal(textes.length, 8);
  assert.ok(!textes.some(t => t[0] === "Problèmes A3"));
  const plan = textes.find(t => t[0] === "Plan d'actions");
  const suite = plan.find(x => /^et \d+ autres$/.test(x));
  assert.ok(suite, "la suite est annoncée");
  const affichees = plan.filter(x => x.startsWith("Action ")).length;
  assert.ok(affichees >= 5 && affichees <= D.LIGNES_MAX);
  assert.equal(affichees + Number(suite.match(/\d+/)[0]), 39);
});

test("sans proposition de commandes, les diapositives le disent au lieu de chiffres faux", async () => {
  const { textes } = await diapositives(D.presentation(K.diapos(donnees({ proposition: false }), {})));
  assert.ok(textes[2].includes("Proposition de commandes indisponible"));
  assert.ok(textes[3].includes("Rien à commander."));
});

test("jours ouvrés et semaines ISO", () => {
  assert.deepEqual(K.joursOuvres("2026-12-19", 3), ["2026-12-21", "2026-12-22", "2026-12-23"]);
  assert.equal(K.lundi("2026-12-20"), "2026-12-14");
  assert.equal(K.semaineIso("2026-12-18"), 51);
  assert.equal(K.semaineIso("2021-01-03"), 53);
  assert.equal(K.semaineIso("2027-01-04"), 1);
  assert.throws(() => D.presentation([]), /au moins une diapositive/);
});
