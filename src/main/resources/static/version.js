// Nouvelle version disponible (application de bureau seulement). Rien n'est demandé à la forge tant que l'utilisateur
// n'a pas coché « Prévenir des nouvelles versions » dans le menu des profils ; ensuite, au plus une demande par jour.
// Le serveur connaît la version installée (-Dkoob.version, posé par l'installateur) et fait la requête lui-même.
(() => {
  "use strict";
  const CLE_AUTO = "koob.versionAuto", CLE_VUE = "koob.versionVue", CLE_IGNOREE = "koob.versionIgnoree";
  const JOUR = 24 * 3600 * 1000;
  let etat = null;

  const lire = cle => { try { return localStorage.getItem(cle); } catch (_) { return null; } };
  const ecrire = (cle, v) => { try { v == null ? localStorage.removeItem(cle) : localStorage.setItem(cle, v); } catch (_) {} };
  const lireJson = cle => { try { return JSON.parse(lire(cle)); } catch (_) { return null; } };
  const esc = s => String(s ?? "").replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));

  function style() {
    if (document.getElementById("style-version")) return;
    const s = document.createElement("style");
    s.id = "style-version";
    s.textContent = `
.version-bandeau { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; margin: 12px 32px 0; padding: 10px 14px; border-radius: 10px; background: var(--accent-doux, #e8eeff); color: var(--texte, #16181d); font-size: 13.5px; }
.version-bandeau a { font-weight: 600; }
.version-bandeau button { margin-left: auto; font: inherit; font-size: 12.5px; padding: 4px 10px; border-radius: 8px; border: 1px solid var(--trait, #e3e6eb); background: var(--carte, #fff); color: var(--texte, #16181d); cursor: pointer; }
.version-reglage { display: inline-flex; align-items: center; gap: 6px; font-size: 13px; color: var(--texte, #16181d); cursor: pointer; }
.version-reglage small, .version-message { color: var(--doux, #5d6470); font-size: 12px; }
@media print { .version-bandeau { display: none !important; } }`;
    document.head.appendChild(s);
  }

  /** Bandeau sous l'en-tête, si la dernière version vue est plus récente et n'a pas été masquée. */
  function afficher(vue) {
    document.querySelector(".version-bandeau")?.remove();
    if (!vue?.nouvelle || !vue.adresse || lire(CLE_IGNOREE) === vue.derniere) return;
    style();
    const b = document.createElement("div");
    b.className = "version-bandeau";
    b.setAttribute("role", "status");
    b.innerHTML = `<span>Nouvelle version de koob : <b>${esc(vue.derniere)}</b> (vous avez la ${esc(vue.actuelle)}).</span>
      <a href="${esc(vue.adresse)}" target="_blank" rel="noopener">Télécharger</a>
      <button type="button" title="Ne plus afficher ce message pour la version ${esc(vue.derniere)}">Masquer</button>`;
    b.querySelector("button").onclick = () => { ecrire(CLE_IGNOREE, vue.derniere); b.remove(); };
    const ancre = document.querySelector(".parcours") || document.querySelector("header");
    if (ancre) ancre.after(b); else document.body.prepend(b);
  }

  /** Demande au serveur de comparer à la dernière version publiée ; garde la réponse un jour. */
  async function verifier() {
    let reponse = null;
    try {
      const r = await fetch("/api/version/verifier", { method: "POST" });
      if (r.ok) reponse = await r.json();
    } catch (_) { /* hors ligne : on réessaiera plus tard */ }
    if (reponse?.derniere) {
      const vue = { le: Date.now(), actuelle: reponse.actuelle, derniere: reponse.derniere, adresse: reponse.adresse, nouvelle: reponse.nouvelle };
      ecrire(CLE_VUE, JSON.stringify(vue));
      afficher(vue);
    }
    return reponse;
  }

  /** Case à cocher du menu des profils ; vide hors application de bureau. */
  function reglage() {
    if (!etat?.verifiable) return "";
    return `<label class="version-reglage" title="koob ${esc(etat.actuelle)} : une demande par jour au plus au site des versions, sans aucune de vos données">
      <input type="checkbox" data-version-auto ${lire(CLE_AUTO) === "1" ? "checked" : ""}> Prévenir des nouvelles versions</label>
      <span class="version-message" data-version-message></span>`;
  }

  document.addEventListener("change", async e => {
    const caseVersion = e.target.closest?.("[data-version-auto]");
    if (!caseVersion) return;
    const message = caseVersion.closest(".bas, div, section")?.querySelector("[data-version-message]");
    ecrire(CLE_AUTO, caseVersion.checked ? "1" : null);
    if (!caseVersion.checked) { if (message) message.textContent = ""; return; }
    if (message) message.textContent = "Vérification…";
    const r = await verifier();
    if (!message) return;
    message.textContent = !r?.derniere ? "Site des versions injoignable pour l'instant : nouvel essai demain."
      : r.nouvelle ? `Version ${r.derniere} disponible.` : `Vous avez la dernière version (${r.actuelle}).`;
  });

  /** Dépôt du code source (KOOB_CODE_SOURCE côté serveur) ; seulement une adresse https. */
  const codeSource = () => /^https:\/\/[^\s"'<>`]+$/.test(etat?.codeSource ?? "") ? etat.codeSource : null;

  /** Liens « Code source (AGPL) » déjà affichés : vers le dépôt configuré. */
  function lierCodeSource() {
    const adresse = codeSource();
    if (adresse) document.querySelectorAll("a[data-code-source]").forEach(a => { a.href = adresse; });
  }

  async function demarrer() {
    try {
      const r = await fetch("/api/version");
      if (r.ok) etat = await r.json();
    } catch (_) { /* pas de serveur : rien à proposer */ }
    lierCodeSource();
    if (!etat?.verifiable) return;
    // La case apparaît aussi dans un menu des profils déjà ouvert.
    const bas = document.querySelector(".profils .bas");
    if (bas && !bas.querySelector("[data-version-auto]")) bas.insertAdjacentHTML("beforeend", reglage());
    if (lire(CLE_AUTO) !== "1") return;
    const vue = lireJson(CLE_VUE);
    if (!vue || vue.actuelle !== etat.actuelle || Date.now() - vue.le > JOUR) await verifier();
    else afficher(vue);
  }

  window.koobVersion = { reglage, verifier, etat: () => etat, codeSource };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", demarrer);
  else demarrer();
})();
