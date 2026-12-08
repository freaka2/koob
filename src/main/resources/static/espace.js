"use strict";
/*
 * Version hébergée : chaque appel à l'API porte la clé de l'espace de travail du visiteur.
 * La clé arrive dans le lien d'accès après « #k= » : cette partie de l'adresse n'est jamais envoyée au serveur
 * (ni journalisée) ; elle est gardée dans ce navigateur jusqu'à « Quitter ». Sur le poste local, rien ne change.
 */
(function () {
  const CLE = "koob.acces";
  const m = location.hash.match(/(?:^#|&)k=([A-Za-z0-9._-]+)/);
  if (m) {
    try { localStorage.setItem(CLE, m[1]); } catch (_) {}
    history.replaceState(null, "", location.pathname + location.search);
  }
  const jeton = () => { try { return localStorage.getItem(CLE); } catch (_) { return null; } };
  const fetchOrigine = window.fetch.bind(window);
  const versApi = url => { const u = typeof url === "string" ? url : url.url; return u.startsWith("/api/") || u.startsWith(location.origin + "/api/"); };
  const publique = p => ["/espace.html", "/admin.html", "/methode.html", "/confidentialite.html"].includes(p);

  window.fetch = async (url, options = {}) => {
    if (versApi(url) && jeton()) {
      const entetes = new Headers(options.headers || {});
      if (!entetes.has("X-Koob-Acces")) entetes.set("X-Koob-Acces", jeton());
      options = { ...options, headers: entetes };
    }
    const r = await fetchOrigine(url, options);
    if (r.status === 401 && versApi(url) && !publique(location.pathname)) {
      location.href = "/espace.html?retour=" + encodeURIComponent(location.pathname);
    }
    return r;
  };

  let etat = null;
  const etatHebergement = async () => etat ??= await fetchOrigine("/api/hebergement").then(r => r.json()).catch(() => ({ actif: false }));

  /** Une cellule qui commence par =, +, -, @ serait exécutée comme une formule par Excel. */
  window.neutraliserCsv = t => /^[=+\-@\t\r]/.test(t) && !/^-\d[\d\s.,]*$/.test(t) ? "'" + t : t;

  window.koobEspace = {
    jeton,
    enregistrer(j) { localStorage.setItem(CLE, j); },
    quitter() { try { localStorage.removeItem(CLE); } catch (_) {} location.href = "/espace.html"; },
    etat: etatHebergement,
    /** Télécharge une réponse de l'API (les liens simples ne porteraient pas la clé). */
    async telecharger(url, nomParDefaut) {
      const r = await fetch(url);
      if (!r.ok) { let msg = r.status + " " + r.statusText; try { const j = await r.json(); msg = j.detail || msg; } catch (_) {} throw new Error(msg); }
      const dispo = r.headers.get("Content-Disposition") || "";
      const nom = (dispo.match(/filename\*?=(?:UTF-8'')?"?([^";]+)"?/i) || [])[1];
      const a = document.createElement("a");
      a.href = URL.createObjectURL(await r.blob());
      a.download = nom ? decodeURIComponent(nom) : nomParDefaut;
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(a.href), 1000);
    }
  };

  document.addEventListener("DOMContentLoaded", async () => {
    const e = await etatHebergement();
    if (!e.actif || publique(location.pathname)) return;
    if (!jeton()) { location.href = "/espace.html?retour=" + encodeURIComponent(location.pathname); return; }
    const header = document.querySelector("header");
    if (!header) return;
    const lien = document.createElement("a");
    lien.href = "/espace.html";
    lien.textContent = "Mon espace";
    lien.title = "Clé d'accès, durée de conservation, suppression des données";
    lien.style.cssText = "margin-left:8px;padding:6px 12px;border-radius:8px;border:1px solid var(--trait);text-decoration:none;color:inherit;white-space:nowrap";
    header.appendChild(lien);
  });
})();
