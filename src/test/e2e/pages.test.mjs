// Tests de bout en bout dans un vrai navigateur (Chromium, via Playwright) : l'application est lancée en mode
// poste local, l'exemple fourni est chargé, puis chaque page est ouverte. Une page échoue si elle lève une erreur
// JavaScript, écrit une erreur dans la console, reçoit une erreur serveur (5xx) de l'API ou reste vide.
//
//   mvn -B package -DskipTests
//   node --test 'src/test/e2e/*.test.mjs'
//
// Variables : KOOB_JAR (chemin du jar, sinon target/koob-*.jar), KOOB_PORT (8181 par défaut).

import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { mkdtempSync, readdirSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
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
  serveur = spawn("java", [`-Duser.home=${dossier}`, "-jar", jar(), `--server.port=${PORT}`],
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
