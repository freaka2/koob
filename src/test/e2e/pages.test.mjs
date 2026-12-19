// Tests de bout en bout dans un vrai navigateur (Chromium, via Playwright) : l'application est lancée en mode
// poste local, l'exemple fourni est chargé, puis chaque page est ouverte. Une page échoue si elle lève une erreur
// JavaScript, écrit une erreur dans la console, reçoit une erreur serveur (5xx) de l'API ou reste vide.
//
//   mvn -B package -DskipTests
//   node --test 'src/test/e2e/*.test.mjs'
//
// Variables : KOOB_JAR (chemin du jar, sinon target/koob-*.jar), KOOB_PORT (8181 par défaut), KOOB_APPLICATION
// (exécutable d'une application construite par installateur/construire.sh : les mêmes tests sur son Java embarqué ;
// ses données vont alors dans ~/.koob, le lanceur ne prenant pas d'option Java).

import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { mkdtempSync, readdirSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { pathToFileURL } from "node:url";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const { chromium } = require("playwright");

const RACINE = new URL("../../../", import.meta.url).pathname;
const PORT = process.env.KOOB_PORT || "8181";
const BASE = `http://127.0.0.1:${PORT}`;
const PAGES = readdirSync(join(RACINE, "src/main/resources/static")).filter(f => f.endsWith(".html")).sort();

let serveur, navigateur, dossier;

function jar() {
  if (process.env.KOOB_JAR) return process.env.KOOB_JAR;
  const nom = readdirSync(join(RACINE, "target")).find(f => /^koob-.*\.jar$/.test(f) && !f.endsWith("-plain.jar"));
  if (!nom) throw new Error("Jar introuvable : lancer d'abord « mvn -B package -DskipTests »");
  return join(RACINE, "target", nom);
}

async function attendreServeur() {
  for (let i = 0; i < 120; i++) {
    if (serveur.exitCode !== null) throw new Error("L'application s'est arrêtée au démarrage");
    try { if ((await fetch(BASE + "/api/hebergement")).ok) return; } catch (_) { /* pas encore prête */ }
    await new Promise(r => setTimeout(r, 500));
  }
  throw new Error("L'application n'a pas démarré en 60 s");
}

before(async () => {
  dossier = mkdtempSync(join(tmpdir(), "koob-e2e-"));
  // Dossier personnel temporaire : la base et les réglages du test ne touchent pas ceux de l'utilisateur.
  serveur = process.env.KOOB_APPLICATION
    ? spawn(process.env.KOOB_APPLICATION, [`--server.port=${PORT}`],
      { stdio: ["ignore", "pipe", "pipe"], env: { ...process.env, JDK_JAVA_OPTIONS: `-Duser.home=${dossier}` } })
    : spawn("java", [`-Duser.home=${dossier}`, "-jar", jar(), `--server.port=${PORT}`],
      { stdio: ["ignore", "pipe", "pipe"] });
  let journal = "";
  serveur.stdout.on("data", d => { journal += d; });
  serveur.stderr.on("data", d => { journal += d; });
  try {
    await attendreServeur();
  } catch (e) {
    throw new Error(e.message + "\n" + journal.slice(-4000));
  }
  const r = await fetch(BASE + "/api/imports/exemple", { method: "POST" });
  assert.equal(r.status, 200, "chargement de l'exemple : " + await r.text());
  navigateur = await chromium.launch();
});

after(async () => {
  await navigateur?.close();
  serveur?.kill();
  if (dossier) rmSync(dossier, { recursive: true, force: true });
});

for (const page of PAGES) {
  test(`${page} s'affiche sans erreur`, async () => {
    const contexte = await navigateur.newContext();
    const onglet = await contexte.newPage();
    const erreurs = [];
    onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
    onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
    onglet.on("response", r => {
      if (r.status() >= 500) erreurs.push(`HTTP ${r.status()} : ${r.request().method()} ${r.url()}`);
    });
    try {
      const reponse = await onglet.goto(`${BASE}/${page}`, { waitUntil: "networkidle" });
      assert.equal(reponse.status(), 200);
      const texte = (await onglet.locator("body").innerText()).trim();
      assert.ok(texte.length > 50, "page vide");
      // Un élément masqué (attribut hidden) ne doit pas réapparaître à cause d'une règle display de la page.
      const visibles = await onglet.evaluate(() => [...document.querySelectorAll("[hidden]")]
        .filter(e => getComputedStyle(e).display !== "none").map(e => e.tagName.toLowerCase() + (e.id ? "#" + e.id : "")));
      assert.deepEqual(visibles, [], "éléments masqués pourtant affichés");
      assert.deepEqual(erreurs, []);
    } finally {
      await contexte.close();
    }
  });
}

test("le tableau de bord affiche l'analyse de l'exemple", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/", { waitUntil: "networkidle" });
    const texte = await onglet.locator("body").innerText();
    assert.match(texte, /€/, "aucun montant affiché");
  } finally {
    await contexte.close();
  }
});

test("les jours fériés et les fermetures se règlent dans les paramètres", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/", { waitUntil: "networkidle" });
    const avant = await onglet.evaluate("resultat.synthese.joursOuvres");
    await onglet.click("#btnParametres");
    assert.equal(await onglet.locator("#pPays").inputValue(), "FR");
    await onglet.click("#btnFermeture");
    const du = await onglet.evaluate("resultat.synthese.du");
    const lundi = new Date(du + "T12:00:00Z");
    lundi.setUTCDate(lundi.getUTCDate() + ((8 - lundi.getUTCDay()) % 7 || 7) + 7);   // un lundi de la période
    const vendredi = new Date(lundi); vendredi.setUTCDate(lundi.getUTCDate() + 4);
    await onglet.fill('[data-fermeture="du"]', lundi.toISOString().slice(0, 10));
    await onglet.fill('[data-fermeture="au"]', vendredi.toISOString().slice(0, 10));
    await onglet.fill('[data-fermeture="libelle"]', "Inventaire");
    await onglet.click("#btnRecalculer");
    await onglet.waitForFunction(n => resultat.synthese.joursOuvres !== n, avant);
    const apres = await onglet.evaluate("resultat.synthese.joursOuvres");
    assert.ok(apres <= avant - 4 && apres >= avant - 5, `${avant} → ${apres}`);
    assert.equal(await onglet.evaluate("resultat.parametres.calendrier.fermetures[0].libelle"), "Inventaire");
    await onglet.evaluate(() => localStorage.clear());
  } finally {
    await contexte.close();
  }
});

test("la matrice croise l'ABC des mouvements avec des tranches de prix réglées au curseur", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/", { waitUntil: "networkidle" });
    await onglet.click("#btnParametres");
    await onglet.selectOption("#pCritere", "NB_SORTIES");
    await onglet.selectOption("#pCritereXyz", "PRIX_UNITAIRE");
    assert.equal(await onglet.locator('[data-xyz-borne="0"]').inputValue(), "5");
    await onglet.locator('[data-curseur="xyz"]').first().fill("400");   // échelle logarithmique : 10 €
    assert.equal(await onglet.locator('[data-xyz-borne="0"]').inputValue(), "10");
    await onglet.locator('[data-curseur="abc"]').first().fill("70");
    assert.equal(await onglet.locator('[data-abc-borne="0"]').inputValue(), "70");
    await onglet.click("#btnRecalculer");
    await onglet.waitForFunction(() => resultat.parametres.critereXyz === "PRIX_UNITAIRE");
    assert.match(await onglet.locator("#axesMatrice").innerText(), /nombre de mouvements[\s\S]*X ≤ 10,00 €/);
    assert.equal(await onglet.evaluate("resultat.parametres.classesAbc[0].borne"), 70);
    await onglet.evaluate(() => localStorage.clear());
  } finally {
    await contexte.close();
  }
});

test("la note de qualité de l'exemple s'affiche et s'exporte", async () => {
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/qualite.html", { waitUntil: "networkidle" });
    assert.match(await onglet.locator("#note").innerText(), /\d+ %[\s\S]*Données fiables/);
    assert.ok(await onglet.locator(".controle").count() > 0, "aucun contrôle affiché");
    const [telechargement] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#exporter")]);
    assert.equal(telechargement.suggestedFilename(), "koob-qualite-donnees.csv");
    // Rappel en tête du tableau de bord, qui renvoie à la note.
    await onglet.goto(BASE + "/", { waitUntil: "networkidle" });
    await onglet.locator("#bandeauQualite").waitFor();
    assert.equal(await onglet.locator("#bandeauQualite").getAttribute("href"), "/qualite.html");
  } finally {
    await contexte.close();
  }
});

test("le cube répond à une question toute prête et se recompose axe par axe", async () => {
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/donnees.html#cube", { waitUntil: "networkidle" });
    await onglet.click("#questions >> text=Consommation par site et magasin");
    await onglet.waitForFunction(() => /^Site\s+Magasin/.test(document.querySelector("#resultat thead")?.innerText || "")
      && document.querySelector("#resultat tbody tr.general"));
    assert.match(await onglet.locator("#resultat thead").innerText(), /Site\s+Magasin\s+Quantité sortie/);
    assert.match(await onglet.locator("#resultat tbody tr.total").first().innerText(), /^Total \S+/);
    assert.match(await onglet.locator("#resume").innerText(), /ligne\(s\) · [\d\s\u202f]+ mouvements · [\d\s\u202f]+ € sortis/);
    assert.match(await onglet.locator("#ordreAxes").innerText(), /Site › Magasin/);
    // Axe article seul, sans sous-totaux : chaque ligne montre la désignation à côté du code.
    await onglet.click('#axes [data-axe="SITE"]');
    await onglet.click('#axes [data-axe="MAGASIN"]');
    await onglet.click('#axes [data-axe="ARTICLE"]');
    await onglet.uncheck("#sousTotaux");
    await onglet.waitForFunction(() => document.querySelector("#resultat thead th")?.textContent === "Article");
    assert.match(await onglet.locator("#resultat tbody tr").first().innerText(), /^\S+ · \S/);
    const [telechargement] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#exporterCube")]);
    assert.equal(telechargement.suggestedFilename(), "koob-cube.csv");
  } finally {
    await contexte.close();
  }
});

test("le cube comprend une question en français", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/donnees.html#cube", { waitUntil: "networkidle" });
    await onglet.fill("#question", "consommation par famille et par mois");
    await onglet.click("#formComprendre button");
    await onglet.waitForFunction(() => /Famille › Mois/.test(document.querySelector("#ordreAxes")?.innerText || ""));
    assert.match(await onglet.locator("#compris").innerText(), /Compris :.*Famille/);
    await onglet.fill("#question", "bonjour");
    await onglet.click("#formComprendre button");
    await onglet.waitForFunction(() => /pas compris/.test(document.querySelector("#compris")?.innerText || ""));
  } finally {
    await contexte.close();
  }
});

test("la console SQL exécute une requête de lecture et refuse le reste", async () => {
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/donnees.html", { waitUntil: "networkidle" });
    await onglet.click("#sql summary");
    await onglet.click("#exemplesSql button >> nth=0");
    await onglet.waitForFunction(() => document.querySelectorAll("#resultatSql tbody tr").length > 0);
    assert.match(await onglet.locator("#bilanSql").innerText(), /ligne\(s\)/);
    const [telechargement] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#exporterSql")]);
    assert.equal(telechargement.suggestedFilename(), "koob-requete.csv");
    await onglet.fill("#requeteSql", "SELECT * FROM read_csv('/etc/passwd')");
    await onglet.click("#executerSql");
    await onglet.waitForFunction(() => /interdites/.test(document.querySelector("#bilanSql")?.innerText || ""));
    await onglet.fill("#requeteSql", "DELETE FROM articles");
    await onglet.click("#executerSql");
    await onglet.waitForFunction(() => /lecture/.test(document.querySelector("#bilanSql")?.innerText || ""));
  } finally {
    await contexte.close();
  }
});

test("le cube détaille une ligne, filtre, croise, compare et se partage par un lien", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const resume = () => onglet.locator("#resume").innerText();
  try {
    await onglet.goto(BASE + "/donnees.html#cube", { waitUntil: "networkidle" });
    await onglet.click("#questions >> text=Familles qui consomment le plus");
    await onglet.waitForFunction(() => /^Famille[\s\S]*▼/.test(document.querySelector("#resultat thead")?.innerText || ""));
    // Détail : les mouvements qui composent la première ligne.
    const famille = (await onglet.locator("#resultat tbody tr").first().locator("td span").first().innerText()).trim();
    await onglet.locator("#resultat tbody tr").first().click();
    await onglet.waitForFunction(() => /\d+ mouvement/.test(document.querySelector("#detailMeta")?.innerText || ""));
    assert.match(await onglet.locator("#detailTitre").innerText(), new RegExp("Famille " + famille));
    assert.ok(await onglet.locator("#detailCorps tbody tr").count() > 0);
    await onglet.click("#fermerDetail");
    // Filtre : exclure cette famille.
    await onglet.locator("#resultat tbody tr").first().hover();
    await onglet.locator("#resultat tbody tr").first().locator("[data-exclure]").click();
    await onglet.waitForFunction(f => document.querySelector("#filtres")?.innerText.includes("≠ " + f), famille);
    await onglet.waitForFunction(f => !document.querySelector("#resultat tbody").innerText.includes(f + "\t"), famille);
    // Lien partagé : rouvre la même vue, filtre compris.
    await onglet.click("#copierLien");
    const autre = await contexte.newPage();
    await autre.goto(onglet.url(), { waitUntil: "networkidle" });
    await autre.waitForFunction(f => document.querySelector("#filtres")?.innerText.includes("≠ " + f), famille);
    await autre.close();
    // Tableau croisé : familles en lignes, mois en colonnes.
    await onglet.click("#questions >> text=Consommation par famille et par mois");
    await onglet.waitForFunction(() => /colonne\(s\)/.test(document.querySelector("#resume")?.innerText || ""));
    assert.match(await onglet.locator("#resultat thead").innerText(), /Famille\s+janv\. \d{4}[\s\S]*Total/);
    // Comparaison de deux périodes.
    await onglet.click("#questions >> text=Ce trimestre contre le précédent");
    await onglet.waitForFunction(() => /comparée à/.test(document.querySelector("#resume")?.innerText || ""));
    assert.match(await onglet.locator("#resultat thead").innerText(), /Période\s+Comparée\s+Écart\b.*\s+Évolution/);
    // Axe issu de l'analyse.
    await onglet.click("#questions >> text=Consommation par segment de la matrice");
    await onglet.waitForFunction(() => /^Segment/.test(document.querySelector("#resultat thead")?.innerText || ""));
    assert.match(await resume(), /\d+ ligne\(s\)/);
  } finally {
    await contexte.close();
  }
});

test("la proposition de commandes se corrige et s'exporte au format du mapping", async () => {
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/commandes.html", { waitUntil: "networkidle" });
    await onglet.locator("table.lignes tr[data-cle]").first().waitFor();
    assert.match(await onglet.locator(".kpis").innerText(), /Lignes à commander[\s\S]*Urgentes[\s\S]*Valeur à commander/);
    assert.match(await onglet.locator("#contenu").innerText(), /commandes d'achat ouvertes chargées sont comptées/);
    // Retirer la première ligne et corriger la deuxième
    const lignes = onglet.locator("table.lignes tr[data-cle]");
    const avant = await lignes.count();
    const retiree = await lignes.nth(0).getAttribute("data-cle");
    await lignes.nth(0).locator(".garder").uncheck();
    await onglet.locator(`tr[data-cle="${retiree}"].retiree`).waitFor();
    const corrigee = await lignes.nth(1).getAttribute("data-cle");
    await lignes.nth(1).locator(".quantite").fill("7");
    await lignes.nth(1).locator(".quantite").dispatchEvent("change");
    await onglet.locator(`tr[data-cle="${corrigee}"].modifiee`).waitFor();
    assert.match(await onglet.locator(".kpis").innerText(), new RegExp(`Lignes à commander\\s*${avant - 1}\\b`));
    await onglet.selectOption("#mapping", "sap-mb51");
    const [telechargement] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#exporter")]);
    assert.match(telechargement.suggestedFilename(), /^koob-commandes-\d{4}-\d{2}-\d{2}-sap-mb51\.csv$/);
    const csv = (await import("node:fs")).readFileSync(await telechargement.path(), "utf8").replace(/^\uFEFF/, "").split("\r\n");
    assert.match(csv[0], /^Article;Division;Fournisseur;Quantité;/);
    assert.equal(csv.filter(l => l).length - 1, avant - 1);
    assert.ok(!csv.some(l => l.startsWith(retiree.split("|")[0] + ";" + retiree.split("|")[1] + ";")), "ligne retirée exportée");
    assert.ok(csv.some(l => l.startsWith(corrigee.split("|").join(";") + ";") && l.split(";")[3] === "7"), "quantité corrigée absente");
  } finally {
    await contexte.close();
  }
});

test("l'arbitrage service / stock chiffre un taux cible et le reporte sur le tableau de bord", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/decisions.html", { waitUntil: "networkidle" });
    await onglet.locator("#arbitrage svg polyline").first().waitFor();
    assert.equal(await onglet.locator("#arbitrage svg polyline").count(), 3);
    assert.match(await onglet.locator("#arbitrage tfoot").innerText(), /\+0 €/);
    await onglet.selectOption('#arbitrage select[data-classe="A"]', "0.99");
    await onglet.waitForFunction(() => /\+\d/.test(document.querySelector("#arbitrage tfoot")?.innerText.replace(/\+0 €/g, "") || ""));
    await Promise.all([onglet.waitForURL(BASE + "/"), onglet.click("#btnEssayerTaux")]);
    const p = await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.parametres")));
    assert.equal(p.politiques.AX.tauxService, 0.99);
    assert.equal(p.politiques.AZ.tauxService, 0.99);
    assert.notEqual(p.politiques.BX.tauxService, 0.99);
  } finally {
    await contexte.close();
  }
});

test("la fiche article s'ouvre par lien, avec ses sorties par mois et ses derniers mouvements", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    const { articles } = await (await fetch(BASE + "/api/analyse")).json();
    const a = articles[0];
    await onglet.goto(`${BASE}/#article=${encodeURIComponent(a.code + "@" + a.site)}`, { waitUntil: "networkidle" });
    await onglet.waitForSelector("#tiroirArticle.ouvert");
    assert.match(await onglet.locator("#tiroirArticle h3").innerText(), new RegExp("^" + a.code));
    await onglet.waitForFunction(() => document.querySelectorAll("#mvtsArticle tbody tr").length > 0);
    assert.match(await onglet.locator("#tiroirArticle a[href*='donnees.html#cube=']").getAttribute("href"), /ARTICLE/);
  } finally {
    await contexte.close();
  }
});

test("la démo se remet à zéro depuis le menu des profils", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/decisions.html", { waitUntil: "networkidle" });
    await onglet.evaluate(() => { localStorage.setItem("koob.parametres", "{}"); localStorage.setItem("koob.acces", "garde");
      localStorage.setItem("koob.prospects", "[]"); localStorage.setItem("koob.portefeuille", "[]"); localStorage.setItem("koob.audit5s", "{}"); });
    const scenario = await (await fetch(BASE + "/api/scenarios", { method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ libelle: "À effacer" }) })).json();
    assert.ok(scenario.id, "scénario non créé");
    const action = await (await fetch(BASE + "/api/actions", { method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ titre: "Action à effacer" }) })).json();
    assert.ok(action.id, "action non créée");
    onglet.once("dialog", d => d.accept());
    await onglet.click(".profil-bouton");
    await Promise.all([onglet.waitForURL(BASE + "/"), onglet.click("[data-reinitialiser]")]);
    assert.deepEqual(await (await fetch(BASE + "/api/scenarios")).json(), []);
    // Le plan d'actions revient à celui de l'exemple : cinq actions et les deux contre-mesures de la fiche A3.
    const actions = await (await fetch(BASE + "/api/actions")).json();
    assert.equal(actions.length, 7);
    assert.equal((await (await fetch(BASE + "/api/a3")).json()).length, 1);
    assert.ok(!actions.some(a => a.titre === "Action à effacer"));
    // Les auto-évaluations reviennent aux deux de l'exemple.
    const evaluations = await (await fetch(BASE + "/api/maturite")).json();
    assert.deepEqual(evaluations.map(r => r.scoreGlobal), [60, 25]);
    // Les données du consultant (prospects, portefeuille) restent ; celles de la démonstration partent.
    assert.deepEqual(await onglet.evaluate(() => Object.keys(localStorage).filter(k => k.startsWith("koob.")).sort()), ["koob.acces", "koob.portefeuille", "koob.prospects"]);
    await onglet.evaluate(() => localStorage.clear());
  } finally {
    await contexte.close();
  }
});

test("les pastilles « ? » expliquent les indicateurs et renvoient à la méthode", async () => {
  const contexte = await navigateur.newContext({ viewport: { width: 1400, height: 900 } });
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/", { waitUntil: "networkidle" });
    await onglet.locator(".aide-pastille").first().waitFor();
    assert.ok(await onglet.locator(".aide-pastille").count() >= 10, "pastilles manquantes");
    await onglet.locator("[data-aide=surstock] .aide-pastille").first().click();
    const bulle = onglet.locator(".aide-bulle");
    assert.match(await bulle.innerText(), /^Surstock\n/);
    const lien = await bulle.locator("a").getAttribute("href");
    await onglet.keyboard.press("Escape");
    assert.equal(await bulle.count(), 0, "la bulle devait se fermer");
    // Chaque ancre citée existe dans la note de méthode.
    const ancres = await onglet.evaluate(() => [...new Set(Object.values(window.koobAide.AIDE).map(t => t[2]).filter(Boolean))]);
    await onglet.goto(BASE + lien, { waitUntil: "networkidle" });
    await onglet.locator("#doc h2").first().waitFor();
    const absentes = await onglet.evaluate(ids => ids.filter(id => !document.getElementById(id)), ancres);
    assert.deepEqual(absentes, []);
  } finally {
    await contexte.close();
  }
});

test("le rapport de diagnostic tient sur ses pages A4", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/rapport.html", { waitUntil: "networkidle" });
    await onglet.locator(".page").first().waitFor();
    assert.equal(await onglet.locator(".page").count(), 8);
    assert.match(await onglet.locator(".page").nth(1).innerText(), /Synthèse pour la direction[\s\S]*Messages clés/i);
    // À l'impression, chaque section tient sur une page A4 : pas de page de débordement.
    await onglet.emulateMedia({ media: "print" });
    const debordes = await onglet.evaluate(() => {
      const a4 = 297 * 96 / 25.4;   // 297 mm en pixels CSS
      return [...document.querySelectorAll(".page")].filter(p => p.offsetHeight > a4 + 1)
        .map(p => p.querySelector("h2, h1")?.textContent);
    });
    assert.deepEqual(debordes, []);
    // Les champs modifiables sont gardés dans le navigateur.
    await onglet.locator("[data-champ=client]").first().evaluate(e => { e.textContent = "ACME"; e.dispatchEvent(new Event("input", { bubbles: true })); });
    assert.equal(await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.rapport")).client), "ACME");
    assert.equal(await onglet.locator("[data-champ=client]").last().innerText(), "ACME");
  } finally {
    await contexte.close();
  }
});

test("la vue direction montre l'évolution d'un import à l'autre", async () => {
  const historique = await (await fetch(BASE + "/api/historique")).json();
  assert.ok(historique.length >= 1, "l'import de l'exemple ajoute un point à l'historique");
  assert.equal(historique.at(-1).nbArticles, 180);
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/pilotage.html#direction", { waitUntil: "networkidle" });
    await onglet.locator("#evolution").waitFor();
    assert.equal(await onglet.locator("#evolution .evolution").count(), 5);
    assert.match(await onglet.locator("#evolution").innerText(), /Valeur du stock[\s\S]*Qualité des données/);
  } finally {
    await contexte.close();
  }
});

test("la vue direction compare deux imports article par article", async () => {
  // Une extraction arrêtée fin octobre, puis l'exemple complet (jusqu'à décembre) : deux points comparables.
  const dossierExemple = join(RACINE, "src/main/resources/exemples/sap");
  const lignes = readFileSync(join(dossierExemple, "mouvements-mb51.csv"), "latin1").split("\n");
  const tronque = [lignes[0], ...lignes.slice(1).filter(l => !/\.1[12]\.2025;/.test(l))].join("\n");
  const formulaire = new FormData();
  formulaire.append("articles", new Blob([readFileSync(join(dossierExemple, "articles.csv"))]), "articles.csv");
  formulaire.append("mouvements", new Blob([Buffer.from(tronque, "latin1")]), "mouvements-mb51.csv");
  const r = await fetch(BASE + "/api/imports?mapping=sap-mb51", { method: "POST", body: formulaire });
  assert.equal(r.status, 200, await r.text());
  assert.equal((await fetch(BASE + "/api/imports/exemple", { method: "POST" })).status, 200);

  const evolution = await (await fetch(BASE + "/api/historique/evolution")).json();
  assert.ok(evolution.disponible, "les deux imports ont l'état de leurs articles : " + JSON.stringify(evolution).slice(0, 400));
  assert.ok(evolution.avant.au < evolution.apres.au);
  assert.equal(evolution.nbArticlesCommuns, 180);
  const total = Object.values(evolution.transitionsAbc).flatMap(Object.values).reduce((a, b) => a + b, 0);
  assert.equal(total, 180, "la matrice ABC compte chaque article présent des deux côtés");
  assert.equal(evolution.changementsClasse.length, evolution.compteurs.nbChangementsClasse);

  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/pilotage.html#direction", { waitUntil: "networkidle" });
    await onglet.locator("#changements .transition").first().waitFor();
    assert.equal(await onglet.locator("#changements .transition").count(), 2);
    assert.equal(await onglet.locator(".onglets-evolution button").count(), 6);
    assert.equal(await onglet.locator(".liste-changements tbody tr").count(), evolution.changementsClasse.length);
    await onglet.locator(".onglets-evolution button[data-liste=derives]").click();
    assert.match(await onglet.locator(".onglets-evolution button.actif").innerText(), /Consommation en dérive/);
    assert.equal(await onglet.locator(".liste-changements tbody tr").count(), evolution.derives.length);
    // Inverser les imports recalcule la comparaison.
    const reponse = onglet.waitForResponse(rep => rep.url().includes("/api/historique/evolution?avant="));
    await onglet.evaluate(([a, b]) => {
      document.getElementById("evoAvant").value = a;
      document.getElementById("evoApres").value = b;
      document.getElementById("evoApres").dispatchEvent(new Event("change"));
    }, [evolution.apres.id, evolution.avant.id]);
    await reponse;
    await onglet.locator("#changements .transition").first().waitFor();
    assert.equal(await onglet.locator("#evoAvant").inputValue(), evolution.apres.id);
  } finally {
    await contexte.close();
  }
});

test("la revue mensuelle tient sur trois pages A4 et compare à l'import précédent", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  try {
    await onglet.goto(BASE + "/revue.html", { waitUntil: "networkidle" });
    await onglet.locator(".page").first().waitFor();
    assert.equal(await onglet.locator(".page").count(), 3);
    const texte = await onglet.locator("#revue").innerText();
    assert.match(texte, /Valeur du stock[\s\S]*depuis l'import précédent[\s\S]*Ce qu'il faut retenir[\s\S]*commandes à passer/i);
    assert.match(texte, /Changent de classe[\s\S]*Commandes urgentes[\s\S]*Fournisseurs à recadrer/i);
    // Un champ laissé vide ne s'imprime pas ; un champ rempli est gardé et recopié sur chaque page.
    await onglet.locator("[data-champ=site]").first().evaluate(e => { e.textContent = "Usine de Lyon"; e.dispatchEvent(new Event("input", { bubbles: true })); });
    assert.equal(await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.revue")).site), "Usine de Lyon");
    assert.equal(await onglet.locator("[data-champ=site]").last().innerText(), "Usine de Lyon");
    await onglet.emulateMedia({ media: "print" });
    assert.equal(await onglet.locator("[data-champ=commentaire]").isVisible(), false);
    const debordes = await onglet.evaluate(() => {
      const a4 = 297 * 96 / 25.4;
      return [...document.querySelectorAll(".page")].filter(p => p.offsetHeight > a4 + 1).map(p => p.querySelector("h1, h2")?.textContent);
    });
    assert.deepEqual(debordes, []);
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("la fiabilité fournisseurs compare délai réel et délai ERP, puis exporte les délais à corriger", async () => {
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/fournisseurs.html", { waitUntil: "networkidle" });
    await onglet.locator(".kpis").waitFor();
    const f = await (await fetch(BASE + "/api/fournisseurs/fiabilite", { method: "POST" })).json();
    assert.ok(f.receptionsChargees && f.fournisseurs.length > 0, "l'exemple contient des réceptions");
    assert.ok(f.nbACorriger > 0, "l'exemple a des délais ERP à corriger");
    assert.equal(await onglet.locator("tr[data-fournisseur]").count(), f.fournisseurs.length);
    assert.ok(await onglet.locator("#graphiqueDelais circle").count() >= 2);
    // Un fournisseur choisi ne montre que ses articles.
    const premier = f.fournisseurs[0].mesure.fournisseur;
    await onglet.locator(`tr[data-fournisseur="${premier}"]`).click();
    const lignes = await onglet.locator("#tableArticles tbody tr").count();
    assert.equal(lignes, Math.min(300, f.articles.filter(a => a.fournisseur === premier).length));
    const [telechargement] = await Promise.all([onglet.waitForEvent("download"), onglet.locator("#exporter").click()]);
    const csv = readFileSync(await telechargement.path(), "utf8").replace(/^\uFEFF/, "").split("\r\n").filter(Boolean);
    assert.equal(csv.length, f.nbACorriger + 1, "une ligne par délai à corriger");
    assert.match(csv[0], /;Fournisseur;Livraisons;/);
  } finally {
    await contexte.close();
  }
});

test("la prévision est rejouée sur le passé et comparée à la moyenne", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  try {
    await onglet.goto(BASE + "/prevision.html", { waitUntil: "networkidle" });
    await onglet.locator(".kpis").waitFor();
    const b = await (await fetch(BASE + "/api/prevision", { method: "POST" })).json();
    assert.ok(b.nbArticlesEvalues > 0 && b.nbArticlesMieuxQueMoyenne > 0);
    assert.equal(await onglet.locator("#tableMethodes tbody tr").count(), 4);
    assert.equal(await onglet.locator("#tableArticles tbody tr").count(), b.articles.length);
    await onglet.locator("#filtre").selectOption("mieux");
    assert.equal(await onglet.locator("#tableArticles tbody tr").count(), b.articles.filter(a => a.retenue !== "MOYENNE").length);
    // Le détail d'un article trace la consommation et les prévisions rejouées.
    await onglet.locator("#tableArticles tbody tr").first().click();
    await onglet.locator("#detail svg").waitFor();
    assert.equal(await onglet.locator("#detail circle").count(), b.mois.length);
    assert.equal(await onglet.locator("#detail path").count(), 3, "réel, méthode retenue, moyenne");
  } finally {
    await contexte.close();
  }
});

test("une note posée dans la fiche article se retrouve dans le cube", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  onglet.on("dialog", d => d.accept());
  try {
    const { articles } = await (await fetch(BASE + "/api/analyse")).json();
    const a = articles[1];
    await onglet.goto(`${BASE}/#article=${encodeURIComponent(a.code + "@" + a.site)}`, { waitUntil: "networkidle" });
    await onglet.locator("#ajouterNote").click();
    await onglet.fill("#texteNote", "Stock gonflé volontairement : arrêt fournisseur en août");
    await onglet.fill("#revoirNote", "2099-09-01");
    await onglet.locator("#formNote button[type=submit]").click();
    await onglet.locator("#notesArticle .note").waitFor();
    assert.match(await onglet.locator("#notesArticle .note").innerText(), /arrêt fournisseur en août[\s\S]*à revoir le/);
    const notes = await (await fetch(`${BASE}/api/notes?code=${encodeURIComponent(a.code)}&site=${encodeURIComponent(a.site)}`)).json();
    assert.equal(notes.length, 1);
    assert.equal(notes[0].aRevoir, "2099-09-01");
    // Le cube filtré sur l'article montre le repère de la note, son texte en infobulle.
    const etat = { axes: ["ARTICLE"], types: [], du: "", au: "", sousTotaux: false, filtres: { ARTICLE: [a.code] },
      exclusions: {}, colonnes: null, mesure: "quantite", graphique: false, comparer: null, tri: null };
    await onglet.goto(`${BASE}/donnees.html#cube=${encodeURIComponent(JSON.stringify(etat))}`, { waitUntil: "networkidle" });
    const repere = onglet.locator("#resultat .note-article").first();
    await repere.waitFor();
    assert.match(await repere.getAttribute("title"), /arrêt fournisseur en août/);
    // Suppression depuis la fiche.
    await onglet.goto(`${BASE}/#article=${encodeURIComponent(a.code + "@" + a.site)}`, { waitUntil: "networkidle" });
    await onglet.locator("#notesArticle [data-supprimer]").click();
    await onglet.waitForFunction(() => document.querySelector("#ajouterNote") && !document.querySelector("#notesArticle .note"));
    assert.equal((await (await fetch(BASE + "/api/notes")).json()).length, 0);
  } finally {
    await contexte.close();
  }
});

test("le plan d'actions suit une action de sa création à sa clôture", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  const bilan = async () => (await fetch(BASE + "/api/actions/bilan")).json();
  try {
    const avant = await bilan();
    assert.ok(avant.nbOuvertes > 0, "l'exemple pose des actions");
    await onglet.goto(BASE + "/actions.html", { waitUntil: "networkidle" });
    assert.equal(await onglet.locator("#tablePlan tbody tr").count(), avant.nbOuvertes);
    // Une action dont l'échéance est passée arrive en tête, en retard.
    const hier = new Date(Date.now() - 864e5 * 2).toISOString().slice(0, 10);
    await onglet.click("#nouvelle");
    await onglet.fill("#aTitre", "Recompter l'emplacement C-12");
    await onglet.fill("#aResponsable", "Magasinier");
    await onglet.fill("#aEcheance", hier);
    await onglet.selectOption("#aRituel", "GEMBA");
    await onglet.locator("#formAction button[type=submit]").click();
    await onglet.waitForFunction(n => document.querySelectorAll("#tablePlan tbody tr").length === n + 1, avant.nbOuvertes);
    assert.equal(await onglet.locator("#kRetard").innerText(), String(avant.nbEnRetard + 1));
    const ligne = onglet.locator("#tablePlan tbody tr", { hasText: "Recompter l'emplacement C-12" });
    assert.match(await ligne.innerText(), /Magasinier[\s\S]*Gemba walk/);
    assert.equal(await ligne.locator("td.retard").count(), 1);
    // Le filtre par responsable ne garde que ses actions.
    await onglet.locator(".charge", { hasText: "Magasinier" }).click();
    const lignes = await onglet.locator("#tablePlan tbody tr").count();
    const actions = await (await fetch(BASE + "/api/actions")).json();
    assert.equal(lignes, actions.filter(a => a.responsable === "Magasinier" && ["A_FAIRE", "EN_COURS"].includes(a.statut)).length);
    // Faite aujourd'hui, après l'échéance : elle sort des ouvertes et compte comme une échéance manquée.
    await onglet.locator("#tablePlan tbody tr", { hasText: "Recompter l'emplacement C-12" }).locator("[data-statut]").selectOption("FAITE");
    await onglet.waitForFunction(n => document.querySelector("#kOuvertes")?.textContent === String(n), avant.nbOuvertes);
    const apres = await bilan();
    assert.equal(apres.nbEnRetard, avant.nbEnRetard);
    assert.equal(apres.nbFaitesPeriode, avant.nbFaitesPeriode + 1);
    assert.ok(apres.tauxTenue < (avant.tauxTenue ?? 1.01));
    const faite = (await (await fetch(BASE + "/api/actions")).json()).find(a => a.titre === "Recompter l'emplacement C-12");
    assert.equal(faite.statut, "FAITE");
    assert.equal(faite.rituel, "GEMBA");
    // Suppression depuis le formulaire.
    await onglet.selectOption("#fAffichage", "toutes");
    onglet.once("dialog", d => d.accept());
    await onglet.locator("#tablePlan tbody tr", { hasText: "Recompter l'emplacement C-12" }).locator("[data-modifier]").click();
    await onglet.click("#supprimerAction");
    await onglet.waitForFunction(() => !document.querySelector("#tablePlan")?.innerText.includes("Recompter"));
    assert.deepEqual(await bilan(), avant);
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("les rituels tiennent sur A4 et versent leurs actions au plan", async () => {
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  const debordes = () => onglet.evaluate(() => {
    const a4 = 297 * 96 / 25.4;
    return [...document.querySelectorAll(".page")].filter(p => p.offsetHeight > a4 + 1).map(p => p.querySelector("h2, h3")?.textContent);
  });
  try {
    await onglet.goto(BASE + "/rituels.html#quotidien", { waitUntil: "networkidle" });
    await onglet.locator(".page").first().waitFor();
    assert.equal(await onglet.locator(".page").count(), 1);
    const texte = await onglet.locator("#rituel").innerText();
    assert.match(texte, /Point quotidien[\s\S]*Indicateurs du jour[\s\S]*Ruptures menacées[\s\S]*Réceptions à relancer[\s\S]*Plan d'actions/i);
    const p = await (await fetch(BASE + "/api/commandes/proposition", { method: "POST", headers: { "Content-Type": "application/json" }, body: "{}" })).json();
    assert.ok(p.nbUrgentes > 0, "l'exemple a des ruptures menacées");
    assert.match(texte, new RegExp(`Délai : ruptures menacées\\s*${p.nbUrgentes}`, "i"));
    // Une action décidée pendant le point rejoint le plan, marquée « quotidien ».
    await onglet.fill("form.ajout input[name=titre]", "Appeler Fixations Duval pour la livraison de jeudi");
    await onglet.fill("form.ajout input[name=responsable]", "Approvisionneur");
    await onglet.fill("form.ajout input[name=echeance]", new Date().toISOString().slice(0, 10));
    await onglet.locator("form.ajout button[type=submit]").click();
    await onglet.locator("#rituel td", { hasText: "Appeler Fixations Duval" }).waitFor();
    const creee = (await (await fetch(BASE + "/api/actions")).json()).find(a => a.titre.startsWith("Appeler Fixations Duval"));
    assert.equal(creee.rituel, "QUOTIDIEN");
    // Le champ saisi est gardé dans le navigateur ; le formulaire ne s'imprime pas, les lignes vierges oui.
    await onglet.locator("[data-champ=equipe]").first().evaluate(e => { e.textContent = "Atelier usinage"; e.dispatchEvent(new Event("input", { bubbles: true })); });
    assert.equal(await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.rituels")).equipe), "Atelier usinage");
    await onglet.emulateMedia({ media: "print" });
    assert.equal(await onglet.locator("form.ajout").isVisible(), false);
    assert.equal(await onglet.locator("table.vierge").isVisible(), true);
    assert.deepEqual(await debordes(), []);
    await onglet.emulateMedia({ media: "screen" });
    // Revue hebdomadaire : deux pages, l'action y est suivie et se clôt depuis la page.
    await onglet.locator("a[data-rituel=hebdomadaire]").click();
    await onglet.waitForFunction(() => document.querySelectorAll(".page").length === 2);
    const hebdo = await onglet.locator("#rituel").innerText();
    assert.match(hebdo, /Revue hebdomadaire[\s\S]*Commandes à passer, par fournisseur[\s\S]*Commandes en cours à rééchelonner[\s\S]*Plan d'actions[\s\S]*Escalade/i);
    assert.equal(await onglet.locator(".page").first().locator(".pied").innerText().then(t => t.includes("Atelier usinage")), true);
    await onglet.locator(`select[data-action="${creee.id}"]`).selectOption("FAITE");
    await onglet.waitForFunction(id => !document.querySelector(`select[data-action="${id}"]`), creee.id);
    await onglet.emulateMedia({ media: "print" });
    assert.deepEqual(await debordes(), []);
    await onglet.emulateMedia({ media: "screen" });
    // Le kit à emporter : classeur et présentation produits dans le navigateur, préremplis avec les chiffres du jour.
    require("../../main/resources/static/classeur.js");
    const C = globalThis.koobClasseur;
    const [kit] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#kitExcel")]);
    assert.equal(kit.suggestedFilename(), "kit-rituels-koob.xlsx");
    const classeur = await C.lire(readFileSync(await kit.path()));
    assert.deepEqual(classeur.feuilles.map(f => f.nom), ["Lisez-moi", "Ordres du jour", "Point quotidien", "Indicateurs hebdo", "Plan d'actions", "Problèmes A3", "Escalade"]);
    assert.deepEqual(classeur.feuilles[0].lignes[2], ["Équipe ou secteur", "Atelier usinage"]);
    assert.equal(classeur.feuilles[2].lignes[1][5], String(p.nbUrgentes), "ruptures menacées du jour dans la grille du point quotidien");
    const actionsKit = classeur.feuilles[4].lignes.slice(1).map(l => l[0]);
    assert.ok(actionsKit.includes("Appeler Fixations Duval pour la livraison de jeudi"));
    assert.equal(classeur.feuilles[5].lignes.length, 2, "la fiche A3 de l'exemple");
    const [revue] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#presentation")]);
    assert.match(revue.suggestedFilename(), /^revue-hebdomadaire-s\d{1,2}\.pptx$/);
    const parties = await C.parties(readFileSync(await revue.path()));
    const diapos = [...parties.keys()].filter(n => /^ppt\/slides\/slide\d+\.xml$/.test(n));
    assert.equal(diapos.length, 9);
    assert.match(parties.get("ppt/slides/slide1.xml"), /Revue hebdomadaire appro et planning[\s\S]*Atelier usinage/);
    await fetch(`${BASE}/api/actions/${creee.id}`, { method: "DELETE" });
    await onglet.evaluate(() => localStorage.clear());
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("l'auto-évaluation de maturité se remplit, se compare, se modifie et se supprime", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  const noter = async (axe, note) => {
    for (const n of [1, 2, 3, 4]) await onglet.locator(`input[name=${axe}${n}][value="${note}"] + span`).click();
  };
  try {
    // L'exemple : deux évaluations de la même entreprise, la dernière affichée et comparée à la première.
    await onglet.goto(BASE + "/maturite.html", { waitUntil: "networkidle" });
    await onglet.locator("#scoreGlobal").waitFor();
    assert.equal(await onglet.locator("#scoreGlobal").innerText(), "60");
    assert.match(await onglet.locator("#resultat").innerText(), /Piloté[\s\S]*\+35\s*points depuis le/);
    assert.match(await onglet.locator("#priorites").innerText(), /Terrain et flux[\s\S]*Gemba walk/i);
    assert.equal(await onglet.locator("table.historique tbody tr").count(), 2);
    // Une nouvelle entreprise : données à 1, le reste à 2.
    await onglet.click("#nouvelle");
    await onglet.fill("#qEntreprise", "Usinage Martin");
    await onglet.fill("#qRepondant", "Gérant");
    await noter("D", 1);
    for (const axe of ["P", "A", "R", "T"]) await noter(axe, 2);
    assert.equal(await onglet.locator("#nbRepondues").innerText(), "20");
    await onglet.click("#valider");
    await onglet.waitForFunction(() => document.querySelector("#scoreGlobal")?.textContent === "45");
    assert.match(onglet.url(), /#resultat=/);
    const resultat = await onglet.locator("#resultat").innerText();
    assert.match(resultat, /Structuré/);
    assert.doesNotMatch(resultat, /points depuis le/, "pas d'évaluation précédente pour cette entreprise");
    // Trois priorités au plus, la plus faible d'abord, à égalité dans l'ordre du questionnaire.
    assert.deepEqual(await onglet.locator("#priorites .priorite h4").evaluateAll(h => h.map(x => x.firstElementChild.textContent)),
      ["Données et paramétrage", "Pilotage des stocks", "Approvisionnement et fournisseurs"]);
    // Les réponses se reprennent : données à 4.
    await onglet.click("#modifier");
    assert.equal(await onglet.locator("#qEntreprise").inputValue(), "Usinage Martin");
    await noter("D", 4);
    await onglet.click("#valider");
    await onglet.waitForFunction(() => document.querySelector("#scoreGlobal")?.textContent === "60");
    assert.equal(await onglet.locator("#priorites .priorite").count(), 3);
    assert.equal(await onglet.locator("table.historique tbody tr").count(), 3);
    // Le lien du résultat rouvre la même évaluation.
    const lien = onglet.url();
    await onglet.goto("about:blank");
    await onglet.goto(lien, { waitUntil: "networkidle" });
    await onglet.waitForFunction(() => document.querySelector("#scoreGlobal")?.textContent === "60");
    assert.match(await onglet.locator("#resultat").innerText(), /Usinage Martin/);
    // Suppression depuis l'historique.
    onglet.once("dialog", d => d.accept());
    await onglet.locator("table.historique tr", { hasText: "Usinage Martin" }).locator("[data-supprimer]").click();
    await onglet.waitForFunction(() => document.querySelectorAll("table.historique tbody tr").length === 2);
    assert.equal((await (await fetch(BASE + "/api/maturite")).json()).length, 2);
    // Une note hors échelle est refusée par le serveur.
    const refus = await fetch(BASE + "/api/maturite", { method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ entreprise: "X", date: "2026-01-01", reponses: { D1: 9 } }) });
    assert.equal(refus.status, 400);
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("le questionnaire à distance se remplit hors ligne et ses réponses s'importent", async () => {
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  const erreurs = [];
  const suivre = (page, qui) => {
    page.on("pageerror", e => erreurs.push(`${qui} JavaScript : ${e.message}`));
    // Les deux refus provoqués plus bas (adresse trafiquée, code abîmé) sont des 400 attendus.
    page.on("console", m => { if (m.type() === "error" && !m.text().includes("status of 400")) erreurs.push(`${qui} Console : ${m.text()}`); });
  };
  suivre(onglet, "koob");
  try {
    // Le consultant prépare le questionnaire.
    await onglet.goto(BASE + "/maturite.html#envoyer", { waitUntil: "networkidle" });
    await onglet.fill("#eEntreprise", "Fonderie Lemaire");
    await onglet.fill("#eRepondant", "Directrice");
    await onglet.fill("#eConsultant", "Camille Conseil");
    await onglet.fill("#eContact", "camille@exemple.fr");
    const [telechargement] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#telecharger")]);
    assert.equal(telechargement.suggestedFilename(), "questionnaire-maturite-fonderie-lemaire.html");
    const fichier = join(dossier, telechargement.suggestedFilename());
    await telechargement.saveAs(fichier);
    await onglet.locator("#apresEnvoi").waitFor();
    assert.match(await onglet.locator("#preparerCourriel").getAttribute("href"), /^mailto:\?subject=/);
    // Une adresse trafiquée est refusée.
    await onglet.fill("#eContact", "camille@exemple.fr?bcc=x@y.fr");
    await onglet.click("#telecharger");
    await onglet.waitForFunction(() => document.querySelector("#erreurEnvoi").textContent.includes("Adresse e-mail invalide"));

    // La directrice l'ouvre sans serveur : données 1, pilotage et appro 2, rituels 3, terrain 1 → 45.
    const questionnaire = await contexte.newPage();
    suivre(questionnaire, "questionnaire");
    const requetes = [];
    questionnaire.on("request", r => { if (!r.url().startsWith("file:")) requetes.push(r.url()); });
    await questionnaire.goto(pathToFileURL(fichier).href);
    assert.equal(await questionnaire.locator("#qEntreprise").inputValue(), "Fonderie Lemaire");
    assert.match(await questionnaire.locator("#mot").innerText(), /Camille Conseil/);
    for (const [axe, note] of [["D", 1], ["P", 2], ["A", 2], ["R", 3], ["T", 1]]) {
      for (const n of [1, 2, 3, 4]) await questionnaire.locator(`input[name=${axe}${n}][value="${note}"] + span`).click();
    }
    await questionnaire.fill("#qCommentaire", "Ruptures l'été dernier ; 30 % de références « mortes » ?");
    await questionnaire.click("#valider");
    assert.equal(await questionnaire.locator("#scoreGlobal").innerText(), "45");
    assert.equal(await questionnaire.locator("#niveau").innerText(), "Structuré");
    assert.equal(await questionnaire.locator("#priorites .priorite").count(), 3);
    const code = await questionnaire.locator("#code").inputValue();
    assert.match(code, /^KOOB1\.[A-Za-z0-9_-]+\.[0-9a-f]{8}\.FIN$/);
    const courriel = await questionnaire.locator("#courriel").getAttribute("href");
    assert.ok(courriel.startsWith("mailto:camille@exemple.fr?subject="), courriel);
    assert.deepEqual(requetes, [], "le questionnaire ne contacte aucun serveur");

    // Le consultant colle l'e-mail reçu, coupé par la messagerie : l'évaluation est créée, une seule fois.
    const corps = decodeURIComponent(courriel.split("&body=")[1]);
    assert.ok(corps.includes(code));
    await onglet.goto(BASE + "/maturite.html#importer", { waitUntil: "networkidle" });
    await onglet.fill("#codeReponses", "> " + corps.replace(/(.{70})/g, "$1\n> "));
    await onglet.click("#importerCode");
    await onglet.waitForFunction(() => document.querySelector("#annonce")?.textContent === "Réponses importées.");
    assert.equal(await onglet.locator("#scoreGlobal").innerText(), "45");
    assert.match(await onglet.locator("#resultat").innerText(), /Fonderie Lemaire[\s\S]*Directrice[\s\S]*30 % de références « mortes »/);
    await onglet.goto(BASE + "/maturite.html#importer", { waitUntil: "networkidle" });
    await onglet.fill("#codeReponses", code);
    await onglet.click("#importerCode");
    await onglet.waitForFunction(() => document.querySelector("#annonce")?.textContent.includes("déjà été importées"));
    // Un code abîmé est refusé.
    await onglet.goto(BASE + "/maturite.html#importer", { waitUntil: "networkidle" });
    await onglet.fill("#codeReponses", code.replace(/\.([0-9a-f]{8})\.FIN$/, ".00000000.FIN"));
    await onglet.click("#importerCode");
    await onglet.waitForFunction(() => document.querySelector("#erreurImport").textContent.includes("abîmé"));

    const evaluations = await (await fetch(BASE + "/api/maturite")).json();
    const importees = evaluations.filter(r => r.evaluation.entreprise === "Fonderie Lemaire");
    assert.equal(importees.length, 1);
    await fetch(`${BASE}/api/maturite/${importees[0].evaluation.id}`, { method: "DELETE" });
    await onglet.evaluate(() => localStorage.clear());
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("le pré-diagnostic tient sur une page A4 et reprend données et maturité", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  try {
    await onglet.goto(BASE + "/prediagnostic.html", { waitUntil: "networkidle" });
    await onglet.locator(".page").waitFor();
    assert.equal(await onglet.locator(".page").count(), 1);
    const texte = await onglet.locator(".page").innerText();
    assert.match(texte, /Pré-diagnostic des stocks[\s\S]*Trésorerie récupérable[\s\S]*Stock dormant[\s\S]*Ce que montrent vos données/i);
    assert.match(texte, /Maturité déclarée[\s\S]*60[\s\S]*Piloté[\s\S]*Terrain et flux/i);
    assert.match(texte, /Ce que nous regarderons ensemble en une heure/i);
    assert.match(texte, /180\s*références/);
    assert.ok(await onglet.locator(".messages li").count() >= 4, "au moins quatre constats tirés des données");
    // Les champs soulignés restent dans le navigateur.
    await onglet.locator("[data-champ=auteur]").evaluate(e => { e.textContent = "Camille Conseil"; e.dispatchEvent(new Event("input", { bubbles: true })); });
    assert.equal(await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.prediagnostic")).auteur), "Camille Conseil");
    // À l'impression : une page A4, et une marge sous le contenu pour des polices plus larges.
    await onglet.emulateMedia({ media: "print" });
    const mesure = await onglet.evaluate(() => {
      const page = document.querySelector(".page");
      const fin = [...page.children].filter(e => !e.classList.contains("pied")).map(e => e.getBoundingClientRect().bottom);
      return { hauteur: page.offsetHeight, contenu: Math.max(...fin) - page.getBoundingClientRect().top,
        pied: page.querySelector(".pied").getBoundingClientRect().top - page.getBoundingClientRect().top };
    });
    const a4 = 297 * 96 / 25.4;
    assert.ok(mesure.hauteur <= a4 + 1, `page de ${mesure.hauteur} px`);
    assert.ok(mesure.contenu < mesure.pied - 60, `contenu jusqu'à ${mesure.contenu} px, pied à ${mesure.pied} px`);
    await onglet.evaluate(() => localStorage.clear());
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("l'estimation express chiffre un ordre de grandeur sans données et rédige l'accroche", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error" && !/status of 400/.test(m.text())) erreurs.push("Console : " + m.text()); });
  try {
    await onglet.goto(BASE + "/estimation.html", { waitUntil: "networkidle" });
    assert.equal(await onglet.locator("#fourchette").count(), 0, "rien n'est estimé avant la saisie");
    await onglet.fill("#eEntreprise", "Usinage Martin");
    await onglet.fill("#eCa", "10000");
    await onglet.fill("#eStock", "2500");
    await onglet.fill("#eRefs", "1200");
    await onglet.fill("#eService", "90");
    await onglet.fill("#eDelai", "30");
    await onglet.locator("#fourchette").waitFor();
    // 10 M€ de CA, 2,5 M€ de stock, 30 jours de délai : 501 k€ à 875 k€, arrondis à deux chiffres.
    await onglet.waitForFunction(() => /500\s*k€\s*à\s*880\s*k€/.test(document.querySelector("#fourchette").innerText));
    assert.match(await onglet.locator("#couverture").innerText(), /166/);
    assert.match(await onglet.locator("#constats").innerText(), /pas sur les bonnes références/);
    const accroche = await onglet.locator("#accroche").inputValue();
    assert.match(accroche, /Usinage Martin immobilise probablement entre 500\s*k€ et 880\s*k€/);
    assert.equal(await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.estimation")).stock), "2500");

    // Stock déjà serré : rien à promettre.
    await onglet.fill("#eStock", "800");
    await onglet.fill("#eDelai", "45");
    await onglet.waitForFunction(() => /Pas de baisse/.test(document.querySelector("#fourchette").innerText));
    assert.match(await onglet.locator("#constats").innerText(), /paramètres de réapprovisionnement[\s\S]*délai fournisseur/);

    // Une saisie hors bornes est refusée par le serveur, avec son message.
    await onglet.fill("#eDelai", "400");
    await onglet.locator("#erreur").waitFor();
    assert.match(await onglet.locator("#erreur").innerText(), /Délai fournisseur hors bornes/);
    assert.equal(await onglet.locator("#fourchette").count(), 0, "pas de chiffre périmé à côté de l'erreur");
    await onglet.evaluate(() => localStorage.clear());
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("l'exemple se recharge dans le vocabulaire d'un secteur, avec les mêmes chiffres", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  onglet.on("dialog", d => d.accept());
  const syntheseMecanique = (await (await fetch(BASE + "/api/analyse")).json()).synthese;
  try {
    await onglet.goto(BASE + "/donnees.html", { waitUntil: "networkidle" });
    await onglet.selectOption("#choixSecteur select[data-secteur]", "negoce");
    assert.equal(await onglet.evaluate(() => localStorage.getItem("koob.secteurExemple")), "negoce");
    await Promise.all([onglet.waitForURL(BASE + "/"), onglet.click("#reinitialiser")]);
    await onglet.waitForLoadState("networkidle");
    // Le secteur choisi survit à la remise à zéro, qui efface les autres réglages du navigateur.
    assert.equal(await onglet.evaluate(() => localStorage.getItem("koob.secteurExemple")), "negoce");

    const analyse = await (await fetch(BASE + "/api/analyse")).json();
    assert.ok(analyse.articles.some(a => /Disjoncteur/.test(a.designation)), "désignations du négoce");
    assert.ok(!analyse.articles.some(a => /Granulé/.test(a.designation)), "plus de désignations de mécanique");
    assert.equal(Math.round(analyse.synthese.gainAnnuel), Math.round(syntheseMecanique.gainAnnuel));
    const evaluations = await (await fetch(BASE + "/api/maturite")).json();
    assert.ok(evaluations.every(r => r.evaluation.entreprise === "Exemple · Négoce de matériel électrique et de chauffage"));
    await onglet.goto(BASE + "/prediagnostic.html", { waitUntil: "networkidle" });
    await onglet.locator("[data-champ=entreprise]").waitFor();
    assert.match(await onglet.getAttribute("[data-champ=entreprise]", "placeholder"), /Négoce de matériel électrique/);
    assert.deepEqual(erreurs, []);
  } finally {
    await fetch(BASE + "/api/imports/exemple/reinitialiser", { method: "POST" });
    await contexte.close();
  }
});

test("une fiche A3 part de la fiche article, fait tourner la roue PDCA avec le plan d'actions et tient sur A4 paysage", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  onglet.on("dialog", d => d.accept());
  const analyse = await (await fetch(BASE + "/api/analyse")).json();
  const article = analyse.articles.find(a => a.cyclesEnRupture > 0);
  assert.ok(article, "l'exemple a un article en rupture");
  let idAction = null;
  const remplir = async (selecteur, valeur) => {
    const champ = onglet.locator(selecteur);
    await champ.fill(valeur);
    await Promise.all([onglet.waitForResponse(r => r.url().includes("/api/a3/") && r.request().method() === "PUT"),
      champ.dispatchEvent("change")]);
  };
  const phase = () => onglet.getAttribute("#roue .active", "data-phase");
  try {
    // L'exemple a sa fiche, en cours : deux contre-mesures au plan d'actions.
    await onglet.goto(BASE + "/a3.html", { waitUntil: "networkidle" });
    await onglet.locator("#roue .active").waitFor();
    assert.equal(await phase(), "DO");
    assert.equal(await onglet.locator("#tableContreMesures tbody tr").count(), 2);

    // Depuis la fiche article : une feuille dont la situation et l'objectif sont tirés de l'analyse.
    await onglet.goto(BASE + "/#article=" + encodeURIComponent(article.code + "@" + article.site), { waitUntil: "networkidle" });
    await Promise.all([onglet.waitForURL(/\/a3\.html#fiche=/), onglet.click("#lienA3")]);
    await onglet.locator("#roue .active").waitFor();
    assert.equal(await phase(), "PLAN");
    assert.match(await onglet.inputValue("#titre"), new RegExp(`Article ${article.code} : ruptures`));
    const situation = await onglet.inputValue("[data-champ=situation]");
    assert.match(situation, new RegExp(`${article.code}[\\s\\S]*rupture`));
    assert.equal(await onglet.inputValue("[data-objectif=indicateur]"), "Ruptures sur la période");
    assert.equal(await onglet.inputValue("[data-objectif=cible]"), "0");
    assert.match(await onglet.textContent("#manques"), /Analyse des causes[\s\S]*Cause racine[\s\S]*Contre-mesures/);

    await remplir("[data-pourquoi='0']", "Le stock tombe à zéro avant la livraison.");
    await remplir("[data-pourquoi='1']", "Le délai de l'ERP est trop court.");
    await remplir("[data-champ=causeRacine]", "Délai fournisseur jamais mis à jour.");
    await onglet.waitForFunction(() => !/Cause racine/.test(document.querySelector("#manques").textContent));

    // Une contre-mesure part au plan d'actions ; la close fait passer la fiche à la vérification.
    await onglet.fill("#ajout [name=titre]", "Mettre à jour le délai fournisseur dans l'ERP");
    await onglet.fill("#ajout [name=responsable]", "Julie");
    await onglet.click("#ajout button[type=submit]");
    await onglet.locator("#tableContreMesures tbody tr").waitFor();
    assert.equal(await phase(), "DO");
    const actions = await (await fetch(BASE + "/api/actions")).json();
    const action = actions.find(a => a.titre === "Mettre à jour le délai fournisseur dans l'ERP");
    idAction = action.id;
    assert.equal(action.code, article.code);
    assert.equal(action.rituel, "HEBDOMADAIRE");
    await onglet.selectOption("#tableContreMesures tr[data-id] [data-statut]", "FAITE");
    await onglet.waitForFunction(() => document.querySelector("#roue .active")?.dataset.phase === "CHECK");

    await remplir("[data-champ=resultat]", "Aucune rupture sur les huit dernières semaines.");
    await onglet.locator("[name=efficacite][value=EFFICACE]").check();
    await onglet.waitForFunction(() => document.querySelector("#roue .active")?.dataset.phase === "ACT");
    await remplir("[data-champ=standardisation]", "Revue mensuelle des délais fournisseurs.");
    await onglet.waitForFunction(() => document.querySelector("#roue .active")?.dataset.phase === "CLOS");
    assert.match(await onglet.textContent("#choixFiche"), /Clos · Article/);

    // À l'impression : une page A4 paysage.
    await onglet.emulateMedia({ media: "print" });
    const hauteur = await onglet.evaluate(() => document.querySelector(".page").scrollHeight);
    assert.ok(hauteur <= 210 * 96 / 25.4 + 1, `page de ${hauteur} px`);
    await onglet.emulateMedia({ media: "screen" });

    // Supprimer la fiche laisse ses contre-mesures au plan.
    await onglet.click("#supprimer");
    await onglet.waitForFunction(() => !/Article/.test(document.querySelector("#choixFiche").textContent));
    assert.ok((await (await fetch(BASE + "/api/actions")).json()).some(a => a.id === idAction));
    assert.equal((await (await fetch(BASE + "/api/a3")).json()).length, 1);
    assert.deepEqual(erreurs, []);
  } finally {
    if (idAction) await fetch(BASE + "/api/actions/" + encodeURIComponent(idAction), { method: "DELETE" });
    await contexte.close();
  }
});

test("le suivi d'accompagnement mesure la trajectoire, garde le compte rendu du mois et tient sur A4", async () => {
  require("../../main/resources/static/classeur.js");
  const C = globalThis.koobClasseur;
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  onglet.on("dialog", d => d.accept());
  const initial = await (await fetch(BASE + "/api/suivi")).json();
  const json = { "Content-Type": "application/json" };
  try {
    assert.ok(initial.engagement, "l'exemple engage un accompagnement");
    const moisDonnees = initial.actuel.au.slice(0, 7);
    await onglet.goto(BASE + "/suivi.html", { waitUntil: "networkidle" });
    await onglet.locator(".carte").first().waitFor();
    assert.equal(await onglet.locator(".carte").count(), 4);
    assert.equal(await onglet.inputValue("#choixMois"), moisDonnees, "la revue porte sur le mois des dernières données");
    assert.match(await onglet.textContent(".page h1"), /Revue de .* · Exemple · Mécanique de précision/);
    const retard = initial.objectifs.filter(o => o.statut === "EN_RETARD").length;
    assert.equal(await onglet.locator(".carte .statut.EN_RETARD").count(), retard);

    // Les faits du mois viennent de koob ; le compte rendu s'enregistre au fil de la saisie.
    await onglet.click("#remplir");
    await onglet.waitForFunction(() => document.querySelector("#etat").textContent === "Enregistré");
    assert.match(await onglet.inputValue("#faits"), /Données reçues au/);
    await onglet.fill("#commentaire", "Le surstock fond, le dormant résiste.");
    await onglet.locator("#commentaire").blur();
    await onglet.fill("[data-reco='0']", "Déclasser les dormants de plus de deux ans");
    await onglet.locator("[data-reco='0']").blur();
    await onglet.fill("#prochaine", "2026-01-15");
    await onglet.locator("#prochaine").blur();
    await onglet.waitForFunction(() => document.querySelector("#etat").textContent === "Enregistré");
    await onglet.waitForFunction(async m => {
      const s = await (await fetch("/api/suivi")).json();
      const cr = s.comptesRendus.find(c => c.mois === m);
      return cr?.prochaineRevue === "2026-01-15" && cr.recommandations.length === 1 && cr.commentaire.startsWith("Le surstock");
    }, moisDonnees);

    // Présentation du compte rendu : couverture, objectifs, faits, lecture, priorités.
    const [pptx] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#presentation")]);
    assert.match(pptx.suggestedFilename(), new RegExp(`^suivi-exemple-mecanique-de-precision-${moisDonnees}\\.pptx$`));
    const parties = await C.parties(readFileSync(await pptx.path()));
    assert.equal([...parties.keys()].filter(n => /^ppt\/slides\/slide\d+\.xml$/.test(n)).length, 5);
    assert.match(parties.get("ppt/slides/slide5.xml"), /Déclasser les dormants[\s\S]*Prochaine revue : 15\/01\/2026/);

    await onglet.emulateMedia({ media: "print" });
    assert.ok(await onglet.locator(".page").evaluate(p => p.offsetHeight <= 297 * 96 / 25.4 + 1), "une page A4");
    await onglet.emulateMedia({ media: "screen" });

    // Le compte rendu d'exemple du mois précédent se relit.
    const precedent = initial.comptesRendus[0].mois;
    await onglet.selectOption("#choixMois", precedent);
    await onglet.waitForFunction(() => document.querySelector("#faits")?.value.includes("Paramètres de réapprovisionnement"));

    // L'engagement se modifie, puis le suivi se termine et se réengage avec les valeurs proposées.
    await onglet.click("#modifier");
    await onglet.fill("#formEngagement input[name=dureeMois]", "9");
    await onglet.click("#formEngagement button[type=submit]");
    await onglet.waitForFunction(() => /sur\s*9/.test(document.querySelector(".chapeau")?.textContent ?? ""));
    await onglet.click("#modifier");
    await onglet.click("#terminer");
    await onglet.waitForFunction(() => document.querySelector("#formEngagement h1")?.textContent === "Engager le suivi mensuel");
    assert.equal((await (await fetch(BASE + "/api/suivi")).json()).engagement, null);
    await onglet.click("#formEngagement button[type=submit]");
    await onglet.locator(".carte").first().waitFor();
    const nouveau = await (await fetch(BASE + "/api/suivi")).json();
    assert.equal(nouveau.comptesRendus.length, 0);
    assert.equal(nouveau.engagement.reference.au, initial.actuel.au, "la référence proposée est le dernier import");
    assert.ok(nouveau.objectifs.every(o => o.avancement === 0), "rien de parcouru au départ");
    assert.deepEqual(erreurs, []);
  } finally {
    // L'accompagnement d'exemple est remis tel qu'il était, pour les autres tests.
    const e = initial.engagement;
    await fetch(BASE + "/api/suivi", { method: "DELETE" });
    await fetch(BASE + "/api/suivi/engagement", { method: "PUT", headers: json, body: JSON.stringify(e) });
    for (const c of initial.comptesRendus) {
      await fetch(`${BASE}/api/suivi/comptes-rendus/${c.mois}`, { method: "PUT", headers: json, body: JSON.stringify(c) });
    }
    await contexte.close();
  }
});

test("le portefeuille réunit les fiches de suivi, signale ce qui presse et s'exporte", async () => {
  require("../../main/resources/static/classeur.js");
  const C = globalThis.koobClasseur;
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  onglet.on("dialog", d => d.accept());
  const jour = n => { const d = new Date(); d.setDate(d.getDate() + n); return new Date(d.getTime() - d.getTimezoneOffset() * 6e4).toISOString().slice(0, 10); };
  try {
    await onglet.goto(BASE + "/portefeuille.html", { waitUntil: "networkidle" });
    assert.match(await onglet.textContent("#contenu"), /Aucun client au portefeuille/);

    // Depuis le suivi du client : ajout au portefeuille, puis fiche exportée sans lien ni compte rendu.
    await onglet.goto(BASE + "/suivi.html", { waitUntil: "networkidle" });
    await onglet.locator(".carte").first().waitFor();
    assert.equal((await onglet.textContent("#ajouterPortefeuille")).trim(), "Ajouter au portefeuille");
    await onglet.click("#ajouterPortefeuille");
    assert.equal((await onglet.textContent("#ajouterPortefeuille")).trim(), "Au portefeuille ✓");
    const [telechargement] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#exporterFiche")]);
    assert.match(telechargement.suggestedFilename(), /^fiche-suivi-exemple-mecanique-de-precision-\d{4}-\d{2}-\d{2}\.json$/);
    const fiche = JSON.parse(readFileSync(await telechargement.path(), "utf8"));
    assert.equal(fiche.format, "koob-fiche-suivi");
    assert.equal(fiche.lien, null);
    assert.ok(!JSON.stringify(fiche).includes("Paramètres de réapprovisionnement"), "rien des comptes rendus");

    // Une fiche reçue d'un autre client, accompagnement en cours, revue dans trois jours.
    const recue = { ...fiche, client: "Négoce Durand", debut: jour(-60), donneesAu: jour(-5), prochaineRevue: jour(3), dernierCompteRendu: jour(-20).slice(0, 7) };
    await onglet.goto(BASE + "/portefeuille.html", { waitUntil: "networkidle" });
    await onglet.setInputFiles("#importer input", [
      { name: "durand.json", mimeType: "application/json", buffer: Buffer.from(JSON.stringify(recue)) },
      { name: "piege.json", mimeType: "application/json", buffer: Buffer.from(JSON.stringify({ ...recue, prochaineRevue: "<img src=x onerror=alert(1)>" })) }]);
    await onglet.waitForFunction(() => document.querySelectorAll("tbody tr").length === 2);
    assert.match(await onglet.textContent("#erreur"), /piege\.json : Prochaine revue : date invalide/);
    const afaire = await onglet.textContent(".afaire");
    assert.match(afaire, /Accompagnement terminé\s*Exemple · Mécanique de précision/, "l'exemple date des données d'exemple");
    assert.match(afaire, /Revue à tenir cette semaine\s*Négoce Durand/);
    await onglet.fill(`input.forfait[data-id^="negoce-durand@"]`, "600");
    await onglet.locator(`input.forfait[data-id^="negoce-durand@"]`).blur();
    await onglet.waitForFunction(() => document.querySelector(".tuile:nth-child(2) .v").textContent.includes("600"));
    assert.match(await onglet.textContent(".tuile:nth-child(3)"), /Revues à tenir\s*1/);
    assert.equal(await onglet.locator(`tr[data-client^="negoce-durand@"] a`).count(), 0, "une fiche reçue ne s'ouvre pas");
    assert.equal(await onglet.getAttribute(`tr[data-client^="exemple-mecanique"] a`, "href"), "/suivi.html");

    const [excel] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#exporter")]);
    const lignes = (await C.lire(readFileSync(await excel.path()))).feuilles[0].lignes;
    assert.equal(lignes.length, 3);
    const durand = lignes.find(l => l[0] === "Négoce Durand");
    assert.equal(durand[2], "fiche reçue");
    assert.equal(durand[14], "600");

    await onglet.click(`tr[data-client^="negoce-durand@"] [data-retirer]`);
    await onglet.waitForFunction(() => document.querySelectorAll("tbody tr").length === 1);
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("le cas client anonymisé montre l'avant / après sans le nom du client", async () => {
  require("../../main/resources/static/classeur.js");
  const C = globalThis.koobClasseur;
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  try {
    await onglet.goto(BASE + "/suivi.html", { waitUntil: "networkidle" });
    await onglet.click("a[href='/cas-client.html']");
    await onglet.locator(".resultats .tuile").first().waitFor();
    // L'exemple : secteur repris du nom, résultats arrondis, titre tiré des progrès.
    assert.equal(await onglet.inputValue("#secteur"), "Mécanique de précision");
    assert.match(await onglet.inputValue("#titre"), /^−\d+ % de valeur du stock et \+\d+ points de service en \d+ mois$/);
    assert.match(await onglet.textContent('.tuile[data-indicateur="VALEUR_STOCK"]'), /Valeur du stock\s*−\d+ %\s*\d,\d M€ → \d,\d M€/);
    assert.match(await onglet.textContent('.tuile[data-indicateur="TRESORERIE"]'), /Trésorerie libérée\s*\d+ k€/);
    const page = await onglet.textContent(".page");
    assert.ok(!page.includes("Exemple ·"), "le nom du client n'apparaît pas");

    // Le nom du client glissé dans un texte bloque la diffusion.
    await onglet.fill("#temoignage", "Chez Exemple · Mécanique de précision, tout a changé.");
    await onglet.waitForFunction(() => document.querySelector("#imprimer").disabled);
    assert.match(await onglet.textContent("#fuites"), /À retirer avant de diffuser\s*:\s*Exemple · Mécanique de précision/);
    assert.ok(await onglet.isDisabled("#presentation"));
    await onglet.fill("#temoignage", "Tout a changé à l'atelier.");
    await onglet.fill("#fonction", "Directeur général");
    await onglet.waitForFunction(() => !document.querySelector("#imprimer").disabled);

    // Sans montants : plus d'euros sur la fiche ; un indicateur masqué disparaît.
    await onglet.uncheck("#montants");
    await onglet.uncheck('input[data-indicateur="STOCK_DORMANT"]');
    await onglet.waitForFunction(() => !document.querySelector('.tuile[data-indicateur="STOCK_DORMANT"]'));
    assert.ok(!/€/.test(await onglet.textContent(".resultats")), "aucun montant");
    assert.ok(!/€/.test(await onglet.inputValue("#contexte")), "point de départ sans montant");

    // Réglages et textes gardés au rechargement ; diapositive sans le nom du client.
    await onglet.reload({ waitUntil: "networkidle" });
    await onglet.locator(".resultats .tuile").first().waitFor();
    assert.equal(await onglet.inputValue("#fonction"), "Directeur général");
    assert.equal(await onglet.isChecked("#montants"), false);
    const [diapo] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#presentation")]);
    assert.equal(diapo.suggestedFilename(), "cas-client-koob.pptx");
    const xml = (await C.parties(readFileSync(await diapo.path()))).get("ppt/slides/slide1.xml");
    assert.match(xml, /valeur du stock/);
    assert.match(xml, /Tout a changé à l.{1,6}atelier/);
    assert.ok(!xml.includes("Exemple ·") && !xml.includes("€"));
    assert.deepEqual(erreurs, []);
  } finally {
    await onglet.evaluate(() => localStorage.removeItem("koob.casClient")).catch(() => {});
    await contexte.close();
  }
});

test("le gemba walk prépare la tournée, chiffre les écarts et fait d'un constat une action du plan", async () => {
  require("../../main/resources/static/classeur.js");
  const C = globalThis.koobClasseur;
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  onglet.on("dialog", d => d.accept());
  let actionId = null;
  try {
    await onglet.goto(BASE + "/rituels.html", { waitUntil: "networkidle" });
    await onglet.click("a[href='/gemba.html']");
    await onglet.locator(".ligne").first().waitFor();
    // Tournée préparée sur le premier site, chaque article avec son motif de visite.
    assert.equal(await onglet.inputValue("#site"), "1000");
    const nb = await onglet.locator(".ligne").count();
    assert.ok(nb >= 8 && nb <= 14, `${nb} articles`);
    assert.equal(await onglet.locator(".ligne .motif.SURSTOCK").count() >= 3, true);
    assert.equal(await onglet.locator(".ligne .motif.DORMANT").count() >= 1, true);
    assert.match(await onglet.textContent("#chapeau"), /site 1000 · données au 31\/12\/2025/);

    // Comptage : un stock exact, un écart chiffré.
    const theorique = async n => Number((await onglet.textContent(`.ligne:nth-child(${n + 1}) .compte b`)).replace(/[^\d,]/g, "").replace(",", "."));
    const t0 = await theorique(0), t1 = await theorique(1);
    await onglet.fill('input[data-constate="0"]', String(t0));
    await onglet.fill('input[data-constate="1"]', String(Math.round(t1 * 0.5)));
    assert.equal((await onglet.textContent("#ecart0")).trim(), "stock exact");
    assert.match(await onglet.textContent("#ecart1"), /^écart −[\d\s\u202f,]+ \w+ · −[\d\s\u202f,]+ k?€$/);
    assert.match(await onglet.textContent("#bilan"), /Articles comptés\s*2 \/ \d+/);
    assert.match(await onglet.textContent("#bilan"), /Exactitude des stocks\s*50\s%/);

    // Un constat devient une action du plan, rituel gemba.
    assert.ok(await onglet.isDisabled('button[data-action="1"]'), "pas d'action sans constat");
    await onglet.fill('textarea[data-observation="1"]', "Moitié du stock introuvable\nVoir avec le magasin");
    const [reponse] = await Promise.all([onglet.waitForResponse(r => r.url().endsWith("/api/actions") && r.request().method() === "POST"),
      onglet.click('button[data-action="1"]')]);
    actionId = (await reponse.json()).id;
    await onglet.locator("#bas1 .cree").waitFor();
    const action = (await (await fetch(BASE + "/api/actions")).json()).find(a => a.id === actionId);
    assert.equal(action.rituel, "GEMBA");
    assert.match(action.titre, /^\S+ · Moitié du stock introuvable$/);
    assert.match(action.commentaire, /Écart constaté/);

    // La tournée est gardée au rechargement ; l'export reprend comptages et constats.
    await onglet.reload({ waitUntil: "networkidle" });
    await onglet.locator(".ligne").first().waitFor();
    assert.equal(await onglet.inputValue('input[data-constate="0"]'), String(t0));
    assert.equal(await onglet.locator("#bas1 .cree").count(), 1);
    assert.match(await onglet.textContent("#bilan"), /Actions créées\s*1/);
    const [excel] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#exporter")]);
    const lignes = (await C.lire(readFileSync(await excel.path()))).feuilles[0].lignes;
    assert.equal(lignes.length, nb + 1);
    assert.equal(lignes[2][10], "oui");
    assert.match(lignes[2][9], /Moitié du stock introuvable/);

    // Une nouvelle tournée repart de zéro, sur l'autre site.
    await onglet.selectOption("#site", "2000");
    await onglet.waitForFunction(() => /site 2000/.test(document.querySelector("#chapeau").textContent));
    assert.match(await onglet.textContent("#bilan"), /Articles comptés\s*0 \//);
    assert.deepEqual(erreurs, []);
  } finally {
    if (actionId) await fetch(BASE + "/api/actions/" + actionId, { method: "DELETE" });
    await onglet.evaluate(() => localStorage.removeItem("koob.gemba")).catch(() => {});
    await contexte.close();
  }
});

test("les prospects vont du premier contact à la signature, avec relances et montant pondéré", async () => {
  require("../../main/resources/static/classeur.js");
  const C = globalThis.koobClasseur;
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  onglet.on("dialog", d => d.accept());
  try {
    await onglet.goto(BASE + "/proposition.html", { waitUntil: "networkidle" });
    await onglet.evaluate(() => localStorage.setItem("koob.proposition", JSON.stringify({ client: "Fonderie Martin", contact: "Mme Roux", tarif: 900,
      lignes: [{ inclus: true, jours: 3, forfait: 0, mois: 0 }, { inclus: true, jours: 0, forfait: 600, mois: 6 }, { inclus: false, jours: 9, forfait: 0, mois: 0 }] })));
    await onglet.click("a[href='/prospects.html']");
    await onglet.waitForSelector("#nouveau");
    assert.match(await onglet.textContent("#contenu"), /Aucun prospect pour l'instant/);

    // Repris de la proposition en cours : entreprise, contact, montant, étape.
    await onglet.click("#nouveau");
    await onglet.click("#fKoob");
    assert.equal(await onglet.inputValue("#fEntreprise"), "Fonderie Martin");
    assert.equal(await onglet.inputValue("#fMontant"), String(3 * 900 + 600 * 6));
    assert.equal(await onglet.inputValue("#fEtape"), "PROPOSITION");
    await onglet.fill("#fRelance", "2020-01-15");
    await onglet.fill("#fAction", "Relancer sur la proposition");
    await onglet.click("#fEnregistrer");

    // Saisie refusée, puis un second prospect avancé d'une étape.
    await onglet.click("#nouveau");
    await onglet.click("#fEnregistrer");
    assert.match(await onglet.textContent("#erreur"), /Entreprise : obligatoire/);
    await onglet.fill("#fEntreprise", "Négoce Durand");
    await onglet.selectOption("#fEtape", "RDV");
    await onglet.fill("#fMontant", "10000");
    await onglet.click("#fEnregistrer");
    await onglet.click('[data-deplacer="prospect-negoce-durand"][data-sens="1"]');
    await onglet.locator('[data-etape="DEMO"] [data-prospect="prospect-negoce-durand"]').waitFor();

    const tuiles = await onglet.textContent(".tuiles");
    assert.match(tuiles, /En cours\s*2/);
    assert.match(tuiles, /Montant en jeu\s*16\s*k€/);
    assert.match(tuiles, /Montant pondéré\s*6\s*650\s*€/, "6 300 × 50 % + 10 000 × 35 %");
    assert.match(await onglet.textContent(".relances"), /Fonderie Martin · Proposition remise · relance prévue le 15\/01\/2020/);

    // Signature, gardée au rechargement, historique daté ; export Excel.
    await onglet.click('[data-ouvrir="prospect-fonderie-martin"]');
    await onglet.selectOption("#fEtape", "SIGNE");
    await onglet.click("#fEnregistrer");
    await onglet.reload({ waitUntil: "networkidle" });
    assert.match(await onglet.textContent(".tuiles"), /Signé\s*6\s*300\s*€\s*un client signé/);
    assert.match(await onglet.textContent(".tuiles"), /Taux de transformation\s*100\s*%/);
    assert.equal(await onglet.locator(".relances").count(), 0, "un signé n'est plus à relancer");
    await onglet.click('[data-ouvrir="prospect-fonderie-martin"]');
    assert.match(await onglet.textContent(".fiche"), /Historique : Proposition remise \S+ → Signé \S+/);
    await onglet.click("#fAnnuler");
    const [excel] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#exporter")]);
    const lignes = (await C.lire(readFileSync(await excel.path()))).feuilles[0].lignes;
    assert.equal(lignes.length, 3);
    assert.deepEqual(lignes.find(l => l[0] === "Négoce Durand").slice(4, 6), ["Démonstration faite", "10000"]);

    await onglet.click('[data-ouvrir="prospect-negoce-durand"]');
    await onglet.click("#fSupprimer");
    await onglet.waitForFunction(() => !document.querySelector('[data-prospect="prospect-negoce-durand"]'));
    assert.deepEqual(erreurs, []);
  } finally {
    await onglet.evaluate(() => { localStorage.removeItem("koob.prospects"); localStorage.removeItem("koob.proposition"); }).catch(() => {});
    await contexte.close();
  }
});

test("le compte rendu de démonstration fait l'e-mail de suite et avance le prospect", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  try {
    await onglet.goto(BASE + "/prospects.html", { waitUntil: "networkidle" });
    await onglet.evaluate(() => { localStorage.removeItem("koob.demo"); localStorage.setItem("koob.prospects", JSON.stringify([{ id: "prospect-fonderie-martin",
      entreprise: "Fonderie Martin", contact: "Monsieur Martin", etape: "RDV", historique: [{ etape: "RDV", le: "2026-12-01" }], creeLe: "2026-12-01", notes: "Salon" }])); });
    await onglet.reload({ waitUntil: "networkidle" });
    await onglet.click('[data-ouvrir="prospect-fonderie-martin"]');
    await onglet.click("#fDemo");
    await onglet.waitForFunction(() => document.querySelector("#corps").textContent.includes("Valeur du stock"));
    assert.equal(await onglet.inputValue("#prospect"), "prospect-fonderie-martin");
    assert.equal(await onglet.inputValue("#entreprise"), "Fonderie Martin");

    // Chiffres de l'exemple chargé, réactions et suite convenue dans l'e-mail.
    await onglet.check('[data-chiffre="DORMANT"]');
    await onglet.uncheck('[data-chiffre="SERVICE"]');
    await onglet.fill("#reactions", "Le surstock des roulements\n- Les dormants");
    await onglet.fill("#suite", "Remise de la proposition");
    await onglet.fill("#suiteLe", "2026-12-22");
    const corps = await onglet.textContent("#corps");
    assert.match(corps, /^Bonjour Monsieur Martin,/);
    assert.match(corps, /- Valeur du stock : [\d,]+ M€/);
    assert.match(corps, /- Stock dormant : \d+ k€ \(10 articles sans mouvement\)/);
    assert.ok(!corps.includes("Taux de service"));
    assert.match(corps, /Ce qui vous a fait réagir :\n- Le surstock des roulements\n- Les dormants/);
    assert.match(corps, /Prochaine étape : Remise de la proposition \(22\/12\/2026\)\./);
    assert.match(await onglet.textContent("#objet"), /^Suite à notre démonstration du \d{2}\/\d{2}\/\d{4} · Fonderie Martin$/);
    assert.match(await onglet.getAttribute("#messagerie", "href"), /^mailto:\?subject=Suite%20%C3%A0%20notre/);

    // Le prospect avance d'une étape, une seule fois ; le compte rendu est gardé.
    await onglet.click("#avancer");
    assert.match(await onglet.textContent("#etat"), /Prospect mis à jour : Démonstration faite · relance le 22\/12\/2026/);
    assert.ok(await onglet.isDisabled("#avancer"));
    const p = await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.prospects"))[0]);
    assert.equal(p.etape, "DEMO");
    assert.equal(p.prochaineAction, "Remise de la proposition");
    assert.match(p.notes, /^Salon\n\nDémonstration du \d{4}-\d{2}-\d{2}\n- Le surstock des roulements/);
    await onglet.reload({ waitUntil: "networkidle" });
    await onglet.waitForFunction(() => document.querySelector("#corps").textContent.includes("Valeur du stock"));
    assert.equal(await onglet.inputValue("#suite"), "Remise de la proposition");
    assert.deepEqual(erreurs, []);
  } finally {
    await onglet.evaluate(() => { localStorage.removeItem("koob.demo"); localStorage.removeItem("koob.prospects"); }).catch(() => {});
    await contexte.close();
  }
});

test("la lettre de mission reprend la proposition : prestations, honoraires, échéancier et clauses", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  try {
    await onglet.goto(BASE + "/lettre-mission.html", { waitUntil: "networkidle" });
    await onglet.evaluate(() => { localStorage.removeItem("koob.proposition"); localStorage.removeItem("koob.lettreMission"); });
    await onglet.reload({ waitUntil: "networkidle" });
    assert.match(await onglet.textContent("#lettre"), /Aucune proposition dans ce navigateur/);

    await onglet.evaluate(() => localStorage.setItem("koob.proposition", JSON.stringify({ client: "Fonderie Martin", auteur: "A. Conseil", tarif: 900, lignes: [
      { libelle: "Diagnostic", jours: 2, forfait: 0, mois: 0, inclus: true },
      { libelle: "Suivi mensuel", jours: 0, forfait: 600, mois: 6, inclus: true },
      { libelle: "Formation", jours: 3, forfait: 0, mois: 0, inclus: false }] })));
    await onglet.reload({ waitUntil: "networkidle" });
    assert.equal(await onglet.inputValue("#client"), "Fonderie Martin");
    assert.equal(await onglet.inputValue("#prestataire"), "A. Conseil");
    const prestations = await onglet.textContent("#prestations");
    assert.ok(prestations.includes("Diagnostic") && prestations.includes("Suivi mensuel") && !prestations.includes("Formation"));
    assert.match(await onglet.textContent("#totalHT"), /^5\s400,00\s€$/);
    assert.match(await onglet.textContent("#totalTTC"), /^6\s480,00\s€$/);

    // Début daté : fin de mission et mois des mensualités ; acompte à 50 % des journées.
    await onglet.fill("#debut", "2027-01-15");
    await onglet.fill("#acompte", "50");
    await onglet.fill("#representant", "Monsieur Martin");
    const lettre = await onglet.textContent("#lettre");
    assert.match(lettre, /La mission commence le 15\/01\/2027 et prend fin le 14\/07\/2027\./);
    assert.match(lettre, /représenté par Monsieur Martin/);
    const echeancier = await onglet.textContent("#echeancier");
    assert.match(echeancier, /Acompte à la signature900,00\s€/);
    assert.match(echeancier, /Solde des journées, à leur réalisation900,00\s€/);
    assert.match(echeancier, /Suivi, mois 6 \(06\/2027\)600,00\s€/);

    // Une clause vidée disparaît, la numérotation suit ; tout se retrouve au rechargement.
    assert.match(lettre, /8\. Résiliation/);
    await onglet.fill("#resiliation", "");
    assert.ok(!(await onglet.textContent("#lettre")).includes("Résiliation"));
    await onglet.reload({ waitUntil: "networkidle" });
    assert.equal(await onglet.inputValue("#debut"), "2027-01-15");
    assert.equal(await onglet.inputValue("#resiliation"), "");
    await onglet.click("#retablir");
    assert.match(await onglet.textContent("#lettre"), /8\. Résiliation/);
    const garde = await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.lettreMission")));
    assert.equal(garde.resiliation, null, "clause proposée, pas recopiée");
    assert.equal(garde.acompte, 0.5);
    assert.deepEqual(erreurs, []);
  } finally {
    await onglet.evaluate(() => { localStorage.removeItem("koob.proposition"); localStorage.removeItem("koob.lettreMission"); }).catch(() => {});
    await contexte.close();
  }
});

test("l'audit 5S note une zone, montre l'avant/après et envoie un critère faible au plan d'actions", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  let actionId = null;
  const noter = async (notes) => { for (const [c, n] of Object.entries(notes)) await onglet.click(`input[name="${c}"][value="${n}"] + span`); };
  try {
    await onglet.goto(BASE + "/audit-5s.html", { waitUntil: "networkidle" });
    await onglet.evaluate(() => localStorage.removeItem("koob.audit5s"));
    await onglet.reload({ waitUntil: "networkidle" });
    assert.match(await onglet.textContent("#zones"), /Aucun audit pour l'instant/);

    // Premier audit : score en direct, « sans objet » ne compte pas, bouton Supprimer masqué.
    await onglet.click("#nouveau");
    assert.ok(!(await onglet.isVisible("#supprimer")));
    await onglet.fill("#zone", "Ligne 1");
    await onglet.fill("#date", "2026-10-01");
    await noter({ S1A: 1, S1B: 1, S2A: 2, S2C: 0 });
    assert.equal((await onglet.textContent('[data-score-pilier="S1"]')).trim(), "25");
    assert.equal((await onglet.textContent('[data-score-pilier="S3"]')).trim(), "—");
    assert.match(await onglet.textContent("#scoreForm"), /^25 \/ 100 À lancer/);
    await onglet.fill("#constats", "Pas d'étiquettes mini/maxi");
    await onglet.click("#enregistrer");
    assert.match(await onglet.textContent("#scoreZone"), /^25$/);

    // Second audit de la même zone : avant/après.
    await onglet.click("#reauditer");
    assert.equal(await onglet.inputValue("#zone"), "Ligne 1");
    await onglet.fill("#date", "2026-12-15");
    await noter({ S1A: 3, S1B: 3, S2A: 4, S2C: 1 });
    await onglet.click("#enregistrer");
    assert.match(await onglet.textContent("#scoreZone"), /^68,8$/);
    assert.match(await onglet.textContent("#ecartZone"), /^\+43,8 pts$/);
    assert.match(await onglet.textContent("#detail"), /depuis le 01\/10\/2026/);

    // Le critère noté 1 devient une action du plan, une seule fois.
    assert.match(await onglet.textContent("#detail"), /1\/4 · Les quantités minimum et maximum sont visibles à l'emplacement/);
    await onglet.click('[data-creer="S2C"]');
    await onglet.waitForSelector('[data-zone-action="S2C"] .etat');
    actionId = await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.audit5s")).audits[1].actions.S2C);
    const action = await (await fetch(BASE + "/api/actions")).json().then(l => l.find(a => a.id === actionId));
    assert.equal(action.titre, "Ligne 1 · Les quantités minimum et maximum sont visibles à l'emplacement");
    assert.equal(action.rituel, "GEMBA");

    // Liste des zones après rechargement.
    await onglet.reload({ waitUntil: "networkidle" });
    const zones = await onglet.textContent("#zones");
    assert.match(zones, /Ligne 1/);
    assert.match(zones, /68,8/);
    assert.match(zones, /\+43,8 pts/);
    assert.deepEqual(erreurs, []);
  } finally {
    if (actionId) await fetch(BASE + "/api/actions/" + actionId, { method: "DELETE" }).catch(() => {});
    await onglet.evaluate(() => localStorage.removeItem("koob.audit5s")).catch(() => {});
    await contexte.close();
  }
});

test("le modèle Excel se télécharge, se remplit et s'importe tel quel, sans extraction", async () => {
  require("../../main/resources/static/classeur.js");
  const C = globalThis.koobClasseur;
  const contexte = await navigateur.newContext({ acceptDownloads: true });
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  try {
    await onglet.goto(BASE + "/import.html", { waitUntil: "networkidle" });
    const [telechargement] = await Promise.all([onglet.waitForEvent("download"), onglet.click("#telechargerModele")]);
    assert.equal(telechargement.suggestedFilename(), "modele-koob.xlsx");
    const vierge = await C.lire(readFileSync(await telechargement.path()));
    assert.deepEqual(vierge.feuilles.map(f => f.nom), ["Lisez-moi", "Articles", "Consommations", "Réceptions"]);

    // Trois articles, douze mois de consommations ; le site laissé vide prend le site par défaut.
    const conso = [[40, 35, 50, 45, 38, 42, 47, 51, 39, 44, 48, 41], [5, 0, 0, 12, 0, 3, 0, 0, 8, 0, 0, 2], [200, 210, 190, 205, 220, 198, 202, 215, 207, 199, 211, 204]];
    const rempli = C.modele(new Date(), {
      articles: [["XL-001", "", "Roulement 6204", "PC", "Roulements", 3.2, 450, 14], ["XL-002", "", "Joint torique", "PC", "Joints", 0.4, 900, 30],
        ["XL-003", "", "Vis M8", "PC", "Visserie", 0.05, 600, 7]],
      consommations: conso.map((q, i) => [`XL-00${i + 1}`, "", ...q]),
    });
    const octets = Buffer.from(await rempli.arrayBuffer());
    await onglet.setInputFiles("#depotModele input", { name: "stock.xlsx", mimeType: "application/octet-stream", buffer: octets });
    await onglet.waitForFunction(() => document.querySelector("#depotModele")?.classList.contains("pret")
      || document.querySelector("#depotModele .erreur"));
    assert.match(await onglet.textContent("#depotModele [data-aide]"), /stock\.xlsx importé · 12 mois de consommations · sans réceptions/);
    const nbMouvements = 2 * conso.flat().filter(q => q).length;
    assert.match(await onglet.textContent("#resultatModele .bilan"), new RegExp(`Articles importés\\s*3\\s*Mouvements importés\\s*${nbMouvements}\\s*Lignes rejetées\\s*0`));
    await onglet.locator("#resultatModele .qualite").waitFor();
    const analyse = await (await fetch(BASE + "/api/analyse")).json();
    assert.deepEqual(analyse.articles.map(a => a.code).sort(), ["XL-001", "XL-002", "XL-003"]);
    assert.ok(analyse.articles.every(a => a.site === "PRINCIPAL"));

    // L'assistant accepte aussi un classeur : chaque dépôt lit la feuille de sa nature.
    await onglet.setInputFiles("#depotARTICLES input", { name: "stock.xlsx", mimeType: "application/octet-stream", buffer: octets });
    await onglet.setInputFiles("#depotMOUVEMENTS input", { name: "stock.xlsx", mimeType: "application/octet-stream", buffer: octets });
    await onglet.waitForFunction(() => !document.querySelector("#vers2").disabled);
    assert.match(await onglet.textContent("#depotARTICLES [data-aide]"), /3 lignes · 10 colonnes/);
    assert.match(await onglet.textContent("#depotMOUVEMENTS [data-aide]"), new RegExp(`${nbMouvements} lignes · 6 colonnes`));
    assert.match(await onglet.textContent("#reconnu"), /Format reconnu : Modèle koob/);
    assert.deepEqual(erreurs, []);
  } finally {
    await fetch(BASE + "/api/imports/exemple", { method: "POST" });
    await contexte.close();
  }
});

test("la proposition chiffre l'accompagnement et son retour sur investissement sur deux pages A4", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  try {
    await onglet.goto(BASE + "/proposition.html", { waitUntil: "networkidle" });
    await onglet.locator("#moisRetour").waitFor();
    assert.equal(await onglet.locator(".page").count(), 2);
    const texte = await onglet.locator("main, body").first().innerText();
    assert.match(texte, /Retour sur investissement|remboursé/i);
    assert.match(texte, /Bon pour accord/i);
    // Offre type : diagnostic, suivi et le module de l'axe prioritaire de l'exemple (terrain et flux).
    const inclus = await onglet.evaluate(() => [...document.querySelectorAll("#rLignes tr")]
      .filter(tr => tr.querySelector("[data-champ=inclus]").checked).map(tr => tr.querySelector("[data-champ=libelle]").value));
    assert.equal(inclus.length, 3, inclus.join(" ; "));
    assert.ok(inclus.some(l => /Gemba/i.test(l)), inclus.join(" ; "));
    assert.ok(await onglet.locator("svg").count() >= 1, "courbe des cumuls");

    // Le tarif journalier et la part du gain retenue refont le chiffrage.
    const cout = await onglet.locator("#coutTotal").innerText();
    await onglet.fill("#rTarif", "1500");
    await onglet.waitForFunction(c => document.querySelector("#coutTotal")?.innerText !== c, cout);
    const retour = await onglet.locator("#moisRetour").innerText();
    await onglet.fill("#rTaux", "5");
    await onglet.waitForFunction(r => document.querySelector("#moisRetour")?.innerText !== r, retour);
    assert.equal(await onglet.evaluate(() => JSON.parse(localStorage.getItem("koob.proposition")).tarif), 1500);

    // À l'impression : deux pages A4, et une marge sous le contenu pour des polices plus larges.
    await onglet.fill("#rTaux", "50");
    await onglet.waitForFunction(r => document.querySelector("#moisRetour")?.innerText === r, retour);
    await onglet.emulateMedia({ media: "print" });
    const mesures = await onglet.evaluate(() => [...document.querySelectorAll(".page")].map(page => {
      const fin = [...page.children].filter(e => !e.classList.contains("pied")).map(e => e.getBoundingClientRect().bottom);
      return { hauteur: page.offsetHeight, contenu: Math.max(...fin) - page.getBoundingClientRect().top,
        pied: page.querySelector(".pied").getBoundingClientRect().top - page.getBoundingClientRect().top };
    }));
    const a4 = 297 * 96 / 25.4;
    for (const m of mesures) {
      assert.ok(m.hauteur <= a4 + 1, `page de ${m.hauteur} px`);
      assert.ok(m.contenu < m.pied - 40, `contenu jusqu'à ${m.contenu} px, pied à ${m.pied} px`);
    }
    await onglet.evaluate(() => localStorage.clear());
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("l'application de bureau prévient d'une nouvelle version, si on le lui demande", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  let verifications = 0;
  // Application de bureau en 0.3.0 ; la 0.4.0 est publiée (réponses du serveur simulées).
  await onglet.route("**/api/version", r => r.fulfill({ json: { actuelle: "0.3.0", verifiable: true, derniere: null, adresse: null, nouvelle: false } }));
  await onglet.route("**/api/version/verifier", r => { verifications++; r.fulfill({ json: {
    actuelle: "0.3.0", verifiable: true, derniere: "0.4.0", adresse: "https://github.com/freaka2/koob/releases/tag/v0.4.0", nouvelle: true } }); });
  try {
    await onglet.goto(BASE + "/qualite.html", { waitUntil: "networkidle" });
    assert.equal(verifications, 0, "rien n'est demandé sans l'accord de l'utilisateur");
    assert.equal(await onglet.locator(".version-bandeau").count(), 0);
    await onglet.locator(".profil-bouton").click();
    await onglet.locator("[data-version-auto]").check();
    await onglet.locator(".version-bandeau").waitFor();
    assert.match(await onglet.locator(".version-bandeau").innerText(), /0\.4\.0[\s\S]*0\.3\.0/);
    assert.match(await onglet.locator("[data-version-message]").innerText(), /0\.4\.0 disponible/);
    // Page suivante : la réponse du jour est gardée, pas de nouvelle demande ; « Masquer » vaut pour cette version.
    await onglet.goto(BASE + "/qualite.html", { waitUntil: "networkidle" });
    await onglet.locator(".version-bandeau").waitFor();
    assert.equal(verifications, 1);
    await onglet.locator(".version-bandeau button").click();
    await onglet.reload({ waitUntil: "networkidle" });
    assert.equal(await onglet.locator(".version-bandeau").count(), 0);
  } finally {
    await contexte.close();
  }
});

test("le lien « Code source (AGPL) » mène au dépôt configuré sur le serveur", async () => {
  const contexte = await navigateur.newContext();
  const onglet = await contexte.newPage();
  const lien = () => onglet.locator(".profils a[data-code-source]").getAttribute("href");
  try {
    // Serveur réel : dépôt par défaut.
    await onglet.goto(BASE + "/qualite.html", { waitUntil: "networkidle" });
    await onglet.locator(".profil-bouton").click();
    assert.equal(await lien(), "https://github.com/freaka2/koob");
    // Forge auto-hébergée (KOOB_CODE_SOURCE) : le menu déjà ouvert suit, comme ceux ouverts ensuite.
    let codeSource = "https://git.koob.example/koob/koob";
    await onglet.route("**/api/version", r => r.fulfill({ json: { actuelle: null, verifiable: false, codeSource } }));
    await onglet.reload({ waitUntil: "networkidle" });
    await onglet.locator(".profil-bouton").click();
    assert.equal(await lien(), codeSource);
    // Une adresse qui n'est pas https n'est jamais reprise.
    codeSource = "javascript:alert(1)";
    await onglet.reload({ waitUntil: "networkidle" });
    await onglet.locator(".profil-bouton").click();
    assert.equal(await lien(), "https://github.com/freaka2/koob");
  } finally {
    await contexte.close();
  }
});

test("sur un téléphone, aucune page ne déborde en largeur", async () => {
  const contexte = await navigateur.newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 1, isMobile: true, hasTouch: true });
  await contexte.addInitScript(() => localStorage.setItem("koob.profil", "tout"));
  const onglet = await contexte.newPage();
  const debordes = [];
  try {
    for (const page of PAGES) {
      await onglet.goto(BASE + "/" + page, { waitUntil: "networkidle" });
      await onglet.waitForTimeout(300);
      const largeur = await onglet.evaluate(() => document.documentElement.scrollWidth);
      if (largeur > 392) debordes.push(`${page} : ${largeur} px`);
    }
    assert.deepEqual(debordes, []);
  } finally {
    await contexte.close();
  }
});

test("la version anglaise traduit les écrans et garde les visites guidées", async () => {
  const contexte = await navigateur.newContext({ viewport: { width: 1400, height: 900 } });
  await contexte.addInitScript(() => { localStorage.setItem("koob.profil", "tout"); if (!sessionStorage.getItem("fr")) localStorage.setItem("koob.langue", "en"); });
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  try {
    for (const page of PAGES) {
      await onglet.goto(BASE + "/" + page, { waitUntil: "networkidle" });
      assert.equal(await onglet.evaluate(() => document.documentElement.lang), "en", page);
    }
    await onglet.goto(BASE + "/", { waitUntil: "networkidle" });
    await onglet.locator("text=Overstock identified").first().waitFor();
    assert.match(await onglet.locator("header nav").innerText(), /Dashboard[\s\S]*Operations[\s\S]*Decisions/);
    // La note de méthode a sa version anglaise, avec les mêmes ancres que la française.
    await onglet.goto(BASE + "/methode.html#stock-de-securite", { waitUntil: "networkidle" });
    assert.equal(await onglet.locator("#stock-de-securite").innerText(), "Safety stock");
    // Les visites repèrent les blocs par leur titre français : elles marchent aussi en anglais.
    await onglet.goto(BASE + "/?visite", { waitUntil: "networkidle" });
    await onglet.locator(".visite-bulle h3").waitFor();
    for (let i = 0; i < 3; i++) {
      await onglet.locator(".visite-halo:not(.sans-cible)").first().waitFor({ timeout: 5000 });
      const titre = await onglet.locator(".visite-bulle h3").innerText();
      await onglet.click(".visite-bulle [data-action=suivant]");
      await onglet.waitForFunction(t => document.querySelector(".visite-bulle h3")?.textContent !== t, titre);
    }
    // Retour au français depuis le menu des profils.
    await onglet.goto(BASE + "/qualite.html", { waitUntil: "networkidle" });
    await onglet.evaluate(() => { sessionStorage.setItem("fr", "1"); sessionStorage.removeItem("koob.visite"); });
    await onglet.locator(".profil-bouton").click();
    await Promise.all([onglet.waitForEvent("load"), onglet.locator("[data-langue]").click()]);
    await onglet.waitForLoadState("networkidle");
    assert.equal(await onglet.evaluate(() => document.documentElement.lang), "fr");
    assert.match(await onglet.locator("header nav").innerText(), /Tableau de bord/);
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

test("la visite guidée se déroule de bout en bout", async () => {
  const contexte = await navigateur.newContext({ viewport: { width: 1400, height: 900 } });
  const onglet = await contexte.newPage();
  const erreurs = [];
  onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
  onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
  const titre = () => onglet.locator(".visite-bulle h3").innerText();
  const attendreTitre = async attendu => {
    for (let i = 0; i < 40 && (await titre()) !== attendu; i++) await onglet.waitForTimeout(250);
    assert.equal(await titre(), attendu);
  };
  const suivant = () => onglet.click(".visite-bulle [data-action=suivant]");
  try {
    await onglet.goto(BASE + "/?visite", { waitUntil: "networkidle" });
    await attendreTitre("L'argent qui dort");
    assert.match(await onglet.locator(".visite-bulle p").innerText(), /€/, "chiffres de l'analyse absents");
    await suivant();
    await attendreTitre("Ce que l'on gagne à agir");
    await suivant();
    // Étapes « à faire » : la visite avance seule après le geste.
    await attendreTitre("Où est le surstock ?");
    await onglet.locator("#matrice .cellule").first().click();
    await attendreTitre("Les références à traiter");
    await onglet.locator("#corpsTop tr[data-i]").first().click();
    await attendreTitre("Une référence à la loupe");
    await suivant();
    await attendreTitre("Et si… ?");
    assert.equal(await onglet.locator("#tiroirArticle.ouvert").count(), 0, "la fiche devait se fermer");
    await onglet.locator("#sCout").evaluate(e => { e.value = 150; e.dispatchEvent(new Event("change")); });
    await attendreTitre("Le chiffre a bougé");
    await suivant();
    await attendreTitre("Passer à l'action");
    await suivant();
    await attendreTitre("C'est tout");
    // L'étape est gardée pour l'onglet : un rechargement reprend la visite.
    await onglet.reload({ waitUntil: "networkidle" });
    await attendreTitre("C'est tout");
    await onglet.click(".visite-bulle [data-action=recommencer]");
    await attendreTitre("L'argent qui dort");
    await onglet.click(".visite-bulle [data-action=fermer]");
    assert.equal(await onglet.locator(".visite-bulle").count(), 0);
    assert.deepEqual(erreurs, []);
  } finally {
    await contexte.close();
  }
});

// Chaque visite par profil, de bout en bout : chaque étape doit trouver sa zone sur son écran.
for (const profil of ["direction", "supply", "appro", "logistique", "reseau", "donnees", "consultant"]) {
  test(`la visite ${profil} trouve chacune de ses étapes`, async () => {
    const contexte = await navigateur.newContext({ viewport: { width: 1400, height: 900 } });
    const onglet = await contexte.newPage();
    const erreurs = [];
    onglet.on("pageerror", e => erreurs.push("JavaScript : " + e.message));
    onglet.on("console", m => { if (m.type() === "error") erreurs.push("Console : " + m.text()); });
    // Lecture tolérante : la page peut être en train d'en ouvrir une autre.
    const lire = async () => {
      try {
        return await onglet.evaluate(() => ({
          titre: document.querySelector(".visite-bulle h3")?.textContent,
          compteur: document.querySelector(".visite-bulle .compteur")?.textContent,
          eclaire: !!document.querySelector(".visite-halo:not(.sans-cible)"),
        }));
      } catch (_) { return {}; }
    };
    try {
      await onglet.goto(BASE + "/", { waitUntil: "networkidle" });
      await onglet.evaluate(() => localStorage.setItem("koob.profil", "tout"));
      const premiere = await onglet.evaluate(id => {
        const e = window.koobVisite.VISITES[id].etapes;
        const x = e.find(x => x.cible !== "#btnExemple");
        return x.page + (x.vue || "");
      }, profil);
      await onglet.goto(`${BASE}${premiere.replace(/(#.*)?$/, `?visite=${profil}$1`)}`, { waitUntil: "networkidle" });
      const vus = [];
      for (let n = 0; n < 20; n++) {
        let etat = {};
        for (let i = 0; i < 60; i++) {
          etat = await lire();
          if (etat.titre && etat.titre !== vus.at(-1) && (etat.eclaire || /terminée/.test(etat.compteur))) break;
          await onglet.waitForTimeout(250);
        }
        assert.ok(etat.titre && etat.titre !== vus.at(-1), `visite ${profil} bloquée après « ${vus.at(-1)} »`);
        if (/terminée/.test(etat.compteur)) break;
        assert.ok(etat.eclaire, `visite ${profil} : zone introuvable pour « ${etat.titre} »`);
        vus.push(etat.titre);
        await onglet.click(".visite-bulle [data-action=suivant]");
      }
      assert.ok(vus.length >= 4, `visite ${profil} trop courte : ${vus.join(", ")}`);
      assert.deepEqual(erreurs, []);
    } finally {
      await contexte.close();
    }
  });
}
