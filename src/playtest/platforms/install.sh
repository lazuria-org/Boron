#!/usr/bin/env bash
# Validate the public installer with private inputs. The products of this test
# contain patched game classes and must stay in the temporary directory.
set -euo pipefail
jar=$(realpath "$1")
out=$(mktemp -d "$2/install.XXXXXXXX")
client=$(realpath "${WL_REFERENCE_JAR:?Beta 1.7.3 client}")
vm=${GAME_JDK:?Java 8}/bin/java
prepare() { "$vm" -jar "$jar" prepare "$@" >"$out/log" 2>&1; }
refuse() {
  if prepare "$@"; then echo "Unexpected overlay for $*"; exit 1; fi
}
sha256sum "$client" >"$out/inputs"
prepare "$out/stock.jar" "$client"
javac -proc:none --release 8 -Xlint:all,-options -Werror -cp "$jar" -d "$out" src/playtest/platforms/Discovery.java
"$vm" -cp "$out:$jar" dev.boron.Discovery "$out" "$client" "$out/stock.jar"
jar tf "$out/stock.jar" >"$out/classes"
for id in ok qj fm fd dr dk nw n tg net/minecraft/client/Minecraft; do grep -Fxq "$id.class" "$out/classes"; done
grep -Fxq dev/boron/boron-session-x64.dll "$out/classes"
grep -Fxq META-INF/boron.local "$out/classes"
if grep -Ev '^(META-INF/(MANIFEST.MF|boron.local)|dev/boron/([^/]+\.class|boron-session-x64\.dll)|(ok|qj|fm|fd|dr|dk|nw|n|tg|net/minecraft/client/Minecraft)\.class)$' "$out/classes"; then exit 1; fi
if grep -E 'Installer|Classic|Patch' "$out/classes"; then exit 1; fi
sha256sum "$out/stock.jar" >>"$out/inputs"
refuse "$out/stock.jar" "$client"
refuse "$client" "$client"
refuse "$out/bad.jar" "$jar"
refuse "$out/bad.jar" "$client" "$client"
refuse "$out/bad.jar" "$client" "$out/stock.jar"
refuse "$out/bad.jar" "$out/stock.jar"
if [[ -n ${CLASSIC_LIBS:-} ]]; then
  ml=$CLASSIC_LIBS/ml.jar
  mp=$CLASSIC_LIBS/mp.jar
  forge=$CLASSIC_LIBS/forge.jar
  sha256sum "$ml" "$mp" "$forge" >>"$out/inputs"
  refuse "$out/bad.jar" "$client" "$mp"
  refuse "$out/bad.jar" "$client" "$forge" "$ml"
  refuse "$out/bad.jar" "$client" "$ml" "$ml"
  prepare "$out/ml.jar" "$ml" "$client"
  prepare "$out/forge.jar" "$forge" "$client" "$mp" "$ml"
  for overlay in ml forge; do
    jar tf "$out/$overlay.jar" >"$out/$overlay.classes"
    if grep -Ex '(ok|fd|fm|net/minecraft/client/Minecraft)\.class' "$out/$overlay.classes"; then exit 1; fi
  done
fi
test ! -e "$out/bad.jar"
sha256sum -c --quiet "$out/inputs"
echo "Private JarMod generated. Duplicate, nested and overwrite requests refused."
