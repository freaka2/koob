#!/usr/bin/env bash
# Construit koob en application de bureau, avec son propre Java (jpackage, fourni avec le JDK 21) : rien à installer
# d'autre sur le poste. À lancer sur le système visé (jpackage ne construit que pour le système où il tourne).
#
#   installateur/construire.sh <koob.jar> <version> <dossier de sortie>
#
# Produit dans le dossier de sortie, selon le système :
#   Windows : koob-windows-x64.zip  (dossier à décompresser, puis double-clic sur koob.exe ; sans droits d'administrateur)
#   macOS   : koob-macos-<arch>.dmg (glisser koob dans Applications)
#   Linux   : koob-linux-x64.deb et koob-linux-x64.tar.gz
# ainsi que l'application elle-même (dossier koob, ou koob.app), utilisée par les tests de bout en bout.
set -euo pipefail

jar=$1 version=$2 sortie=$3
icones=$(cd "$(dirname "$0")/icone" && pwd)   # koob.ico, koob.icns, koob.png : installateur/icone/generer.py
mkdir -p "$sortie"
travail=$(mktemp -d)
mkdir "$travail/entree"
cp "$jar" "$travail/entree/koob.jar"

# Modules Java nécessaires (jdeps sur le jar, plus les données de langue et les jeux de caractères des extractions ERP).
modules=java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http
modules+=,java.prefs,java.rmi,java.scripting,java.security.jgss,java.sql,java.xml,jdk.charsets,jdk.crypto.ec,jdk.jfr
modules+=,jdk.localedata,jdk.management,jdk.unsupported,jdk.zipfs

description="Politiques de gestion des stocks ABC/XYZ"
commun=(--name koob --vendor koob --input "$travail/entree" --main-jar koob.jar --description "$description"
  # Lancement « poste » : fenêtre de contrôle, navigateur ouvert tout seul, journal dans ~/.koob/koob.log.
  --java-options -Dkoob.poste=true --java-options -XX:MaxRAMPercentage=50
  # Version installée, comparée à la dernière publiée si l'utilisateur active « Prévenir des nouvelles versions ».
  --java-options "-Dkoob.version=$version"
  --add-modules "$modules"
  --jlink-options "--strip-debug --no-man-pages --no-header-files --strip-native-commands --include-locales=fr,en")

case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*)
    jpackage --type app-image --app-version "$version" "${commun[@]}" --icon "$icones/koob.ico" --dest "$sortie"
    (cd "$sortie" && 7z a -tzip -bd koob-windows-x64.zip koob > /dev/null)
    ;;
  Darwin)
    arch=$(uname -m); [ "$arch" = x86_64 ] && arch=x64
    # Sous macOS, le premier nombre de la version doit être positif : la version 0.x garde le numéro par défaut (1.0).
    # (bash 3.2 de macOS : un tableau vide se développe avec ${t[@]+"${t[@]}"}.)
    options=(); [ "${version%%.*}" != 0 ] && options=(--app-version "$version")
    jpackage --type app-image ${options[@]+"${options[@]}"} "${commun[@]}" --icon "$icones/koob.icns" \
      --mac-package-identifier com.koob --dest "$sortie"
    jpackage --type dmg ${options[@]+"${options[@]}"} --name koob --description "$description" \
      --icon "$icones/koob.icns" --app-image "$sortie/koob.app" --dest "$travail"
    mv "$travail"/koob*.dmg "$sortie/koob-macos-$arch.dmg"
    ;;
  Linux)
    jpackage --type app-image --app-version "$version" "${commun[@]}" --icon "$icones/koob.png" --dest "$sortie"
    jpackage --type deb --app-version "$version" --name koob --description "$description" --app-image "$sortie/koob" \
      --icon "$icones/koob.png" --linux-shortcut --linux-menu-group Office --dest "$travail"
    mv "$travail"/koob*.deb "$sortie/koob-linux-x64.deb"
    tar -C "$sortie" -czf "$sortie/koob-linux-x64.tar.gz" koob
    ;;
  *) echo "Système non pris en charge : $(uname -s)" >&2; exit 1 ;;
esac
rm -rf "$travail"
ls -l "$sortie"
