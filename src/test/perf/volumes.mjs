// Tenue sur gros volumes : génère une extraction SAP de taille réelle (par défaut 1 million de mouvements sur deux
// ans, 10 000 références sur deux divisions, 60 000 réceptions), l'importe dans une instance neuve de koob puis
// chronomètre les appels de chaque écran et l'ouverture des pages principales dans Chromium.
//
//   mvn -B package -DskipTests
//   node src/test/perf/volumes.mjs                  # 1 000 000 mouvements
//   KOOB_MOUVEMENTS=200000 node src/test/perf/volumes.mjs
//
// Variables : KOOB_JAR, KOOB_PORT (8191 par défaut), KOOB_MOUVEMENTS, KOOB_ARTICLES, KOOB_XMX (mémoire de la JVM,
// 2g par défaut : celle d'un poste ordinaire), KOOB_JFR (fichier où enregistrer un profil Java Flight Recorder). Le jeu est tiré d'un générateur à graine fixe : deux exécutions
// mesurent les mêmes données. Rien n'est écrit hors d'un dossier temporaire, effacé à la fin.

import { spawn } from "node:child_process";
import { createWriteStream, mkdtempSync, readdirSync, readFileSync, rmSync, statSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const RACINE = new URL("../../../", import.meta.url).pathname;
const PORT = process.env.KOOB_PORT || "8191";
const BASE = `http://127.0.0.1:${PORT}`;
const NB_MOUVEMENTS = Number(process.env.KOOB_MOUVEMENTS || 1_000_000);
const NB_ARTICLES = Number(process.env.KOOB_ARTICLES || 10_000);
const SITES = ["1000", "2000"];
const XMX = process.env.KOOB_XMX || "2g";

// ---- Générateur à graine fixe (mulberry32)
let graine = 20251231;
function hasard() {
  graine = (graine + 0x6D2B79F5) | 0;
  let t = Math.imul(graine ^ (graine >>> 15), 1 | graine);
  t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
  return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
}
const entier = (min, max) => min + Math.floor(hasard() * (max - min + 1));
const FAMILLES = ["EMBALLAGE", "VISSERIE", "ELECTRIQUE", "MATIERE", "MECANIQUE", "HYDRAULIQUE", "CONSOMMABLE"];
const FOURNISSEURS = Array.from({ length: 80 }, (_, i) => [String(300100 + i), `Fournisseur ${i + 1}`]);
const nombre = (v, decimales = 3) => v.toFixed(decimales).replace(".", ",");
const jourSap = d => `${String(d.getUTCDate()).padStart(2, "0")}.${String(d.getUTCMonth() + 1).padStart(2, "0")}.${d.getUTCFullYear()}`;
const DEBUT = Date.UTC(2024, 0, 1), JOURS = 731;

function ecrire(fichier, lignes, encodage = "utf8") {
  return new Promise((ok, ko) => {
    const flux = createWriteStream(fichier, { encoding: encodage });
    flux.on("error", ko);
    flux.on("finish", ok);
    let tampon = [];
    for (const l of lignes) {
      tampon.push(l);
      if (tampon.length === 5000) { flux.write(tampon.join("\n") + "\n"); tampon = []; }
    }
    flux.end(tampon.join("\n") + "\n");
  });
}

/** Articles de poids décroissant (loi de Pareto) : les mouvements se concentrent sur une partie d'entre eux. */
function articles() {
  const liste = [];
  for (let i = 0; i < NB_ARTICLES; i++) {
    const prix = Math.round(Math.exp(hasard() * 7) * 100) / 100;
    const famille = FAMILLES[i % FAMILLES.length];
    const fournisseur = FOURNISSEURS[entier(0, FOURNISSEURS.length - 1)];
    for (const site of SITES) {
      if (site !== SITES[0] && hasard() < 0.4) continue;
      liste.push({ code: String(500000 + i), site, prix, famille, fournisseur, poids: 1 / Math.pow(i + 1, 0.8),
        delai: entier(3, 45), lot: entier(1, 20) * 10, palette: entier(5, 50) * 10 });
    }
  }
  return liste;
}

function* lignesArticles(liste) {
  yield "Article;Désignation article;Division;Unité de qté base;Groupe de marchandises;Prix standard;Unité de prix;"
    + "Stock utilisable;Délai de livraison prévu;Stock de sécurité;Taille de lot fixe;Qté par palette;Volume unitaire";
  for (const a of liste) {
    yield [a.code, `Article ${a.code} ${a.famille.toLowerCase()}`, a.site, "PC", a.famille, nombre(a.prix, 2), "1",
      nombre(entier(0, 500)), a.delai, nombre(entier(0, 50)), nombre(a.lot), a.palette, entier(1, 50)].join(";");
  }
}

function* lignesMouvements(liste) {
  yield "Article;Division;Magasin;Type de mouvement;Date comptable;Quantité;Unité de qté base";
  const total = liste.reduce((t, a) => t + a.poids, 0);
  let restant = NB_MOUVEMENTS;
  for (let k = 0; k < liste.length && restant > 0; k++) {
    const a = liste[k];
    const n = Math.min(restant, k === liste.length - 1 ? restant : Math.max(2, Math.round(NB_MOUVEMENTS * a.poids / total)));
    restant -= n;
    const saison = hasard() < 0.3;
    for (let j = 0; j < n; j++) {
      const jour = entier(0, JOURS - 1);
      const d = new Date(DEBUT + jour * 86_400_000);
      if (d.getUTCDay() === 0 || d.getUTCDay() === 6) d.setUTCDate(d.getUTCDate() + 2);
      const entree = j % 6 === 0;
      const facteur = saison ? 1 + 0.6 * Math.sin((d.getUTCMonth() / 12) * 2 * Math.PI) : 1;
      const q = entree ? a.lot * entier(1, 4) : Math.max(1, Math.round(entier(1, 30) * facteur));
      yield [a.code.padStart(18, "0"), a.site, "MAG1", entree ? "101" : (j % 5 === 0 ? "601" : "261"), jourSap(d),
        nombre(q) + (entree ? "" : "-"), "PC"].join(";");
    }
  }
}

function* lignesReceptions(liste, nombreReceptions) {
  yield "Document d'achat;Poste;Fournisseur;Nom du fournisseur;Article;Division;Date du document;Date de livraison;"
    + "Date comptable;Quantité reçue";
  for (let i = 0; i < nombreReceptions; i++) {
    const a = liste[Math.floor(Math.pow(hasard(), 2.5) * liste.length)];
    const doc = DEBUT + entier(0, JOURS - 60) * 86_400_000;
    const prevue = doc + a.delai * 86_400_000;
    const recue = prevue + Math.round((hasard() - 0.3) * a.delai * 0.6) * 86_400_000;
    yield [4500000000 + i, 10, a.fournisseur[0], a.fournisseur[1], a.code.padStart(18, "0"), a.site,
      jourSap(new Date(doc)), jourSap(new Date(prevue)), jourSap(new Date(recue)), nombre(a.lot)].join(";");
  }
}

// ---- Instance de koob
function jar() {
  if (process.env.KOOB_JAR) return process.env.KOOB_JAR;
  const nom = readdirSync(join(RACINE, "target")).find(f => /^koob-.*\.jar$/.test(f) && !f.endsWith("-plain.jar"));
  if (!nom) throw new Error("Jar introuvable : lancer d'abord « mvn -B package -DskipTests »");
  return join(RACINE, "target", nom);
}

/** Mémoire résidente maximale du processus Java depuis son lancement (Linux), en Mo. */
function memoireMax(pid) {
  try {
    const ligne = readFileSync(`/proc/${pid}/status`, "utf8").split("\n").find(l => l.startsWith("VmHWM"));
    return Math.round(Number(ligne.replace(/\D/g, "")) / 1024);
  } catch (_) { return null; }
}

const mesures = [];
async function chrono(libelle, appel) {
  const t = performance.now();
  const reponse = await appel();
  const texte = await reponse.text();
  const duree = performance.now() - t;
  if (!reponse.ok) throw new Error(`${libelle} : HTTP ${reponse.status} ${texte.slice(0, 300)}`);
  mesures.push({ etape: libelle, secondes: (duree / 1000).toFixed(2), reponse: `${(texte.length / 1e6).toFixed(1)} Mo` });
  console.log(`  ${libelle.padEnd(46)} ${(duree / 1000).toFixed(2).padStart(7)} s`);
  return texte;
}
const poster = (url, corps) => fetch(BASE + url, { method: "POST", headers: { "Content-Type": "application/json" },
  body: JSON.stringify(corps) });

async function main() {
  const dossier = mkdtempSync(join(tmpdir(), "koob-volumes-"));
  let serveur;
  try {
    console.log(`Génération : ${NB_MOUVEMENTS.toLocaleString("fr-FR")} mouvements, ${NB_ARTICLES.toLocaleString("fr-FR")} références…`);
    const liste = articles();
    const fa = join(dossier, "articles.csv"), fm = join(dossier, "mouvements.csv"), fr = join(dossier, "receptions.csv");
    await ecrire(fa, lignesArticles(liste));
    await ecrire(fm, lignesMouvements(liste), "latin1");
    await ecrire(fr, lignesReceptions(liste, Math.round(NB_MOUVEMENTS * 0.06)));
    // Seconde extraction, arrêtée un mois plus tôt : de quoi mesurer la comparaison entre deux imports.
    const fm2 = join(dossier, "mouvements-novembre.csv");
    await ecrire(fm2, readFileSync(fm, "latin1").split("\n").filter(l => l && !l.includes(".12.2025;")), "latin1");
    console.log(`  ${liste.length} articles-sites, mouvements ${(statSync(fm).size / 1e6).toFixed(0)} Mo`);

    const jfr = process.env.KOOB_JFR ? [`-XX:StartFlightRecording=filename=${process.env.KOOB_JFR},settings=profile`] : [];
    serveur = spawn("java", [`-Xmx${XMX}`, ...jfr, `-Duser.home=${dossier}`, "-jar", jar(), `--server.port=${PORT}`],
      { stdio: ["ignore", "pipe", "pipe"] });
    let journal = "";
    serveur.stdout.on("data", d => { journal += d; });
    serveur.stderr.on("data", d => { journal += d; });
    for (let i = 0; ; i++) {
      if (serveur.exitCode !== null || i > 120) throw new Error("Démarrage impossible\n" + journal.slice(-3000));
      try { if ((await fetch(BASE + "/api/hebergement")).ok) break; } catch (_) { /* pas encore prête */ }
      await new Promise(r => setTimeout(r, 500));
    }

    console.log(`Mesures (JVM -Xmx${XMX}) :`);
    const formulaire = (mouvements = fm) => {
      const f = new FormData();
      f.append("articles", new Blob([readFileSync(fa)]), "articles.csv");
      f.append("mouvements", new Blob([readFileSync(mouvements)]), "mouvements-mb51.csv");
      return f;
    };
    await chrono("Import articles + mouvements (jusqu'à novembre)", () => fetch(BASE + "/api/imports?mapping=sap-mb51", { method: "POST", body: formulaire(fm2) }));
    await chrono("Import articles + mouvements (complet)", () => fetch(BASE + "/api/imports?mapping=sap-mb51", { method: "POST", body: formulaire() }));
    const reception = new FormData();
    reception.append("fichier", new Blob([readFileSync(fr)]), "receptions.csv");
    await chrono("Import des réceptions", () => fetch(BASE + "/api/receptions", { method: "POST", body: reception }));
    const parametres = JSON.parse(await chrono("Paramètres de l'analyse", () => fetch(BASE + "/api/analyse/parametres")));
    await chrono("Analyse (tableau de bord)", () => poster("/api/analyse", parametres));
    await chrono("Analyse, mêmes paramètres (réutilisée)", () => poster("/api/analyse", parametres));
    await chrono("Analyse, autres paramètres (« Et si… ? »)", () => poster("/api/analyse", { ...parametres, tauxPossession: 0.25 }));
    await chrono("Qualité des données", () => fetch(BASE + "/api/qualite"));
    await chrono("Cube : famille × mois", () => poster("/api/cube", { dimensions: ["FAMILLE", "MOIS"], sousTotaux: true, parametres }));
    await chrono("Cube : article × site (ABC)", () => poster("/api/cube", { dimensions: ["ARTICLE", "SITE", "CLASSE_ABC"], parametres }));
    await chrono("Cube : détail des mouvements", () => poster("/api/cube/mouvements", { dimensions: ["FAMILLE"], parametres }));
    await chrono("Console SQL", () => poster("/api/sql", { sql: "select type, count(*), sum(quantite) from mouvements group by type" }));
    await chrono("Proposition de commandes", () => poster("/api/commandes/proposition", { parametres }));
    await chrono("Fiabilité fournisseurs", () => poster("/api/fournisseurs/fiabilite", parametres));
    await chrono("Prévision", () => poster("/api/prevision", parametres));
    await chrono("Arbitrage service / stock", () => poster("/api/analyse/arbitrage", parametres));
    await chrono("Diagnostic réseau", () => poster("/api/reseau/diagnostic", parametres));
    await chrono("Évolution entre deux imports", () => fetch(BASE + "/api/historique/evolution"));

    const { chromium } = require("playwright");
    const navigateur = await chromium.launch();
    try {
      const contexte = await navigateur.newContext({ viewport: { width: 1400, height: 900 } });
      await contexte.addInitScript(() => localStorage.setItem("koob.profil", "tout"));
      const onglet = await contexte.newPage();
      for (const page of ["/", "/donnees.html#cube", "/pilotage.html#manager", "/commandes.html", "/revue.html"]) {
        const t = performance.now();
        await onglet.goto(BASE + page, { waitUntil: "networkidle", timeout: 300_000 });
        const duree = (performance.now() - t) / 1000;
        mesures.push({ etape: "Page " + page, secondes: duree.toFixed(2), reponse: "" });
        console.log(`  ${("Page " + page).padEnd(46)} ${duree.toFixed(2).padStart(7)} s`);
      }
    } finally {
      await navigateur.close();
    }
    console.log(`Mémoire résidente maximale de la JVM : ${memoireMax(serveur.pid) ?? "?"} Mo`);
    console.table(mesures);
  } finally {
    if (serveur && serveur.exitCode === null) {
      const fin = new Promise(r => serveur.once("exit", r));
      serveur.kill();   // arrêt propre : le profil JFR éventuel est écrit à la sortie
      await fin;
    }
    rmSync(dossier, { recursive: true, force: true });
  }
}

main().catch(e => { console.error(e); process.exitCode = 1; });
