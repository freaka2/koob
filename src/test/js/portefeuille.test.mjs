// Tests du portefeuille du consultant (fiches de suivi gardées dans le navigateur) : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

createRequire(import.meta.url)("../../main/resources/static/portefeuille.js");
const P = globalThis.koobPortefeuille;
const ORIGINE = "https://koob.exemple.fr";

/** Réponse de /api/suivi pour un accompagnement de six mois commencé le 1er septembre 2026. */
function suivi({ client = "Fonderie Martin", debut = "2026-09-01", donneesAu = "2026-11-30", revues = [["2026-10", "2026-12-20"], ["2026-11", null]],
  statuts = ["DANS_LA_TRAJECTOIRE", "EN_RETARD"] } = {}) {
  return {
    engagement: { client, consultant: "Aurélie", debut, dureeMois: 6 },
    moisEnCours: 3, actuel: { au: donneesAu },
    objectifs: statuts.map((s, i) => ({ indicateur: ["VALEUR_STOCK", "STOCK_DORMANT", "SURSTOCK", "TAUX_SERVICE"][i], reference: 100, actuel: 90, cible: 80, avancement: 0.5, attendu: 0.4, statut: s })),
    comptesRendus: revues.map(([mois, prochaineRevue]) => ({ mois, faits: "secret", commentaire: "secret", recommandations: ["secret"], prochaineRevue })),
  };
}
const BILAN = { nbOuvertes: 6, nbEnRetard: 2 };

test("une fiche résume le suivi sans rien garder des comptes rendus ni des articles", () => {
  const f = P.fiche(suivi(), BILAN, { forfait: 600, aujourdhui: "2026-12-18", origine: ORIGINE, lien: ORIGINE + "/#k=abc_DEF.123-x&p=q_1", source: "heberge" });
  assert.equal(f.id, "fonderie-martin@2026-09-01");
  assert.equal(f.fin, "2027-03-01");
  assert.equal(f.dernierCompteRendu, "2026-11");
  assert.equal(f.prochaineRevue, "2026-12-20", "la prochaine revue du compte rendu le plus récent qui en fixe une");
  assert.deepEqual(f.actions, { ouvertes: 6, enRetard: 2 });
  assert.equal(f.lien, ORIGINE + "/#k=abc_DEF.123-x&p=q_1");
  assert.ok(!JSON.stringify(f).includes("secret"));
  assert.equal(P.fiche(suivi(), BILAN, { lien: "https://ailleurs.fr/#k=abc", origine: ORIGINE, aujourdhui: "2026-12-18" }).lien, null, "lien d'une autre adresse retiré");
  assert.equal(P.fiche(suivi(), BILAN, { lien: ORIGINE + "/#k=a\"><script>", origine: ORIGINE, aujourdhui: "2026-12-18" }).lien, null);
  assert.throws(() => P.fiche({ engagement: null }, BILAN), P.FicheInvalide);
  assert.equal(P.finDe("2026-01-31", 1), "2026-02-28");
  assert.equal(P.finDe("2026-08-15", 6), "2027-02-15");
});

test("une fiche reçue est vérifiée champ par champ et perd tout lien d'accès", () => {
  const f = P.fiche(suivi(), BILAN, { forfait: 600, aujourdhui: "2026-12-18", origine: ORIGINE, lien: ORIGINE + "/#k=abc", source: "heberge" });
  const relue = P.lireFiche(JSON.stringify({ ...f, champInconnu: "x", lien: ORIGINE + "/#k=abc" }));
  assert.equal(relue.source, "fichier");
  assert.equal(relue.lien, null);
  assert.ok(!("champInconnu" in relue));
  const mauvaises = [
    "pas du json", JSON.stringify({ ...f, format: "autre" }), JSON.stringify({ ...f, version: 2 }),
    JSON.stringify({ ...f, debut: "2026-13-45" }), JSON.stringify({ ...f, debut: "01/09/2026" }), JSON.stringify({ ...f, dureeMois: 0 }),
    JSON.stringify({ ...f, dureeMois: 2.5 }), JSON.stringify({ ...f, client: "x".repeat(121) }), JSON.stringify({ ...f, client: { a: 1 } }),
    JSON.stringify({ ...f, objectifs: [{ indicateur: "AUTRE", statut: "ATTEINT" }] }), JSON.stringify({ ...f, objectifs: [{ indicateur: "SURSTOCK", statut: "ATTEINT", actuel: "1e3" }] }),
    JSON.stringify({ ...f, prochaineRevue: "<img src=x>" }), JSON.stringify({ ...f, forfait: -5 }), JSON.stringify({ ...f, dernierCompteRendu: "2026-1" }),
  ];
  for (const m of mauvaises) assert.throws(() => P.lireFiche(m), P.FicheInvalide, m.slice(0, 60));
  assert.equal(P.lireFiche(JSON.stringify({ ...f, moisEnCours: 99 })).moisEnCours, 6, "borné à la durée");
});

test("fusionner remplace la fiche du même client et garde le forfait et le lien connus", () => {
  const a = P.fiche(suivi(), BILAN, { forfait: 600, aujourdhui: "2026-12-01", origine: ORIGINE, lien: ORIGINE + "/#k=abc", source: "heberge" });
  const b = P.fiche(suivi({ client: "Négoce Durand" }), BILAN, { aujourdhui: "2026-12-01" });
  let liste = P.fusionner(P.fusionner([], a), b);
  assert.equal(liste.length, 2);
  const maj = P.fiche(suivi({ client: "FONDERIE  martin", donneesAu: "2026-12-15" }), BILAN, { aujourdhui: "2026-12-18" });
  liste = P.fusionner(liste, maj);
  assert.equal(liste.length, 2, "même client, même début : même fiche");
  const f = liste.find(x => x.id === a.id);
  assert.equal(f.donneesAu, "2026-12-15");
  assert.equal(f.forfait, 600);
  assert.equal(f.lien, ORIGINE + "/#k=abc");
  const plein = Array.from({ length: P.NB_FICHES_MAX }, (_, i) => ({ ...b, id: "c" + i }));
  assert.throws(() => P.fusionner(plein, a), /deux cents/);
});

test("les alertes disent ce qui presse, et la synthèse ce que pèse le portefeuille", () => {
  const j = "2026-12-18";
  const enRetard = P.fiche(suivi({ revues: [["2026-11", "2026-12-10"]], donneesAu: "2026-10-15" }), BILAN, { forfait: 600, aujourdhui: j });
  const aRenouveler = P.fiche(suivi({ client: "Négoce Durand", debut: "2026-07-01", revues: [["2026-11", "2026-12-22"]], statuts: ["ATTEINT"] }),
    { nbOuvertes: 1, nbEnRetard: 0 }, { forfait: 450, aujourdhui: j });
  const termine = P.fiche(suivi({ client: "BTP Robert", debut: "2026-01-01", revues: [] }), BILAN, { forfait: 500, aujourdhui: j });
  const sansRevue = P.fiche(suivi({ client: "Agro Plats", debut: "2026-11-01", revues: [], donneesAu: "2026-12-10", statuts: [] }), { nbOuvertes: 0, nbEnRetard: 0 }, { aujourdhui: j });

  const codes = f => P.alertes(f, j).map(a => a[1]);
  assert.deepEqual(codes(enRetard), ["REVUE_DEPASSEE", "DONNEES_ANCIENNES", "OBJECTIFS_EN_RETARD", "ACTIONS_EN_RETARD"]);
  assert.equal(P.alertes(enRetard, j)[0][3], 8, "revue dépassée de huit jours");
  assert.equal(P.alertes(enRetard, j)[1][3], 64, "données de soixante-quatre jours");
  assert.deepEqual(codes(aRenouveler), ["RENOUVELLEMENT", "REVUE_PROCHE"]);
  assert.equal(P.alertes(aRenouveler, j)[0][3], 14, "fin le 1er janvier");
  assert.deepEqual(codes(termine), ["TERMINE", "OBJECTIFS_EN_RETARD", "ACTIONS_EN_RETARD"], "plus de revue ni de données à réclamer");
  assert.deepEqual(codes(sansRevue), ["SANS_REVUE"]);

  assert.deepEqual(P.trier([sansRevue, termine, aRenouveler, enRetard], j).map(f => f.client),
    ["Fonderie Martin", "BTP Robert", "Négoce Durand", "Agro Plats"]);
  const s = P.synthese([enRetard, aRenouveler, termine, sansRevue], j);
  assert.equal(s.nbClients, 4);
  assert.equal(s.nbActifs, 3);
  assert.equal(s.revenuMensuel, 1050, "les forfaits des accompagnements en cours, terminé exclu");
  assert.equal(s.nbRevues, 2, "une dépassée, une sous sept jours");
  assert.equal(s.nbRenouvellements, 1);
  assert.equal(s.revenuARenouveler, 450);
  assert.deepEqual(s.objectifs, { ATTEINT: 1, DANS_LA_TRAJECTOIRE: 1, EN_RETARD: 1, NON_MESURABLE: 0 });
});

test("le portefeuille se garde dans le navigateur ; une fiche abîmée y est ignorée", () => {
  const memoire = new Map();
  globalThis.localStorage = { getItem: k => memoire.get(k) ?? null, setItem: (k, v) => memoire.set(k, String(v)) };
  try {
    const a = P.fiche(suivi(), BILAN, { forfait: 600, aujourdhui: "2026-12-01" });
    assert.equal(P.rafraichir(a), false, "pas d'ajout sans geste de l'utilisateur");
    P.enregistrer([a, { format: "autre" }]);
    assert.equal(P.charger().length, 1);
    assert.equal(P.rafraichir(P.fiche(suivi({ donneesAu: "2026-12-15" }), BILAN, { aujourdhui: "2026-12-18" })), true);
    assert.equal(P.charger()[0].donneesAu, "2026-12-15");
    assert.equal(P.charger()[0].forfait, 600);
    memoire.set("koob.portefeuille", "{pas du json");
    assert.deepEqual(P.charger(), []);
  } finally {
    delete globalThis.localStorage;
  }
});
