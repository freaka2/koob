/*
 * Périmètre fournisseurs : n'analyser que les articles de certains fournisseurs (par exemple ceux d'un
 * approvisionneur). Le fournisseur d'un article est son fournisseur principal, celui qui en a livré le plus de
 * lignes dans les réceptions d'achat. Le choix est enregistré dans les paramètres de l'analyse
 * (« koob.parametres ») : il vaut pour le tableau de bord, le pilotage et les décisions.
 */
(() => {
  const CLE_PARAMS = "koob.parametres";
  const SANS = "";
  const esc = s => String(s ?? "").replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
  const keur = v => (Math.abs(v) >= 10000 ? Math.round(v / 1000).toLocaleString("fr-FR") + " k€"
    : Math.round(v).toLocaleString("fr-FR") + " €");
  const nom = f => f === SANS ? "(sans réception d'achat)" : f;

  function style() {
    if (document.getElementById("style-perimetre")) return;
    const s = document.createElement("style");
    s.id = "style-perimetre";
    s.textContent = `
.perimetre { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; margin: 0 0 14px; font-size: 13px; }
.perimetre .etiquette { color: var(--doux, #5d6470); }
.perimetre .valeur { font-weight: 600; }
.perimetre .actif { background: var(--accent-doux, #e8eeff); color: var(--accent, #2f5bea); border-radius: 8px; padding: 3px 10px; }
.perimetre button, .panneau-perimetre button { font: inherit; font-size: 13px; border: 1px solid var(--trait, #e3e6eb);
  background: var(--carte, #fff); color: var(--texte, #16181d); border-radius: 8px; padding: 4px 10px; cursor: pointer; }
.perimetre button.lien { border: 0; background: transparent; color: var(--accent, #2f5bea); padding: 0; }
.panneau-perimetre { flex-basis: 100%; border: 1px solid var(--trait, #e3e6eb); background: var(--carte, #fff);
  border-radius: 10px; padding: 12px 14px; }
.panneau-perimetre .outils { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-bottom: 8px; }
.panneau-perimetre input[type=search] { font: inherit; font-size: 13px; padding: 5px 8px; border: 1px solid var(--trait, #e3e6eb);
  border-radius: 8px; background: var(--fond, #f4f5f7); color: inherit; min-width: 220px; }
.panneau-perimetre .liste { max-height: 320px; overflow-y: auto; border-top: 1px solid var(--trait, #e3e6eb); }
.panneau-perimetre label { display: grid; grid-template-columns: 20px 1fr auto auto; gap: 10px; align-items: center;
  padding: 5px 2px; border-bottom: 1px solid var(--trait, #e3e6eb); cursor: pointer; }
.panneau-perimetre label span.n { color: var(--doux, #5d6470); text-align: right; font-variant-numeric: tabular-nums; }
.panneau-perimetre .pied { display: flex; gap: 8px; align-items: center; margin-top: 10px; }
.panneau-perimetre .pied .resume { color: var(--doux, #5d6470); margin-right: auto; }
.panneau-perimetre button.primaire { background: var(--accent, #2f5bea); color: #fff; border-color: transparent; }
@media print { .perimetre button, .panneau-perimetre { display: none !important; } }`;
    document.head.appendChild(s);
  }

  /**
   * Affiche le périmètre en tête de {@code conteneur}.
   * @param perimetre  « perimetre » du résultat d'analyse : retenus, disponibles, nbArticlesTotal
   * @param parametres paramètres de l'analyse affichée, repris tels quels avec le nouveau périmètre
   */
  function monter(conteneur, perimetre, parametres) {
    if (!conteneur || !perimetre) return;
    style();
    conteneur.querySelector(".perimetre")?.remove();
    const retenus = perimetre.retenus || [];
    const dispo = perimetre.disponibles || [];
    const avecFournisseurs = dispo.some(f => f.fournisseur !== SANS);
    const nbRetenus = dispo.filter(f => retenus.includes(f.fournisseur)).reduce((t, f) => t + f.nbArticles, 0);

    const bloc = document.createElement("div");
    bloc.className = "perimetre";
    if (!retenus.length) {
      bloc.innerHTML = `<span class="etiquette">Périmètre :</span><span class="valeur">tous les fournisseurs</span>
        ${avecFournisseurs ? `<button type="button" data-ouvrir>Filtrer par fournisseur…</button>`
          : `<span class="etiquette">· pour filtrer par fournisseur, <a href="/donnees.html#receptions">chargez les réceptions d'achat</a></span>`}`;
    } else {
      const noms = retenus.map(nom);
      const libelle = noms.length <= 3 ? noms.join(", ") : `${noms.slice(0, 2).join(", ")} et ${noms.length - 2} autres`;
      bloc.innerHTML = `<span class="etiquette">Périmètre :</span>
        <span class="actif"><b>${esc(libelle)}</b> · ${nbRetenus} réf. sur ${perimetre.nbArticlesTotal}</span>
        <button type="button" data-ouvrir>Modifier…</button>
        <button type="button" class="lien" data-retirer>Revenir à tous les fournisseurs</button>`;
    }
    conteneur.prepend(bloc);
    bloc.querySelector("[data-ouvrir]")?.addEventListener("click", () => panneau(bloc, perimetre, parametres));
    bloc.querySelector("[data-retirer]")?.addEventListener("click", () => appliquer(parametres, []));
  }

  function panneau(bloc, perimetre, parametres) {
    const ouvert = bloc.querySelector(".panneau-perimetre");
    if (ouvert) { ouvert.remove(); return; }
    const retenus = new Set(perimetre.retenus || []);
    const dispo = perimetre.disponibles;
    const p = document.createElement("div");
    p.className = "panneau-perimetre";
    p.innerHTML = `<div class="outils">
        <input type="search" placeholder="Rechercher un fournisseur" aria-label="Rechercher un fournisseur">
        <button type="button" data-tout>Cocher les fournisseurs affichés</button>
        <button type="button" data-rien>Tout décocher</button>
      </div>
      <div class="liste">${dispo.map((f, i) => `<label data-nom="${esc(nom(f.fournisseur).toLowerCase())}">
        <input type="checkbox" data-i="${i}" ${retenus.has(f.fournisseur) ? "checked" : ""}>
        <span>${esc(nom(f.fournisseur))}</span><span class="n">${f.nbArticles} réf.</span>
        <span class="n">${keur(f.valeurStockActuel)}</span></label>`).join("")}</div>
      <div class="pied"><span class="resume"></span>
        <button type="button" data-annuler>Annuler</button>
        <button type="button" class="primaire" data-appliquer>Appliquer</button></div>`;
    bloc.appendChild(p);

    const cases = [...p.querySelectorAll("input[type=checkbox]")];
    const resume = () => {
      const choisis = cases.filter(c => c.checked).map(c => dispo[+c.dataset.i]);
      const n = choisis.reduce((t, f) => t + f.nbArticles, 0);
      const v = choisis.reduce((t, f) => t + f.valeurStockActuel, 0);
      p.querySelector(".resume").textContent = choisis.length
        ? `${choisis.length} fournisseur(s) · ${n} réf. · ${keur(v)} de stock`
        : "Aucun fournisseur coché : toutes les références seront analysées";
    };
    resume();
    p.addEventListener("change", resume);
    const recherche = p.querySelector("input[type=search]");
    recherche.addEventListener("input", () => {
      const t = recherche.value.trim().toLowerCase();
      p.querySelectorAll(".liste label").forEach(l => { l.style.display = !t || l.dataset.nom.includes(t) ? "" : "none"; });
    });
    p.querySelector("[data-tout]").onclick = () => { cases.forEach(c => { if (c.closest("label").style.display !== "none") c.checked = true; }); resume(); };
    p.querySelector("[data-rien]").onclick = () => { cases.forEach(c => { c.checked = false; }); resume(); };
    p.querySelector("[data-annuler]").onclick = () => p.remove();
    p.querySelector("[data-appliquer]").onclick = () => {
      const choisis = cases.filter(c => c.checked).map(c => dispo[+c.dataset.i].fournisseur);
      appliquer(parametres, choisis.length === dispo.length ? [] : choisis);
    };
    recherche.focus();
  }

  function appliquer(parametres, fournisseurs) {
    const p = { ...parametres, fournisseurs };
    try { localStorage.setItem(CLE_PARAMS, JSON.stringify(p)); } catch (_) {}
    location.reload();
  }

  window.koobPerimetre = { monter };
})();
