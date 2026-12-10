"use strict";
/*
 * Pastilles « ? » : à côté d'un indicateur marqué data-aide="<terme>", une pastille ouvre sa définition en une phrase,
 * avec un lien vers la note de méthode. Les pages qui se dessinent après coup (tableau de bord, pilotage) sont
 * suivies : un élément marqué qui apparaît reçoit sa pastille.
 */
(function () {
  const METHODE = "/methode.html#";
  const AIDE = {
    surstock: ["Surstock", "Stock final au-delà du stock maximum cible (stock de sécurité + lot), valorisé au prix de l'extraction. "
      + "Mesuré au jour du stock final : il dépend de la date de l'extraction.", "6-couts-et-gains"],
    gainAnnuel: ["Gain annuel", "Coût de possession du stock et coût de passation des commandes économisés chaque année avec les "
      + "paramètres cibles. Il ne s'additionne pas à la trésorerie libérée.", "6-couts-et-gains"],
    tresorerie: ["Trésorerie libérée", "Baisse de la valeur du stock moyen avec les paramètres cibles (stock moyen actuel − stock "
      + "moyen simulé) : de l'argent récupéré une seule fois.", "6-couts-et-gains"],
    dormant: ["Stock dormant", "Stock des références sans aucune consommation sur la période : tout leur stock est du surstock, "
      + "à écouler, déprécier ou rebuter.", "6-couts-et-gains"],
    reparametrer: ["Références à reparamétrer", "Références dont le surstock dépasse 500 € ou le gain annuel 100 €/an : celles "
      + "qui valent l'effort de changer leurs paramètres dans l'ERP.", "6-couts-et-gains"],
    coutPossession: ["Coût de possession", "Ce que coûte chaque année le stock immobilisé : stock moyen × prix × taux de "
      + "possession (20 % par défaut : capital, stockage, assurance, obsolescence).", "6-couts-et-gains"],
    coutPassation: ["Coût de passation", "Coût administratif et logistique d'une commande (60 € par défaut) : saisie, suivi, "
      + "réception, contrôle, facture. Il pousse à commander moins souvent, en plus gros lots.", "taille-de-lot"],
    serviceObserve: ["Service obtenu (α observé)", "Part des réapprovisionnements arrivés avant que le stock soit épuisé, "
      + "mesurée sur l'historique avec les paramètres actuels de l'ERP.", "reconstitution-du-stock-jour-par-jour"],
    serviceVise: ["Taux de service visé (α)", "Probabilité de ne pas manquer de stock pendant un cycle de réapprovisionnement. "
      + "Ce n'est pas la part de la demande servie (β) : un α de 95 % donne souvent un β de plus de 99 %.", "stock-de-securite"],
    remplissage: ["Taux de remplissage (β)", "Part de la demande servie directement sur stock, mesurée en rejouant jour par "
      + "jour les paramètres cibles sur la consommation réelle.", "4-simulation-de-la-politique-cible"],
    abc: ["Classe ABC", "Importance de la référence : A = les références qui font 80 % de la valeur consommée, B les 15 % "
      + "suivants, C le reste.", "abc"],
    xyz: ["Classe XYZ", "Régularité de la demande, mesurée par le coefficient de variation de la consommation mensuelle : "
      + "X régulière (≤ 0,5), Y variable (≤ 1), Z erratique ou intermittente.", "xyz"],
    matrice: ["Matrice ABC / XYZ", "Chaque case croise l'importance (ABC, sur la valeur, la quantité ou le nombre de "
      + "mouvements) et la régularité de la demande ou la tranche de prix (XYZ) des références ; chaque segment reçoit sa politique de gestion (kanban, quantité économique, MRP…), modifiable dans les paramètres.",
      "politique-cible-par-segment"],
    pareto: ["Courbe de Pareto", "Part cumulée de la valeur consommée en fonction de la part des références, triées de la "
      + "plus à la moins consommée : elle fixe les bornes des classes A, B et C.", "abc"],
    stockSecurite: ["Stock de sécurité", "Stock gardé pour absorber les aléas de la demande (et du délai fournisseur, avec "
      + "les réceptions chargées) : z × écart-type de la demande × √délai.", "stock-de-securite"],
    lot: ["Taille de lot", "Quantité commandée à chaque fois : quantité économique (Wilson), quelques jours de couverture ou "
      + "lot pour lot selon le segment ; jamais moins que la quantité économique, par défaut.", "taille-de-lot"],
    pointCommande: ["Point de commande", "Quand le stock, commandes en cours comprises, descend à ce niveau, on commande : "
      + "demande pendant le délai + stock de sécurité.", "parametres-derives"],
    stockMax: ["Stock maximum", "Stock de sécurité + taille de lot : le stock le plus haut qu'atteint une gestion conforme "
      + "aux paramètres cibles. Au-delà, c'est du surstock.", "parametres-derives"],
    wape: ["Erreur de prévision", "Somme des écarts absolus entre prévision et consommation réelle, divisée par la "
      + "consommation réelle, sur les mois rejoués ; chaque article pèse selon sa valeur consommée.", "prevision-de-la-consommation"],
    couverture: ["Couverture", "Nombre de jours de consommation que le stock permet de servir, au rythme moyen de la "
      + "période.", "5-situation-actuelle"],
    commandesAn: ["Commandes par an", "Nombre de commandes passées chaque année : réceptions réelles côté actuel, demande "
      + "annuelle / taille de lot côté cible.", "parametres-derives"],
    simulation: ["Stock moyen simulé", "Les paramètres cibles sont rejoués jour par jour sur la consommation réelle : c'est "
      + "ce stock moyen, et non la formule SS + lot / 2, qui sert à calculer les gains.", "4-simulation-de-la-politique-cible"],
    irreguliere: ["Demande irrégulière", "Demande intermittente (une consommation moins d'un mois sur 1,32) ou erratique (CV > 1) : "
      + "l'hypothèse de loi normale du stock de sécurité y est fragile.", "xyz"],
    aleaFournisseur: ["Aléa fournisseur", "Avec les réceptions d'achat, koob mesure le délai réel moyen et son écart-type par "
      + "référence, et en tient compte dans le stock de sécurité.", "stock-de-securite"],
    qualite: ["Qualité des données", "Part des articles sans anomalie qui fausse leurs chiffres (prix, stock, délai, "
      + "cohérence des mouvements). Le détail dit quoi corriger dans l'ERP.", null, "/qualite.html"],
  };

  const style = document.createElement("style");
  style.textContent = `
    .aide-pastille { display: inline-grid; place-items: center; width: 16px; height: 16px; margin: 0 0 0 5px; padding: 0;
      border-radius: 50%; border: 1px solid currentColor; background: transparent; color: var(--doux, #5d6470);
      font: 700 10.5px/1 system-ui, sans-serif; cursor: help; vertical-align: 1px; opacity: .75; text-transform: none;
      letter-spacing: 0; }
    .aide-pastille:hover, .aide-pastille:focus-visible, .aide-pastille[aria-expanded="true"] { opacity: 1;
      color: var(--accent, #2f5bea); outline: none; }
    .aide-bulle { position: fixed; z-index: 60; width: min(340px, 92vw); padding: 12px 14px; border-radius: 10px;
      background: var(--carte, #fff); color: var(--texte, #16181d); border: 1px solid var(--trait, #e3e6eb);
      box-shadow: 0 6px 24px rgba(16, 24, 40, .18); font: 13px/1.45 system-ui, sans-serif; text-align: left;
      text-transform: none; letter-spacing: 0; font-weight: 400; white-space: normal; }
    .aide-bulle b { display: block; margin-bottom: 4px; font-size: 13.5px; }
    .aide-bulle a { display: inline-block; margin-top: 6px; color: var(--accent, #2f5bea); }
    @media print { .aide-pastille, .aide-bulle { display: none !important; } }`;
  document.head.appendChild(style);

  const echapper = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));

  function decorer(racine = document) {
    racine.querySelectorAll("[data-aide]:not([data-aide-pose])").forEach(el => {
      const terme = AIDE[el.dataset.aide];
      if (!terme) return;
      el.dataset.aidePose = "1";
      const b = document.createElement("button");
      b.type = "button";
      b.className = "aide-pastille";
      b.textContent = "?";
      b.dataset.terme = el.dataset.aide;
      b.setAttribute("aria-label", "Définition : " + terme[0]);
      b.setAttribute("aria-expanded", "false");
      el.appendChild(b);
    });
  }

  let bulle = null;
  function fermer() {
    if (!bulle) return;
    bulle.pastille.setAttribute("aria-expanded", "false");
    bulle.remove();
    bulle = null;
  }

  function ouvrir(pastille) {
    const meme = bulle?.pastille === pastille;
    fermer();
    if (meme) return;
    const [titre, texte, ancre, page] = AIDE[pastille.dataset.terme];
    bulle = document.createElement("div");
    bulle.className = "aide-bulle";
    bulle.setAttribute("role", "tooltip");
    const lien = page || (ancre ? METHODE + ancre : null);
    bulle.innerHTML = `<b>${echapper(titre)}</b>${echapper(texte)}`
      + (lien ? `<br><a href="${lien}">${page ? "Voir le détail →" : "Formule et hypothèses →"}</a>` : "");
    bulle.pastille = pastille;
    document.body.appendChild(bulle);
    pastille.setAttribute("aria-expanded", "true");
    const r = pastille.getBoundingClientRect();
    const largeur = bulle.offsetWidth, hauteur = bulle.offsetHeight;
    const gauche = Math.max(8, Math.min(r.left + r.width / 2 - largeur / 2, innerWidth - largeur - 8));
    const haut = r.bottom + 8 + hauteur <= innerHeight ? r.bottom + 8 : Math.max(8, r.top - 8 - hauteur);
    bulle.style.left = gauche + "px";
    bulle.style.top = haut + "px";
  }

  // En capture : le clic sur la pastille ne doit pas déclencher celui de son parent (tri d'une colonne, case de la
  // matrice, carte cliquable).
  document.addEventListener("click", e => {
    const pastille = e.target.closest?.(".aide-pastille");
    if (pastille) {
      e.preventDefault();
      e.stopPropagation();
      ouvrir(pastille);
      return;
    }
    if (bulle && !bulle.contains(e.target)) fermer();
  }, true);
  document.addEventListener("keydown", e => { if (e.key === "Escape") fermer(); });
  addEventListener("scroll", fermer, true);
  addEventListener("resize", fermer);

  const suivre = () => {
    decorer();
    new MutationObserver(() => decorer()).observe(document.body, { childList: true, subtree: true });
  };
  if (document.body) suivre(); else document.addEventListener("DOMContentLoaded", suivre);

  window.koobAide = { AIDE, decorer, fermer };
})();
