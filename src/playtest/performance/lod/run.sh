#!/usr/bin/env bash
# Run in a fresh private directory owned by the Boron launcher.
set -euo pipefail
work=$1
mode=$2
seed=$3
repo=$PWD
source=$repo/src/playtest/performance/lod
cap=$(realpath "${CAPSULE_C:-$repo/../capsule-c}")
game=${WORLDLINE_HOME:-$HOME/.local/share/worldline/independent-3}
server=$(realpath "${SERVER_JAR:-$game/inputs/artifacts/minecraft-b1.7.3-server.jar}")
java8=${GAME_JDK:-$HOME/.local/share/jdk/8}/bin/java
printf '%s  %s\n' 033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d "$server" | sha256sum -c --quiet -
"$cap/capc" tasks "$source/crest"
"$cap/capc" calibrate "$source/crest"
./boron prepare "$work/fixture" "$seed" 12 0 0
javac -proc:none --release 8 -Xlint:all,-options -Werror -cp "$server" -d "$work" \
  "$source/Surface.java" src/main/java/dev/boron/Terrain.java
cd "$work"
"$java8" -Xmx1g -cp ".:$server" Surface fixture "$seed" surface.bin
flags=(-std=c11 -Wall -Wextra -Werror -Wconversion -Wshadow -I"$source")
clang "${flags[@]}" -O2 -fsanitize=address,undefined -fno-sanitize-recover=all \
  "$source/scene.c" "$source/crest/crest.c" -o scene
./scene
sha256sum surface.bin rows.bin expected.bin
if [[ $mode == chamber ]]; then
  # Force a missing wall at a boundary. The independent walk must object.
  sed 's/if (p\[1\] > low) {/if (p[1] > low \&\& !(face == 1 \&\& x % 16 == 0)) {/' \
    "$source/scene.c" >gap.c
  clang "${flags[@]}" -O2 gap.c "$source/crest/crest.c" -o gap
  mkdir damaged
  cd damaged
  cp ../surface.bin .
  status=0
  ../gap >log 2>&1 || status=$?
  [[ $status == 1 ]] && grep -q 'hole or extra face' log || { cat log; exit 1; }
  echo "missing chunk-boundary wall rejected"
  exit 0
fi
# Use a release build on the native CPU for the ordinary developer benchmark.
clang "${flags[@]}" -O3 -march=native -flto=thin -fuse-ld=lld -I"$cap/include" -pthread \
  "$source/batch.c" "$source/crest/crest.c" "$cap/src/pool.c" -o batch
./batch >samples
# Charge conversion to the implementation which needs it. The original oracle owns expected.bin.
javac -proc:none --release 8 -Xlint:all,-options -Werror -d . "$source/Layout.java"
clang "${flags[@]}" -O3 -march=native -flto=thin -fuse-ld=lld -fPIC -shared \
  -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
  "$source/layout.c" "$source/crest/crest.c" -o layout.so
"$java8" -cp . Layout layout.so
sort -n -k4 samples | awk '
  { key=$1" "$2" "$3; n=++seen[key]; if(n==15) m[key]=$4; if(n==16) m[key]=($4+m[key])/2; if(n==29) tail[key]=$4 }
  END { for(key in seen) {
    if(seen[key]!=30) exit 1
    printf "workers_grain_records=%s rows=53125 median_us=%.2f p95_us=%.2f\n",key,m[key]/1000,tail[key]/1000
  }}' | sort
