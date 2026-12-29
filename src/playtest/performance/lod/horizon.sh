#!/usr/bin/env bash
# Build a private, immutable input for the desktop Playtest driver.
set -euo pipefail
umask 077
radius=${1:?expected 32 (check), 128 or 256}
[[ $radius == 32 || $radius == 128 || $radius == 256 ]] || exit 2
out=
if [[ "$radius" != 32 ]];then
  out=$(realpath -m "${2:?new private output outside the checkout}")
  [[ $out != "$PWD/"* && ! -e $out && ! -L $out && -d $(dirname "$out") ]] || exit 2
fi
jobs=${HORIZON_JOBS:-4}
[[ $jobs =~ ^[1-8]$ ]] || exit 2
export JAVA_HOME=${JAVA_HOME:-$HOME/.local/share/jdk/21}
export PATH="$JAVA_HOME/bin:$PATH"
src=$PWD/src/playtest/performance/lod
cap=$(realpath "${CAPSULE_C:-$PWD/../capsule-c}")
game=${WORLDLINE_HOME:-$HOME/.local/share/worldline/independent-3}
server=$(realpath "${SERVER_JAR:-$game/inputs/artifacts/minecraft-b1.7.3-server.jar}")
java8=$(realpath "${GAME_JDK:-$HOME/.local/share/jdk/8}/bin/java")
printf '%s  %s\n' 033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d "$server" | sha256sum -c --quiet -
"$cap/capc" tasks "$src/crest"
work=$(mktemp -d /dev/shm/boron-horizon.XXXXXX)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
javac -proc:none --release 8 -Xlint:all,-options -Werror -cp "$server" -d . "$src/HorizonCapture.java"
flags=(-std=c11 -Wall -Wextra -Werror -Wconversion -Wshadow -I"$cap/include" -I"$src" -pthread)
build() {
  local file=$1 bin=$2
  shift 2
  clang "${flags[@]}" "$@" "$file" "$src/crest/crest.c" "$cap/src/pool.c" -o "$bin"
}
build "$src/horizon.c" mesh -O3 -march=native -flto=thin -fuse-ld=lld
for ((r=0;r<=radius/32;r++)); do
  for ((z=-r;z<=r;z++)); do for ((x=-r;x<=r;x++)); do
    if (( x==r || x==-r || z==r || z==-r ));then echo "${x}_$z";fi
  done;done
done > requests
xargs -r -n6 -P "$jobs" "$java8" -XX:+UseSerialGC -Xms128m -Xmx624m -cp ".:$server" HorizonCapture 777777 < requests
./mesh "$radius" complete.bin
sha256sum complete.bin
if [[ $radius == 32 ]]; then
  build "$src/horizon.c" checked -O1 -fsanitize=address,undefined -fno-sanitize-recover=all
  ./checked 32 checked.bin
  cmp complete.bin checked.bin
  sed 's/if (top.y > low) {/if (top.y > low \&\& !(other != level \&\& face == 1)) {/' "$src/horizon.c" > gap.c
  build gap.c damaged -O2
  rc=0
  ./damaged 32 gap.bin >failure 2>&1 || rc=$?
  [[ $rc == 1 ]] && grep -q 'hole or extra face' failure || { cat failure;exit 1; }
  echo "Missing wall at a resolution transition rejected"
else
  (set -C; cat complete.bin > "$out")
fi
