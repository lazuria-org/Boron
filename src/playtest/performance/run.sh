#!/usr/bin/env bash
# Run one offline workload. Product builds never use these classes.
set -euo pipefail
umask 077
src=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$src/../../.." && pwd)
jdk=${JAVA_HOME:-$HOME/.local/share/jdk/21}
jre=${GAME_JDK:-$HOME/.local/share/jdk/8}
scratch=$(mktemp -d /dev/shm/boron-lab.XXXXXXXX)
trap 'rm -rf -- "$scratch"' EXIT
compile=("$jdk/bin/javac" -d "$scratch" -proc:none --release 8 -Xlint:-options)
run=("$jre/bin/java" -Djava.io.tmpdir="$scratch" -Djava.library.path="$scratch")
case ${1:-help} in
  saves|masks)
    server=$(realpath "${SERVER_JAR:?private original server}")
    mode=$1
    shift
    (( $# > 0 )) || { echo 'Supply original server region files.' >&2; exit 2; }
    if [[ $mode == masks ]]; then
      cp="$scratch:$server:$root/build/boron.jar"
      "${compile[@]}" -cp "$cp" "$src/SnapshotLab.java"
      "${run[@]}" -cp "$cp" SnapshotLab "$@"
    else
      # Linux system libdeflate. The compiler needs the corresponding headers.
      clang -std=c11 -O3 -Wall -Wextra -Werror -fPIC -shared \
        -I"$jdk/include" -I"$jdk/include/linux" -I"${DEFLATE_INCLUDE:-/usr/include}" \
        "$src/save.c" -l:libdeflate.so.0 -o "$scratch/libboronsave.so"
      "${compile[@]}" -cp "$server" "$src/SaveLab.java" "$src/RecoveryLab.java"
      "${run[@]}" -cp "$scratch:$server" SaveLab "$@"
    fi ;;
  reads)
    # Use an isolated directory on the filesystem under measurement.
    io=$(realpath "${2:?existing private filesystem test directory}")
    test -d "$io"
    "${compile[@]}" "$src/ReadLab.java"
    "$jre/bin/java" -Djava.io.tmpdir="$io" -cp "$scratch" ReadLab ;;
  wire)
    named="${LAZURIA:?built local loader}/target/loader/game/client-named.jar"
    "${compile[@]}" -cp "$named" "$src/WireLab.java"
    "${run[@]}" -cp "$scratch:$named:${CLIENT_LIBS:?private launcher libraries}/*" WireLab ;;
  blast)
    # Compile the shadow observer into a separate test artifact. Its hot
    # path always returns the real block, including every repeated read.
    out=$(realpath -m "${2:?new private output directory}")
    case "$out/" in "$root/"*) echo "Use a private directory outside Boron." >&2; exit 2;; esac
    mkdir "$out"
    cp -R "$root"/{boron,src,playtest.toml} "$out/"
    cd "$out"
    dst=src/main/java/dev/boron
    cp "$src/BlastProbe.java" "$dst/"
    sed -i 's/} else install(context, ns, "jb", "secondary", new ProviderPatch());/} else { install(context, ns, "jb", "secondary", new ProviderPatch()); BlastProbe.install(context); }/' "$dst/Boron.java"
    grep -q 'BlastProbe.install(context)' "$dst/Boron.java"
    ./boron compare server arrow-explosion
    logs=(build/compare-server-*/activation/*)
    (( ${#logs[@]} >= 2 )) || { echo "Missing game runs." >&2; exit 1; }
    for log in "${logs[@]}"; do
      awk '/^BORON_BLAST / {
        print
        if ($0 !~ /^BORON_BLAST reads=[1-9][0-9]* repeats=[1-9][0-9]* differences=0$/) bad++
        seen++
      } END { exit !seen || bad > 0 }' "$log"
    done ;;
  *) echo 'Choose saves, masks, reads, wire or blast.' >&2; exit 2 ;;
esac
