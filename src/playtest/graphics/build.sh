#!/usr/bin/env bash
# Compile only the private desktop driver. The product has no dependency on this output.
set -euo pipefail
umask 077
src=$(cd "$(dirname "$0")" && pwd)
loader=$(realpath "${LAZURIA:?built LazuriaLoader checkout}")
build=$loader/target/loader
deps=$loader/local/loader-deps
named=$build/game/client-named.jar
out=$(realpath -m "${1:?new private driver directory}")
mkdir -- "$out"
mkdir "$out/boot" "$out/guest"
compile=(javac -proc:none --release 8 -Xlint:-options -encoding UTF-8)
"${compile[@]}" -cp "$deps/asm-9.10.1.jar:$deps/asm-tree-9.10.1.jar" \
  -d "$out/frontier" "$src/Frontier.java"
printf 'Premain-Class: Frontier\n' >"$out/frontier.mf"
jar cfm "$out/frontier.jar" "$out/frontier.mf" -C "$out/frontier" .
"${compile[@]}" -cp "$build/classes/launch:$deps/fabric-loader-0.19.3.jar" \
  -d "$out/boot" "$src/RouteBoot.java"
"${compile[@]}" -cp "$named:$deps/lwjgl-2.9.3.jar" -d "$out/guest" "$src/RouteClient.java" "$src/FieldLab.java" "$src/HorizonLab.java" "$src/StreamTrial.java"
jar cf "$out/named.jar" -C "$out/guest" .
for ns in intermediary clientOfficial; do
  java -cp "$build/classes/core:$build/classes/spi:$build/classes/launch:$deps/*" \
    lazuria.core.mapping.RemapTool --tiny "$deps/calamus-intermediary-gen2-b1.7.3-v2.jar" \
    "$deps/feather-gen2-b1.7.3+build.1-v2.jar" --from named --to "$ns" \
    --in "$out/named.jar" --out "$out/$ns.jar" --cp "$named"
done
echo "$out"
