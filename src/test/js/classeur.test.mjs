// Tests des classeurs Excel lus et écrits dans le navigateur : node --test src/test/js
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { deflateRawSync, crc32 } from "node:zlib";

createRequire(import.meta.url)("../../main/resources/static/classeur.js");
const C = globalThis.koobClasseur;

/** Classeur .xlsx compressé comme Excel l'enregistre (deflate), à partir de ses parties XML. */
function xlsx(parties) {
  const morceaux = [], central = [];
  let position = 0;
  for (const [nom, texte] of Object.entries(parties)) {
    const n = Buffer.from(nom), brut = Buffer.from(texte), d = deflateRawSync(brut);
    const tete = Buffer.alloc(30);
    tete.writeUInt32LE(0x04034b50, 0); tete.writeUInt16LE(20, 4); tete.writeUInt16LE(8, 8);
    tete.writeUInt32LE(crc32(brut), 14); tete.writeUInt32LE(d.length, 18); tete.writeUInt32LE(brut.length, 22);
    tete.writeUInt16LE(n.length, 26);
    morceaux.push(tete, n, d);
    const c = Buffer.alloc(46);
    c.writeUInt32LE(0x02014b50, 0); c.writeUInt16LE(20, 4); c.writeUInt16LE(20, 6); c.writeUInt16LE(8, 10);
    c.writeUInt32LE(crc32(brut), 16); c.writeUInt32LE(d.length, 20); c.writeUInt32LE(brut.length, 24);
    c.writeUInt16LE(n.length, 28); c.writeUInt32LE(position, 42);
    central.push(c, n);
    position += 30 + n.length + d.length;
  }
  const taille = central.reduce((s, b) => s + b.length, 0);
  const fin = Buffer.alloc(22);
  fin.writeUInt32LE(0x06054b50, 0); fin.writeUInt16LE(central.length / 2, 8); fin.writeUInt16LE(central.length / 2, 10);
  fin.writeUInt32LE(taille, 12); fin.writeUInt32LE(position, 16);
  return new Uint8Array(Buffer.concat([...morceaux, ...central, fin]));
}

const NS = `xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"`;

/** Classeur d'Excel : chaînes partagées, styles de date, références de cellules, feuilles nommées. */
function classeurExcel(feuilles, { date1904 = false, styles } = {}) {
  const partagees = [];
  const index = s => { let i = partagees.indexOf(s); if (i < 0) { partagees.push(s); i = partagees.length - 1; } return i; };
  const parties = {
    "xl/workbook.xml": `<?xml version="1.0"?><workbook ${NS}><workbookPr date1904="${date1904 ? 1 : 0}"/><sheets>${feuilles.map((f, i) =>
      `<sheet name="${f.nom}" sheetId="${i + 1}" r:id="rId${i + 1}"/>`).join("")}</sheets></workbook>`,
    "xl/_rels/workbook.xml.rels": `<?xml version="1.0"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${feuilles.map((_, i) =>
      `<Relationship Id="rId${i + 1}" Type="x" Target="${i === 0 ? "/xl/" : ""}worksheets/sheet${i + 1}.xml"/>`).join("")}</Relationships>`,
    "xl/styles.xml": styles ?? `<styleSheet ${NS}><numFmts count="1"><numFmt numFmtId="164" formatCode="dd/mm/yyyy;@"/></numFmts><cellXfs count="3"><xf numFmtId="0"/><xf numFmtId="14"/><xf numFmtId="164"/></cellXfs></styleSheet>`,
  };
  feuilles.forEach((f, i) => {
    const lignes = f.lignes.map((l, r) => `<row r="${r + 1}">${l.map((c, k) => {
      if (c === null || c === undefined) return "";
      const ref = String.fromCharCode(65 + k) + (r + 1);
      if (typeof c === "number") return `<c r="${ref}"><v>${c}</v></c>`;
      if (c.date !== undefined) return `<c r="${ref}" s="${c.style ?? 1}"><v>${c.date}</v></c>`;
      return `<c r="${ref}" t="s"><v>${index(c)}</v></c>`;
    }).join("")}</row>`).join("");
    parties[`xl/worksheets/sheet${i + 1}.xml`] = `<?xml version="1.0"?><worksheet ${NS}><sheetData>${lignes}</sheetData></worksheet>`;
  });
  const echappe = s => s.replace(/&/g, "&amp;").replace(/</g, "&lt;");
  parties["xl/sharedStrings.xml"] = `<?xml version="1.0"?><sst ${NS}>${partagees.map(s => `<si><t>${echappe(s)}</t></si>`).join("")}</sst>`;
  return xlsx(parties);
}

const fichier = (octets, nom = "stock.xlsx") => new File([octets], nom);
const lireCsv = async f => (await f.text()).trim().split("\n").map(l => l.split(";"));

test("un classeur compressé par Excel est lu : chaînes partagées, nombres, dates, cellules sautées", async () => {
  const octets = classeurExcel([{ nom: "Articles", lignes: [
    ["Code article", "Prix", "Date", "Note"],
    ["R&D-1", 3.2000000000000002, { date: 45658 }, "a;b"],
    ["X2", 10, { date: 45689.5, style: 2 }, null],
  ] }]);
  const { feuilles } = await C.lire(octets);
  assert.deepEqual(feuilles.map(f => f.nom), ["Articles"]);
  assert.deepEqual(feuilles[0].lignes, [
    ["Code article", "Prix", "Date", "Note"],
    ["R&D-1", "3,2", "01/01/2025", "a;b"],
    ["X2", "10", "01/02/2025"],
  ]);
  const csv = await (await C.enCsv(fichier(octets), "ARTICLES")).text();
  assert.equal(csv, "Code article;Prix;Date;Note\nR&D-1;3,2;01/01/2025;\"a;b\"\nX2;10;01/02/2025;\n");
});

test("nombres et dates s'écrivent au format du mapping qui relira le CSV (point décimal, motif de date imposé)", async () => {
  const octets = classeurExcel([{ nom: "Mouvements", lignes: [
    ["Code article", "Quantité", "Date"],
    ["A1", 3.2000000000000002, { date: 45658 }],
    ["A2", -1234.5, { date: 45689 }],
  ] }]);
  const sap = C.formatsPour({ formatNombre: "POINT_DECIMAL", formatDate: "dd.MM.yyyy" });
  assert.deepEqual(sap, { decimal: ".", date: "dd.MM.yyyy" });
  assert.equal(await (await C.enCsv(fichier(octets), "MOUVEMENTS", sap)).text(), "Code article;Quantité;Date\nA1;3.2;01.01.2025\nA2;-1234.5;01.02.2025\n");
  assert.deepEqual(C.formatsPour({ formatNombre: "VIRGULE_DECIMALE", formatDate: null }), C.FORMATS_PAR_DEFAUT);
  assert.deepEqual(C.formatsPour(undefined), C.FORMATS_PAR_DEFAUT);
  assert.equal(C.ecrireDate(2025, 3, 7, "yyyyMMdd"), "20250307");
  assert.equal(C.ecrireDate(2025, 3, 7, "M/d/yy HH:mm"), "3/7/25 00:00");
  assert.equal(C.ecrireDate(2025, 3, 7, "yyyy-MM-dd"), "2025-03-07");
});

test("un classeur en base 1904 donne les mêmes dates", async () => {
  const octets = classeurExcel([{ nom: "F", lignes: [["Date"], [{ date: 45658 - 1462 }]] }], { date1904: true });
  assert.equal((await C.lire(octets)).feuilles[0].lignes[1][0], "01/01/2025");
});

test("un CSV passe tel quel ; un fichier qui n'est ni l'un ni l'autre est refusé clairement", async () => {
  const csv = new File(["a;b\n1;2\n"], "x.csv");
  assert.equal(await C.enCsv(csv, "ARTICLES"), csv);
  await assert.rejects(C.lire(new Uint8Array([0x50, 0x4b, 3, 4, 1, 2, 3])), C.ErreurClasseur);
  const abime = classeurExcel([{ nom: "F", lignes: [["a"]] }]);
  abime.fill(0, 40, 80);
  await assert.rejects(C.lire(abime), /abîmé|n'est pas un classeur/);
});

test("une DTD est refusée : aucune entité externe n'est résolue", async () => {
  const octets = xlsx({
    "xl/workbook.xml": `<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><workbook ${NS}><sheets/></workbook>`,
  });
  await assert.rejects(C.lire(octets), /DTD/);
});

test("les en-têtes de mois sont reconnus sous leurs formes courantes", () => {
  for (const [entete, attendu] of [["2025-01", "2025-01"], ["2025/1", "2025-01"], ["01/2025", "2025-01"], ["01/03/2025", "2025-03"],
    ["janv. 2025", "2025-01"], ["Janvier 2025", "2025-01"], ["févr-25", "2025-02"], ["Aug 2024", "2024-08"], ["déc. 24", "2024-12"],
    ["Code article", null], ["Site", null], ["2025-13", null], ["Total", null]]) {
    assert.equal(C.mois(entete), attendu, entete);
  }
});

test("le modèle généré se relit : feuilles, en-têtes et douze derniers mois complets", async () => {
  const modele = C.modele(new Date(2026, 2, 15));
  const { feuilles } = await C.lire(new Uint8Array(await modele.arrayBuffer()));
  assert.deepEqual(feuilles.map(f => f.nom), ["Lisez-moi", "Articles", "Consommations", "Réceptions"]);
  assert.equal(feuilles[1].lignes[0].join(";"), "Code article;Site;Désignation;Unité;Famille;Prix unitaire;Stock actuel;Délai (jours);Stock de sécurité;Taille de lot");
  const mois = feuilles[2].lignes[0].slice(2);
  assert.equal(mois.length, 12);
  assert.equal(mois[0], "2025-03");
  assert.equal(mois[11], "2026-02");
});

/** Modèle rempli comme le ferait un utilisateur : articles sans site, consommations mensuelles. */
function modeleRempli({ receptions } = {}) {
  const mois = ["2025-01", "2025-02", "2025-03"];
  return classeurExcel([
    { nom: "Lisez-moi", lignes: [["Lisez-moi"]] },
    { nom: "Articles", lignes: [
      ["Code article", "Site", "Désignation", "Unité", "Famille", "Prix unitaire", "Stock actuel", "Délai (jours)", "Stock de sécurité", "Taille de lot"],
      ["A1", null, "Vis", "PC", "Visserie", 0.5, 100, 10, null, null],
      ["B2", "LYON", "Écrou", "PC", "Visserie", 0.2, 40, 5, null, null],
    ] },
    { nom: "Consommations", lignes: [
      ["Code article", "Site", ...mois],
      ["A1", null, 30, null, 20],
      ["B2", "LYON", 5, 5.5, 0],
    ] },
    { nom: "Réceptions", lignes: receptions ? [["Code article", "Site", ...mois], ...receptions] : [["Code article", "Site", ...mois]] },
  ]);
}

test("le modèle rempli donne des articles et des mouvements au format du modèle koob", async () => {
  const r = await C.preparerModele(fichier(modeleRempli()));
  const articles = await lireCsv(r.articles);
  assert.equal(articles[1][1], "PRINCIPAL", "un site vide prend le site par défaut");
  assert.equal(articles[2][1], "LYON");
  assert.deepEqual(r.resume, { source: "Consommations", nbMois: 3, receptionsSaisies: false });
  assert.deepEqual(await lireCsv(r.mouvements), [
    ["Code article", "Site", "Magasin", "Date", "Type", "Quantité"],
    ["A1", "PRINCIPAL", "MAG", "01/01/2025", "RECEPTION", "30"],
    ["A1", "PRINCIPAL", "MAG", "01/01/2025", "CONSOMMATION", "-30"],
    ["A1", "PRINCIPAL", "MAG", "31/03/2025", "RECEPTION", "20"],
    ["A1", "PRINCIPAL", "MAG", "31/03/2025", "CONSOMMATION", "-20"],
    ["B2", "LYON", "MAG", "01/01/2025", "RECEPTION", "5"],
    ["B2", "LYON", "MAG", "01/01/2025", "CONSOMMATION", "-5"],
    ["B2", "LYON", "MAG", "01/02/2025", "RECEPTION", "5,5"],
    ["B2", "LYON", "MAG", "01/02/2025", "CONSOMMATION", "-5,5"],
  ]);
});

test("les réceptions saisies remplacent l'hypothèse du stock stable", async () => {
  const r = await C.preparerModele(fichier(modeleRempli({ receptions: [["A1", null, 50, null, null]] })));
  const lignes = await lireCsv(r.mouvements);
  assert.equal(r.resume.receptionsSaisies, true);
  assert.deepEqual(lignes.filter(l => l[4] === "RECEPTION"), [["A1", "PRINCIPAL", "MAG", "01/01/2025", "RECEPTION", "50"]]);
  assert.equal(lignes.filter(l => l[4] === "CONSOMMATION").length, 4);
});

test("une quantité illisible ou un modèle vide est signalé, ligne et mois à l'appui", async () => {
  const faux = classeurExcel([
    { nom: "Articles", lignes: [["Code article", "Prix unitaire"], ["A1", 1]] },
    { nom: "Consommations", lignes: [["Code article", "2025-01"], ["A1", "beaucoup"]] },
  ]);
  await assert.rejects(C.preparerModele(fichier(faux)), /Feuille Consommations, ligne 2 \(mois 2025-01\) : « beaucoup »/);
  const vide = classeurExcel([{ nom: "Articles", lignes: [["Code article"]] }]);
  await assert.rejects(C.preparerModele(fichier(vide)), /Articles/);
  const sansMois = classeurExcel([
    { nom: "Articles", lignes: [["Code article", "Prix unitaire"], ["A1", 1]] },
    { nom: "Consommations", lignes: [["Code article", "Total"], ["A1", 3]] },
  ]);
  await assert.rejects(C.preparerModele(fichier(sansMois)), /Aucune colonne de mois/);
});

test("dans l'assistant, la feuille des mouvements d'un classeur est celle qui porte ce nom", async () => {
  const octets = classeurExcel([
    { nom: "Articles", lignes: [["Code", "Prix"], ["A1", 1]] },
    { nom: "Mouvements", lignes: [["Code", "Date", "Qté"], ["A1", { date: 45658 }, -3]] },
  ]);
  const csv = await (await C.enCsv(fichier(octets, "erp.xlsx"), "MOUVEMENTS")).text();
  assert.equal(csv, "Code;Date;Qté\nA1;01/01/2025;-3\n");
  assert.equal(await (await C.enCsv(fichier(octets), "ARTICLES")).text(), "Code;Prix\nA1;1\n");
});
