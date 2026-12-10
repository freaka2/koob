"use strict";
/*
 * Version hébergée : chaque appel à l'API porte la clé de l'espace de travail du visiteur.
 * La clé arrive dans le lien d'accès après « #k= » : cette partie de l'adresse n'est jamais envoyée au serveur
 * (ni journalisée) ; elle est gardée dans ce navigateur jusqu'à « Quitter ». Sur le poste local, rien ne change.
 */
(function () {
  const CLE = "koob.acces";
  /** Clé de pseudonymisation : après « &p= » dans le lien, elle ne quitte jamais ce navigateur. */
  const CLE_PSEUDO = "koob.pseudo";
  const lu = nom => location.hash.match(new RegExp("(?:^#|&)" + nom + "=([A-Za-z0-9._-]+)"));
  const m = lu("k");
  if (m) {
    const p = lu("p");
    try {
      localStorage.setItem(CLE, m[1]);
      p ? localStorage.setItem(CLE_PSEUDO, p[1]) : localStorage.removeItem(CLE_PSEUDO);
    } catch (_) {}
    history.replaceState(null, "", location.pathname + location.search);
  }
  // Lien collé dans un onglet déjà ouvert sur la même page : seul le « # » change, rien n'est rechargé.
  window.addEventListener("hashchange", () => { if (lu("k")) location.reload(); });
  const lire = cle => { try { return localStorage.getItem(cle); } catch (_) { return null; } };
  const jeton = () => lire(CLE);
  const clePseudo = () => lire(CLE_PSEUDO);
  const fetchOrigine = window.fetch.bind(window);
  const chemin = url => { const u = typeof url === "string" ? url : url.url; return u.startsWith(location.origin) ? u.slice(location.origin.length) : u; };
  const versApi = url => chemin(url).startsWith("/api/");
  const publique = p => ["/espace.html", "/admin.html", "/methode.html", "/confidentialite.html"].includes(p);

  // ---- Pseudonymisation (espaces dont le lien porte une clé « p ») ----

  const A = window.koobAnonymisation;
  const ROUTE_TABLE = "/api/espace/correspondances";
  /** Champs des mappings dont la colonne identifie l'entreprise. */
  const CHAMPS_SENSIBLES = { ARTICLE_CODE: "article", MOUVEMENT_ARTICLE: "article", ARTICLE_DESIGNATION: "designation",
    ARTICLE_FAMILLE: "famille" };
  /** Champs du formulaire d'import des réceptions qui désignent une colonne sensible. */
  const CHAMPS_RECEPTION = { ARTICLE: "article", FOURNISSEUR: "fournisseur", COMMANDE: "commande" };
  let pseudo = null;            // { pseudonyme, table, inverse } une fois prêt
  let preparation = null;
  let file = Promise.resolve(); // les envois qui modifient la table passent un par un

  const avecCle = options => {
    const entetes = new Headers(options.headers || {});
    if (!entetes.has("X-Koob-Acces")) entetes.set("X-Koob-Acces", jeton());
    return { ...options, headers: entetes };
  };

  function preparer() {
    if (!A || !clePseudo() || !jeton()) return Promise.resolve(null);
    return preparation ??= (async () => {
      const cle = A.deB64url(clePseudo());
      const r = await fetchOrigine(ROUTE_TABLE, avecCle({}));
      let table = new Map();
      if (r.status === 200) {
        try { table = await A.dechiffrerTable(new Uint8Array(await r.arrayBuffer()), cle); }
        catch (_) { throw new Error("La clé de pseudonymisation de ce lien ne correspond pas à cet espace : utilisez le lien complet reçu à la création."); }
      } else if (!r.ok) throw new Error("Table de correspondance illisible (" + r.status + ")");
      const inverse = new Map([...table].map(([p, v]) => [v, p]));
      pseudo = { cle, pseudonyme: await A.pseudonymiseur(cle), table, inverse };
      return pseudo;
    })();
  }

  /** En-têtes sensibles en plus des synonymes connus, d'après les mappings (tous, ou celui choisi pour l'import). */
  async function colonnesDesMappings(idMapping) {
    const r = await fetchOrigine(idMapping ? "/api/mappings/" + encodeURIComponent(idMapping) : "/api/mappings", avecCle({}));
    if (!r.ok) return {};
    const mappings = [].concat(await r.json());
    const sup = {};
    for (const mp of mappings) for (const [champ, def] of Object.entries(mp.champs || {})) {
      const nature = CHAMPS_SENSIBLES[champ];
      if (nature && def && def.colonne) (sup[nature] ??= []).push(def.colonne);
    }
    return sup;
  }

  /** Pseudonymise les fichiers d'un envoi, puis confie au serveur la table mise à jour, chiffrée, avant l'envoi. */
  async function pseudonymiserEnvoi(url, donnees) {
    const p = await preparer();
    const route = chemin(url).split("?")[0];
    const sup = route === "/api/imports" ? await colonnesDesMappings(donnees.get("mapping"))
      : route.endsWith("/mappings/apercu") ? await colonnesDesMappings(null) : {};
    for (const [champ, nature] of Object.entries(CHAMPS_RECEPTION)) {
      const colonne = donnees.get(champ);
      if (typeof colonne === "string" && colonne) (sup[nature] ??= []).push(colonne);
    }
    const sortie = new FormData();
    const nouvelles = new Map();
    for (const [nom, valeur] of donnees.entries()) {
      if (valeur instanceof File) {
        const r = await A.pseudonymiserFichier(valeur, p.pseudonyme, sup);
        for (const [z, v] of r.correspondances) if (!p.table.has(z) && !nouvelles.has(z)) nouvelles.set(z, v);
        sortie.append(nom, r.fichier, valeur.name);
      } else sortie.append(nom, valeur);
    }
    if (nouvelles.size) {
      const table = new Map([...p.table, ...nouvelles]);
      const r = await fetchOrigine(ROUTE_TABLE, avecCle({ method: "PUT",
        headers: { "Content-Type": "application/octet-stream" }, body: await A.chiffrerTable(table, p.cle) }));
      if (!r.ok) throw new Error("Enregistrement de la table de correspondance impossible (" + r.status + ")");
      p.table = table;
      for (const [z, v] of nouvelles) p.inverse.set(v, z);
    }
    return sortie;
  }

  /** Les réponses du serveur parlent en pseudonymes : on remet les vraies valeurs avant que la page ne les lise. */
  async function reidentifier(r, p) {
    const type = r.headers.get("Content-Type") || "";
    const json = type.includes("json"), csv = /text\/(csv|plain)/.test(type);
    if (!p.table.size || r.status === 204 || !(json || csv)) return r;
    const texte = await r.text();
    const entetes = new Headers(r.headers);
    entetes.delete("Content-Length");
    const corps = json ? A.reidentifierJson(texte, p.table) : A.reidentifierCsv(texte, p.table);
    return new Response(corps, { status: r.status, statusText: r.statusText, headers: entetes });
  }

  const avecFichiers = options => options.body instanceof FormData && [...options.body.values()].some(v => v instanceof File);

  /** Espace sans pseudonymisation : les fichiers partent tout de même compressés (5 à 10 fois moins lourds). */
  async function compresserEnvoi(donnees) {
    const sortie = new FormData();
    for (const [nom, valeur] of donnees.entries()) {
      if (valeur instanceof File) sortie.append(nom, await A.compresser(valeur), valeur.name);
      else sortie.append(nom, valeur);
    }
    return sortie;
  }

  async function appelPseudonymise(url, options) {
    const p = await preparer();
    if (!p && A && avecFichiers(options)) return fetchOrigine(url, { ...options, body: await compresserEnvoi(options.body) });
    if (!p || chemin(url).startsWith(ROUTE_TABLE)) return fetchOrigine(url, options);
    if (avecFichiers(options)) {
      const envoi = file.then(async () => fetchOrigine(url, { ...options, body: await pseudonymiserEnvoi(url, options.body) }));
      file = envoi.catch(() => {});
      return reidentifier(await envoi, p);
    }
    // Valeurs réelles renvoyées par la page (taux par article, affectations, décisions…) ; les mappings parlent
    // d'en-têtes de colonnes, pas de valeurs : ils restent tels quels.
    if (typeof options.body === "string" && !chemin(url).startsWith("/api/mappings")) {
      try { options = { ...options, body: JSON.stringify(A.versPseudonymes(JSON.parse(options.body), p.inverse)) }; } catch (_) {}
    }
    return reidentifier(await fetchOrigine(url, options), p);
  }

  window.fetch = async (url, options = {}) => {
    if (!versApi(url) || !jeton()) return fetchOrigine(url, options);
    options = avecCle(options);
    const r = await appelPseudonymise(url, options);
    if (r.status === 401 && !publique(location.pathname)) {
      location.href = "/espace.html?retour=" + encodeURIComponent(location.pathname);
    }
    return r;
  };

  let etat = null;
  const etatHebergement = async () => etat ??= await fetchOrigine("/api/hebergement").then(r => r.json()).catch(() => ({ actif: false }));

  const SUJET_CONTACT = "Demande de code d'essai koob";
  const CORPS_CONTACT = "Bonjour,\n\nJe souhaite essayer koob avec mes propres extractions.\n\n"
    + "Société :\nERP utilisé :\nNombre approximatif d'articles :\n\nMerci.\n";

  /** Lien « Demander un code d'essai » : mail pré-rempli, ou formulaire en ligne ; nul si aucun contact n'est configuré. */
  function lienContact(contact) {
    if (!contact) return null;
    const a = document.createElement("a");
    a.className = "bouton primaire";
    a.textContent = "Demander un code d'essai";
    if (/^https:\/\//.test(contact)) {
      a.href = contact; a.target = "_blank"; a.rel = "noopener";
    } else {
      a.href = `mailto:${contact}?subject=${encodeURIComponent(SUJET_CONTACT)}&body=${encodeURIComponent(CORPS_CONTACT)}`;
    }
    return a;
  }

  /** Une cellule qui commence par =, +, -, @ serait exécutée comme une formule par Excel. */
  window.neutraliserCsv = t => /^[=+\-@\t\r]/.test(t) && !/^-\d[\d\s.,]*$/.test(t) ? "'" + t : t;

  window.koobEspace = {
    jeton,
    clePseudo,
    /** Lien d'accès complet : clé de l'espace et, s'il y en a une, clé de pseudonymisation. */
    lien: (j = jeton(), p = clePseudo()) => `${location.origin}/#k=${j}` + (p ? `&p=${p}` : ""),
    enregistrer(j, p = null) {
      localStorage.setItem(CLE, j);
      p ? localStorage.setItem(CLE_PSEUDO, p) : localStorage.removeItem(CLE_PSEUDO);
    },
    quitter() { try { localStorage.removeItem(CLE); localStorage.removeItem(CLE_PSEUDO); } catch (_) {} location.href = "/espace.html"; },
    /** Vrai si les fichiers de cet espace sont pseudonymisés dans le navigateur. */
    pseudonymise: () => !!(A && clePseudo()),
    etat: etatHebergement,
    lienContact,
    /** Télécharge une réponse de l'API (les liens simples ne porteraient pas la clé). */
    async telecharger(url, nomParDefaut, options) {
      const r = await fetch(url, options);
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
    if (e.contact) bandeauDemo(header, e.contact);
    if (clePseudo()) {
      lien.textContent = "Mon espace 🔒";
      lien.title += " · Références pseudonymisées dans ce navigateur avant l'envoi";
      preparer().catch(e => alerter(header, e.message));
    } else {
      const r = await fetchOrigine(ROUTE_TABLE, avecCle({})).catch(() => null);
      if (r && r.status === 200) alerter(header, "Les références de cet espace sont pseudonymisées : ouvrez le lien complet "
        + "reçu à la création (il contient « &p= ») pour retrouver les vrais libellés.");
    }
  });

  /** Dans un espace de démonstration : rappel discret de la façon d'obtenir un code d'essai. */
  async function bandeauDemo(header, contact) {
    const r = await fetchOrigine("/api/espace", avecCle({})).catch(() => null);
    if (!r || !r.ok) return;
    const espace = await r.json().catch(() => null);
    if (!espace || !espace.demonstration) return;
    const div = document.createElement("div");
    div.className = "bandeau-demo";
    div.style.cssText = "display:flex;flex-wrap:wrap;gap:8px 16px;align-items:center;justify-content:center;"
      + "padding:8px 16px;background:var(--alerte-doux);border-bottom:1px solid var(--trait)";
    const texte = document.createElement("span");
    texte.textContent = "Démonstration sur l'exemple fourni. Pour analyser vos propres extractions :";
    div.append(texte, lienContact(contact));
    header.after(div);
  }

  function alerter(header, texte) {
    const p = document.createElement("p");
    p.className = "erreur";
    p.textContent = texte;
    p.setAttribute("role", "alert");
    p.style.cssText = "margin:8px 16px;padding:8px 12px;border:1px solid currentColor;border-radius:8px";
    header.after(p);
  }
})();
