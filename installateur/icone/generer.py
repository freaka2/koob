#!/usr/bin/env python3
"""Icône de koob : des cartons empilés en cube sur une palette, vus en perspective isométrique. Le cube rappelle le
cube OLAP de l'analyse ; sa couche du dessus est soulevée, comme une coupe du cube (« slice ») ou une couche qu'on
prélève, et le carton du coin avant, en orange (couleur du surstock dans koob), est celui qu'on analyse.

    python3 installateur/icone/generer.py

écrit, à partir du même dessin :
  installateur/icone/koob.svg    l'icône avec la marge des icônes macOS (824 px utiles sur 1024) ;
  installateur/icone/koob.icns   pour macOS, tirée de koob.svg ;
  installateur/icone/koob.ico    pour Windows, et koob.png (512 px) pour Linux, sans marge ;
  static/favicon.svg et static/icone.png (192 px), sans marge : onglet du navigateur et fenêtre de l'application.
Les images sont rendues par le Chromium de Playwright (node) et assemblées par Pillow.
"""
import io
import subprocess
from math import cos, radians
from pathlib import Path

from PIL import Image

ICI = Path(__file__).resolve().parent
STATIQUE = ICI.parent.parent / "src/main/resources/static"
TAILLE, N = 1024, 3                  # image carrée, cartons par arête
ECART, LEVEE, MARGE = 0.07, 0.38, 0.12   # joint entre cartons, hauteur de la couche soulevée, débord de la palette
HAUTEUR_UTILE = 600                  # hauteur du dessin dans l'image, en pixels
EX = (cos(radians(30)), 0.5)         # axe x : vers la droite et le bas
EY = (-cos(radians(30)), 0.5)        # axe y : vers la gauche et le bas
# Couleurs réelles, faces (dessus, gauche, droite) : carton ondulé brun, ruban adhésif brun plus foncé, palette en pin
# brut, plus pâle ; le carton analysé est orange.
CARTON, RUBAN = ("#d4ae7b", "#bb9160", "#9c7446"), "#a97a45"
BOIS, CREUX = ("#ead6ac", "#d2b684", "#b59a68"), "#4a3620"
ORANGE, RUBAN_ORANGE = ("#ffb27a", "#ff7a3d", "#e0571a"), "#ff9a5c"


def iso(x, y, z):
    return (x * EX[0] + y * EY[0], x * EX[1] + y * EY[1] - z)


def pave(x0, x1, y0, y1, z0, z1, couleurs, ruban=None):
    """Faces visibles d'un pavé : côté droit (x = x1), côté gauche (y = y1), dessus ; ruban adhésif sur le dessus."""
    dessus, gauche, droite = couleurs
    faces = [(droite, [iso(x1, y0, z0), iso(x1, y1, z0), iso(x1, y1, z1), iso(x1, y0, z1)]),
             (gauche, [iso(x0, y1, z0), iso(x1, y1, z0), iso(x1, y1, z1), iso(x0, y1, z1)]),
             (dessus, [iso(x0, y0, z1), iso(x1, y0, z1), iso(x1, y1, z1), iso(x0, y1, z1)])]
    if ruban:
        largeur = (y1 - y0) * 0.11
        milieu = (y0 + y1) / 2
        faces.append((ruban, [iso(x0, milieu - largeur, z1), iso(x1, milieu - largeur, z1),
                              iso(x1, milieu + largeur, z1), iso(x0, milieu + largeur, z1)]))
    return faces


def palette():
    """Plancher bas, ombre sous le plancher haut, neuf dés (les vides entre eux sont les passages de fourche),
    plancher haut ; du fond vers l'avant pour que l'avant recouvre."""
    a, b = -MARGE, N + MARGE
    faces = pave(a, b, a, b, -0.66, -0.56, BOIS)
    faces += pave(a, b - 0.02, a, b - 0.02, -0.56, -0.2, (CREUX,) * 3)
    des = [a, (a + b) / 2 - 0.3, b - 0.6]
    for y, x in sorted(((y, x) for y in des for x in des), key=lambda p: p[0] + p[1]):
        faces += pave(x, x + 0.6, y, y + 0.6, -0.56, -0.2, BOIS)
    return faces + pave(a, b, a, b, -0.2, 0, BOIS)


def cartons():
    """Deux couches posées, puis la couche du dessus soulevée, chacune du fond vers l'avant."""
    faces = []
    for k in range(N):
        z = k + (LEVEE if k == N - 1 else 0)
        for x, y in sorted(((x, y) for x in range(N) for y in range(N)), key=lambda p: p[0] + p[1]):
            analyse = k == N - 1 and (x, y) == (N - 1, N - 1)
            faces += pave(x + ECART / 2, x + 1 - ECART / 2, y + ECART / 2, y + 1 - ECART / 2, z, z + 1 - ECART,
                          ORANGE if analyse else CARTON, RUBAN_ORANGE if analyse else RUBAN)
    return faces


def dessin(boite):
    """Le SVG, cadré sur « boite » : (0, 0, 1024, 1024) avec la marge, (100, 100, 824, 824) sans."""
    faces = palette() + cartons()
    xs = [x for _, coins in faces for x, _ in coins]
    ys = [y for _, coins in faces for _, y in coins]
    unite = HAUTEUR_UTILE / (max(ys) - min(ys))
    dx = TAILLE / 2 - unite * (max(xs) + min(xs)) / 2
    dy = TAILLE / 2 - unite * (max(ys) + min(ys)) / 2 + 12
    bas = unite * max(ys) + dy
    svg = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{" ".join(map(str, boite))}" width="{boite[2]}" '
           f'height="{boite[3]}">',
           '<title>koob</title>',
           '<defs><linearGradient id="fond" x1="0" y1="0" x2="0" y2="1">'
           '<stop offset="0" stop-color="#3a66f0"/><stop offset="1" stop-color="#1c2f8c"/></linearGradient></defs>',
           '<rect x="100" y="100" width="824" height="824" rx="185" fill="url(#fond)"/>',
           f'<ellipse cx="512" cy="{bas - 18:.0f}" rx="{unite * N * 0.8:.0f}" ry="{unite * 0.55:.0f}" '
           'fill="#0b164d" opacity=".3"/>']
    for couleur, coins in faces:
        points = " ".join(f"{unite * x + dx:.0f},{unite * y + dy:.0f}" for x, y in coins)
        svg.append(f'<polygon points="{points}" fill="{couleur}" stroke="{couleur}" stroke-linejoin="round"/>')
    return "\n".join(svg + ["</svg>"]) + "\n"


RENDU = """
const { chromium } = require("playwright");
const { svg, tailles } = JSON.parse(require("fs").readFileSync(0, "utf8"));
(async () => {
  const nav = await chromium.launch(), page = await nav.newPage(), images = {};
  for (const t of tailles) {
    await page.setViewportSize({ width: t, height: t });
    await page.setContent(`<body style="margin:0">${svg.replace(/width="\\d+" height="\\d+"/, `width="${t}" height="${t}"`)}</body>`);
    images[t] = (await page.screenshot({ omitBackground: true })).toString("base64");
  }
  await nav.close();
  process.stdout.write(JSON.stringify(images));
})();
"""


def rendre(svg, tailles):
    """Images PNG de « svg » à chaque taille, rendues par Chromium plutôt que réduites : plus nettes en petit."""
    import base64
    import json
    sortie = subprocess.run(["node", "-e", RENDU], input=json.dumps({"svg": svg, "tailles": tailles}), text=True,
                            capture_output=True, check=True, cwd="/").stdout
    return {int(t): Image.open(io.BytesIO(base64.b64decode(png))) for t, png in json.loads(sortie).items()}


avec_marge, sans_marge = dessin((0, 0, TAILLE, TAILLE)), dessin((100, 100, 824, 824))
(ICI / "koob.svg").write_text(avec_marge, encoding="utf-8")
(STATIQUE / "favicon.svg").write_text(sans_marge, encoding="utf-8")

mac = rendre(avec_marge, [16, 32, 64, 128, 256, 512, 1024])
mac[1024].save(ICI / "koob.icns", append_images=[mac[t] for t in (16, 32, 64, 128, 256, 512)])
plein = rendre(sans_marge, [16, 24, 32, 48, 64, 128, 192, 256, 512])
plein[256].save(ICI / "koob.ico", sizes=[(t, t) for t in (16, 24, 32, 48, 64, 128, 256)],
                append_images=[plein[t] for t in (16, 24, 32, 48, 64, 128)])
plein[512].save(ICI / "koob.png", optimize=True)
plein[192].save(STATIQUE / "icone.png", optimize=True)
