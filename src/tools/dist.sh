#!/usr/bin/env bash
# Called by boron after the shared Java 8 sources have compiled.
set -euo pipefail
work=$1
deps=$2
extra=${BORON_PLATFORM_DEPS:-$deps}
asm=$deps/asm-9.10.1.jar
tree=$deps/asm-tree-9.10.1.jar
commons=$extra/asm-commons-9.10.1.jar
mixin=$extra/sponge-mixin-0.17.3+mixin.0.8.7.jar
dfu=$extra/datafixerupper-9.1.20.jar
if [[ ! -f $dfu && -f ${STATION_API:-} ]]; then
    dfu=$work/datafixerupper-9.1.20.jar
    unzip -p "$STATION_API" META-INF/jars/datafixerupper-9.1.20.jar >"$dfu"
fi
sha256sum --quiet -c - <<SUMS
a5e4ef7cb9857d450418b0e6ca81bf1c7ff7f2bc9a4f596e1135314810a46bc5  $dfu
ed825d10ab1399c8c0cb669e688cf0c8c82629b4c8399b58352b68e92ca10fcb  $asm
3dfb0d5b6a106cd40b5b250e39935fbf2f927f4477546a5369a3ac609cf0506b  $tree
6d0abefb7cbf972ea16edb37ec14835372505063a45f976ab7ea889ed9497895  $commons
9e90efec71d2bad5b96c9089f019d14a8603227d3c5f408d12f53fae89d99d41  $mixin
SUMS
cp="$work/classes:$asm:$tree"
out="$work/dist"
mkdir -p "$out" "$work/station/dev/boron" "$work/classic/dev/boron"
cp "$work/boron.jar" "$out/boron-lazuria.jar"
compile() { javac -proc:none -Xlint:all,-options -Werror -encoding UTF-8 "$@"; }
pack() { jar --create --date=2020-01-01T00:00:00Z --file "$@"; }

# Only the three shared kernels used by the StationAPI adapter.
cp "$work/classes/dev/boron/"{Session.class,SessionPatch.class,boron-session-x64.dll} "$work/station/dev/boron/"
cp "$work/classes/dev/boron/"{ChunkIndex*,ProviderPatch,RegionPatch,RegionWrites,RegionReads,SectorStream*,SectorInput,Visibility,VisibilityPatch}.class "$work/station/dev/boron/"
compile --release 17 -cp "$cp:$mixin:$dfu" -d "$work/station" src/stationapi/java/dev/boron/{Station,PalettePatch,PaletteRuns,StateWriter,mixin/Targets}.java
pack "$out/boron-stationapi.jar" -C "$work/station" . -C src/stationapi/resources .

find "$work/classes/dev/boron" -maxdepth 1 -name '*.class' ! -name 'Boron*.class' -exec cp {} "$work/classic/dev/boron/" \;
compile --release 8 -cp "$cp" -d "$work/classic" src/classic/java/dev/boron/*.java
pack "$work/classic.jar" -C "$work/classic" .
compile -cp "$asm:$commons" -d "$work/tool" src/tools/bundle/Bundle.java
java -cp "$work/tool:$asm:$commons" Bundle "$work/bundled" "$work/classic.jar" "$asm" "$tree"
cp "$work/classes/dev/boron/boron-session-x64.dll" "$work/bundled/dev/boron/"
pack "$out/boron-classic.jar" --manifest src/classic/manifest.mf -C "$work/bundled" . -C src/classic ASM-LICENSE.txt
(cd "$out" && sha256sum boron-*.jar >SHA256SUMS)
mkdir -p build/dist
for artifact in "$out"/*.jar "$out"/SHA256SUMS; do
  install -m644 "$artifact" "build/dist/.$$.tmp"
  mv -f -- "build/dist/.$$.tmp" "build/dist/${artifact##*/}"
done
(cd build/dist && sha256sum -c SHA256SUMS)
