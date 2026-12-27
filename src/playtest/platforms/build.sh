#!/usr/bin/env bash
# Accept a fresh output path and local, privately installed game/loader libraries.
set -euo pipefail
umask 077
src=$(cd "$(dirname "$0")" && pwd)
libs=$(realpath "${BABRIC_LIBS:?Babric runtime libraries}")
loader=$(realpath "${LAZURIA:?built LazuriaLoader checkout}")
build=$loader/target/loader
deps=$loader/local/loader-deps
client=$(realpath "${WL_REFERENCE_JAR:?original Beta client}")
classic=$(realpath "${CLASSIC_LIBS:?private ModLoader and Forge folder}")
out=$(realpath -m "${1:?new private driver directory}")
bash "$src/../graphics/build.sh" "$out"
javac -proc:none --release 8 -Xlint:-options -d "$out/boot8" "$src/ClassicBoot.java"
javac -proc:none --release 17 -cp "$libs/*" -d "$out/knot" "$src/StationBoot.java"
javac -proc:none --release 8 -Xlint:-options -cp "$classic/forge.jar:$classic/mp.jar:$classic/ml.jar:$client" \
  -d "$out/probe" "$src/mod_BoronProbe.java"
jar cf "$out/probe.jar" -C "$out/probe" .
javac -proc:none --release 8 -Xlint:-options -cp "$classic/ml.jar:$client" \
  -d "$out/modloader" "$src/mod_LoaderProbe.java"
jar cf "$out/loaderprobe.jar" -C "$out/modloader" .
java -cp "$build/classes/core:$build/classes/spi:$build/classes/launch:$deps/*" \
  lazuria.core.mapping.RemapTool --tiny "$libs/intermediary-upstream-b1.7.3-v2.jar" \
  --from clientOfficial --to intermediary --in "$out/clientOfficial.jar" --out "$out/babric.jar" --cp "$client"
