// Tests de la pseudonymisation faite dans le navigateur : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { readFileSync } from "node:fs";

createRequire(import.meta.url)("../../main/resources/static/anonymisation.js");
const A = globalThis.koobAnonymisation;
const CLE = new Uint8Array(32).fill(7);
const exemple = nom => readFileSync(new URL("../../main/resources/exemples/sap/" + nom, import.meta.url));

test("les colonnes sensibles sont reconnues, pas les quantités ni les types", () => {
  const cols = A.colonnesSensibles(["Matériel", "Désignation article", "Division", "Type de mouvement", "Quantité", "Groupe de marchandises"]);
  assert.deepEqual(cols.map(c => c.nom), ["Matériel", "Désignation article", "Groupe de marchandises"]);
});

test("« Reference » ambigu : article seulement s'il n'y a pas d'autre colonne article", () => {
  assert.deepEqual(A.colonnesSensibles(["Item", "Reference", "Qty"]).map(c => c.nom), ["Item"]);
  assert.deepEqual(A.colonnesSensibles(["Reference", "Qty"]).map(c => c.nom), ["Reference"]);
});

test("pseudonymes stables, zéros de tête ignorés, classes A/B laissées", async () => {
  const p = await A.pseudonymiseur(CLE);
  assert.match(await p("P-001"), /^ZK[0-9A-HJKMNP-TV-Z]{10}$/);
  assert.equal(await p("000123"), await p("123"));
  assert.notEqual(await p("P-001"), await p("P-002"));
  const autre = await A.pseudonymiseur(new Uint8Array(32).fill(8));
  assert.notEqual(await p("P-001"), await autre("P-001"), "une autre clé donne d'autres pseudonymes");
  const r = await A.pseudonymiserTexte("Article;Famille;Qté\nP-001;A;5\n", p);
  assert.ok(r.texte.includes(";A;5"));
});

test("un fichier pseudonymisé ne contient plus aucune valeur sensible et se relit à l'identique", async () => {
  const p = await A.pseudonymiseur(CLE);
  for (const nom of ["articles.csv", "mouvements-mb51.csv", "receptions-achats.csv", "affectations.csv", "postes.csv"]) {
    const texte = A.decoder(exemple(nom));
    const r = await A.pseudonymiserTexte(texte, p);
    assert.ok(r.colonnes.length > 0, nom + " : colonnes reconnues");
    for (const reel of r.correspondances.values()) {
      if (reel.length > 3) assert.ok(!r.texte.includes(reel), nom + " : " + reel + " ne doit plus apparaître");
    }
    assert.equal(A.reidentifierTexte(r.texte, r.correspondances).split("\n").length, texte.split("\n").length);
  }
});

test("liste SAP à barres verticales et champs entre guillemets", async () => {
  const p = await A.pseudonymiseur(CLE);
  const sap = "---------------\n| Matériel | Texte court article | Qté |\n---------------\n| 4711 | Vis \"M6\"; inox | 12 |\n";
  const r = await A.pseudonymiserTexte(sap, p);
  assert.deepEqual(r.colonnes, ["Matériel", "Texte court article"]);
  const ligne = r.texte.split("\n")[3];
  assert.match(ligne, /^\|ZK\w{10}\|ZK\w{10}\| 12 \|$/);
  // Comme le lecteur du serveur : un guillemet au milieu d'un champ ouvre une zone citée et disparaît.
  assert.equal(r.correspondances.get(ligne.split("|")[2]), "Vis M6; inox");
  const csv = await A.pseudonymiserTexte('Article;Désignation\n"P;1";"Joint ""torique"""\n', p);
  assert.ok(!csv.texte.includes("torique"));
});

test("les réponses retrouvent les vraies valeurs, échappées selon le format", async () => {
  const p = await A.pseudonymiseur(CLE);
  const z = await p("Vis \"M6\"; =inox");
  const table = new Map([[z, 'Vis "M6"; =inox']]);
  assert.deepEqual(JSON.parse(A.reidentifierJson(JSON.stringify({ d: z, l: [z] }), table)), { d: 'Vis "M6"; =inox', l: ['Vis "M6"; =inox'] });
  assert.equal(A.reidentifierCsv(`code;designation\r\nX;${z}\r\n`, table), `code;designation\r\nX;"Vis ""M6""; =inox"\r\n`);
  const formule = await p("=CMD()");
  assert.equal(A.reidentifierCsv(`a;b\n${formule};1\n`, new Map([[formule, "=CMD()"]])), "a;b\n'=CMD();1\n");
});

test("les valeurs renvoyées au serveur repassent en pseudonymes, clés comprises", () => {
  const inverse = new Map([["P-001", "ZK0000000001"], ["Roulements", "ZK0000000002"]]);
  assert.deepEqual(A.versPseudonymes({ article: "P-001", tauxParArticle: { "P-001": 0.98 }, classe: "A", familles: ["Roulements"], n: 3 }, inverse),
    { article: "ZK0000000001", tauxParArticle: { ZK0000000001: 0.98 }, classe: "A", familles: ["ZK0000000002"], n: 3 });
});

test("un code ou une désignation écrits dans un texte libre partent aussi en pseudonymes, mot entier seulement", () => {
  const inverse = new Map([["ROUL-6204", "ZK0000000001"], ["Roulement SKF 6204", "ZK0000000002"], ["12", "ZK0000000003"], ["A", "ZK0000000004"]]);
  const envoye = A.versPseudonymes({
    titre: "Article ROUL-6204 : surstock · Roulement SKF 6204",
    situation: "Le ROUL-6204, vu le 2012-05-01 : 12 pièces (classe A)",
    code: "ROUL-6204", seul: "ROUL-6204X",
  }, inverse);
  assert.deepEqual(envoye, {
    titre: "Article ZK0000000001 : surstock · ZK0000000002",
    situation: "Le ZK0000000001, vu le 2012-05-01 : ZK0000000003 pièces (classe A)",
    code: "ZK0000000001", seul: "ROUL-6204X",
  });
  // Au retour, le texte affiché redevient celui saisi.
  const table = new Map([...inverse].map(([v, p]) => [p, v]));
  assert.equal(A.reidentifierTexte(envoye.titre, table), "Article ROUL-6204 : surstock · Roulement SKF 6204");
});

test("table de correspondance : chiffrée, illisible sans la clé du navigateur", async () => {
  const table = new Map([["ZK0000000001", "Roulement 6204 — client secret"]]);
  const chiffre = await A.chiffrerTable(table, CLE);
  assert.ok(!Buffer.from(chiffre).toString("latin1").includes("Roulement"));
  assert.deepEqual(await A.dechiffrerTable(chiffre, CLE), table);
  await assert.rejects(A.dechiffrerTable(chiffre, new Uint8Array(32).fill(9)));
});

test("même article dans les articles (200000) et les mouvements (000000000000200000) : même pseudonyme", async () => {
  const p = await A.pseudonymiseur(CLE);
  const art = await A.pseudonymiserTexte(A.decoder(exemple("articles.csv")), p);
  const mvt = await A.pseudonymiserTexte(A.decoder(exemple("mouvements-mb51.csv")), p);
  const z = await p("200000");
  assert.ok(art.texte.includes(z) && mvt.texte.includes(z));
  assert.equal(art.correspondances.get(z), "200000");
  assert.equal(mvt.correspondances.get(z), "200000", "affiché sans les zéros de tête, comme en mode local");
});

// ---- Traitement par morceaux (gros fichiers) ----

const decompresser = async blob =>
  new Uint8Array(await new Response(blob.stream().pipeThrough(new DecompressionStream("gzip"))).arrayBuffer());

test("par morceaux : même résultat que le texte entier, sortie compressée en gzip", async () => {
  const p = await A.pseudonymiseur(CLE);
  for (const nom of ["articles.csv", "mouvements-mb51.csv", "receptions-achats.csv"]) {
    const octets = exemple(nom);
    const attendu = await A.pseudonymiserTexte(A.decoder(octets), p);
    const r = await A.pseudonymiserFichier(new File([octets], nom), p);
    const entete = new Uint8Array(await r.fichier.slice(0, 2).arrayBuffer());
    assert.deepEqual([...entete], [0x1f, 0x8b], nom + " : gzip");
    assert.equal(new TextDecoder().decode(await decompresser(r.fichier)), attendu.texte, nom);
    assert.deepEqual(r.colonnes, attendu.colonnes);
    assert.deepEqual([...r.correspondances], [...attendu.correspondances]);
  }
});

test("par morceaux : lignes coupées entre deux morceaux, y compris au milieu d'un « \r\n »", async () => {
  const p = await A.pseudonymiseur(CLE);
  const texte = "Article;Qté\r\n" + Array.from({ length: 3000 }, (_, i) => `ART-${i};${i}`).join("\r\n") + "\r\n";
  // Morceaux de tailles irrégulières : un Blob fait de nombreuses petites parties.
  const parties = [];
  for (let i = 0; i < texte.length; i += 7) parties.push(texte.slice(i, i + 7));
  const r = await A.pseudonymiserFichier(new File(parties, "f.csv"), p);
  const sortie = new TextDecoder().decode(await decompresser(r.fichier));
  assert.equal(sortie, (await A.pseudonymiserTexte(texte, p)).texte);
  assert.equal(r.correspondances.size, 3000);
});

test("par morceaux : passe en Windows-1252 si un accent apparaît loin dans le fichier", async () => {
  const p = await A.pseudonymiseur(CLE);
  const texte = "Article;Désignation\n" + "A1;texte ascii\n".repeat(20000) + "Z9;Pièce détachée\n";
  const octets = Uint8Array.from(texte, c => c.charCodeAt(0)); // Latin-1 = Windows-1252 pour ces caractères
  const r = await A.pseudonymiserFichier(new File([octets], "f.csv"), p);
  assert.ok([...r.correspondances.values()].includes("Pièce détachée"));
  assert.ok(!new TextDecoder().decode(await decompresser(r.fichier)).includes("Pièce"));
});

test("par morceaux : sans colonne sensible, le fichier part tel quel, compressé", async () => {
  const p = await A.pseudonymiseur(CLE);
  const octets = new TextEncoder().encode("Division;Quantité\n1000;5\n".repeat(1000));
  const r = await A.pseudonymiserFichier(new File([octets], "f.csv"), p);
  assert.deepEqual(r.colonnes, []);
  assert.deepEqual(await decompresser(r.fichier), octets);
});
