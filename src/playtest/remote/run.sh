#!/usr/bin/env bash
# Fresh host and client homes. No user saves, existing host properties or live servers.
set -euo pipefail
umask 077
src=$(cd "$(dirname "$0")" && pwd)
candidate=$(realpath "$1")
case $2 in
  mango) base=$(realpath "${MANGO_GAME:?}"); port=28979 ;;
  silver|logistics) base=$(realpath "${SILVER_GAME:?}"); port=28980 ;;
  *) exit 2 ;;
esac
pack=$2
if [[ $pack == logistics ]];then pack=silver;fi
out=$(realpath -m "$3")
mkdir "$out"
work=$(mktemp -d "${TMPDIR:-/tmp}/peer.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
cd "$work"
mkdir pack
loader=$(realpath "${LAZURIA:?}")
libs=$(realpath "${MANGO_LIBS:?}")
build=$loader/target/loader
dist=$build/dist
deps=$loader/local/loader-deps
game=$loader/local/game/minecraft-b1.7.3-client.jar
java8=${GAME_JDK:?}/bin/java
named=$build/game/client-named.jar
maps=("$deps/calamus-intermediary-gen2-b1.7.3-v2.jar" "$deps/feather-gen2-b1.7.3+build.1-v2.jar")
runtime=("$dist/lazuria-loader-nullgl-0.1.0.jar" "$deps/lwjgl-2.9.3.jar")
for f in "$libs"/*.jar; do [[ $f == *intermediary-upstream* ]] || runtime+=("$f"); done
runtime+=("$deps/fabric-loader-0.19.3.jar" "$deps"/asm{,-analysis,-commons,-tree,-util}-9.10.1.jar
          "$deps/sponge-mixin-0.17.3+mixin.0.8.7.jar" "${maps[0]}" "$dist/lazuria-loader-launch-0.1.0.jar" "$game")
cp=$(IFS=:; echo "${runtime[*]}")
(
  cd "$base"
  shopt -s nullglob
  inputs=(JarModAgent-*.jar agent Herobrine texturepacks assets bin buildcraft config coremods jarmods jarmods.list
          libraries millenaire mods pfaeff *.cfg *.props *.properties BTWConfig.txt IDResolver.txt options.txt shiftablearmor_ids.txt)
  [[ $pack != silver ]] || inputs+=(lazuria.toml)
  [[ -z $(find "${inputs[@]}" -type l -print -quit) ]] || exit 2
  tar --exclude='*loader-b1.7.3-client-*.jar' --exclude='*.log' --exclude='*.lck' --exclude='server.properties' -cf - -- "${inputs[@]}"
) | tar -xf - -C pack
cp "$dist/lazuria-loader-b1.7.3-client-0.1.0.jar" pack/mods/
test ! -e pack/mods/boron.jar
extra=()
if [[ $pack == silver ]];then
  test -f pack/mods/LogisticsPipes-BC3-0.2.5B.zip
  extra+=("-Dlazuria.bridge125.client-jar=${SILVER_CLIENT:?}")
fi
printf '\n[host]\nbroadcast = false\nspawn_protection = 0\nunload_chunks = false\n' >>pack/lazuria.toml
printf 'server-ip=127.0.0.1\nserver-port=%s\nlevel-name=world\nlevel-seed=777777\nview-distance=4\nonline-mode=false\nspawn-animals=false\nspawn-monsters=false\n' "$port" >pack/server.properties
compile=(javac -proc:none --release 8 -Xlint:-options)
"${compile[@]}" -cp "$build/classes/spi" -d listener "$src/ProbeTick.java"
mkdir -p listener/META-INF/services
echo boron.check.ProbeTick >listener/META-INF/services/lazuria.api.Adapter
echo '{"schemaVersion":1,"id":"boron-peer","version":"1.0.0"}' >listener/fabric.mod.json
jar --create --date=2000-01-01T00:00:00Z --file pack/mods/peer.jar -C listener .
"${compile[@]}" -cp "$build/classes/launch:$deps/fabric-loader-0.19.3.jar" -d boot "$src/PeerBoot.java"
api=$named
feed=Silver
if [[ $2 == logistics ]];then
  feed=Logistics
  printf '%s\n' 'Silver LP 0.2.5B: provider fork to chest and IC2 input' >logistics-v1
fi
if [[ $pack == mango ]];then
  feed=Mango
  unzip -oq "$base/lazuli-jarmods.jar" 'buildcraft/api/*.class' 'buildcraft/transport/TilePipe*.class' 'buildcraft/core/*.class' -d api
  jar cf api.jar -C api .
  java -cp "$build/classes/core:$build/classes/spi:$build/classes/launch:$deps/*" lazuria.core.mapping.RemapTool \
      --tiny "${maps[@]}" --from clientOfficial --to named --in "$work/api.jar" --out "$work/named-api.jar" --cp "$game"
  api=$named:$work/named-api.jar
fi
"${compile[@]}" -cp "$api" -d classes "$src/Peer.java" "$src/$feed.java"
jar cf named.jar -C classes .
java -cp "$build/classes/core:$build/classes/spi:$build/classes/launch:$deps/*" lazuria.core.mapping.RemapTool \
    --tiny "${maps[@]}" --from named --to clientOfficial --in "$work/named.jar" --out "$work/driver.jar" --cp "$named"
identity() {
  sha256sum "$candidate" "$java8" "$GAME_JDK/jre/lib/rt.jar" "${runtime[@]}" "$named" "$src"/*.{java,sh} driver.jar
  if [[ $pack == silver ]];then sha256sum "$SILVER_CLIENT";fi
  if [[ $feed == Logistics ]];then sha256sum logistics-v1;fi
  find pack boot -type f -print0 | LC_ALL=C sort -z | xargs -0 sha256sum
}
identity >"$out/inputs.sha256"
export ALSOFT_DRIVERS=null
launch() (
  side=$1
  home=$work/$arm-$side
  mkdir "$home"
  cp -R pack "$home/.minecraft"
  cd "$home/.minecraft"
  if [[ $arm == candidate ]];then cp "$candidate" mods/boron.jar;fi
  if [[ $side == guest ]];then extra+=(-Dlazuria.host.join=on);fi
  timeout -k 6 420 "$java8" -Xmx1900m -XX:ActiveProcessorCount=4 -Djava.awt.headless=true \
    -Dlazuria.host.bind=127.0.0.1 -Dlazuria.host.seed=777777 -Dlazuria.host.view-distance=4 \
    -Dlazuria.host.console=raw -Dfabric.gameVersion=b1.7.3 -Duser.home="$home" -Dlazuria.host.port="$port" \
    -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=1 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=1 \
    -Dprobe.port="$port" "${extra[@]}" -cp "$cp:$work/boot" PeerBoot "$side" "$work/driver.jar"
)
trial() (
  arm=$1
  host=$out/$arm-host.log
  guest=$out/$arm-guest.log
  mkfifo "$arm.in"
  exec 7<>"$arm.in"
  launch host <&7 >"$host" 2>&1 &
  pid=$!
  trap 'echo stop >&7;wait "$pid" || true' EXIT
  until grep -Fq "[host] Done: hosting dedicated on 127.0.0.1:$port" "$host";do
    kill -0 "$pid" 2>/dev/null || exit 2
    sleep .25
  done
  launch guest >"$guest" 2>&1
  echo stop >&7
  wait "$pid"
  trap - EXIT
  grep -Fxq '[host] Stopped' "$host"
  for log in "$host" "$guest";do
    if [[ $arm == candidate ]];then grep -Fxq 'BORON_READY client' "$log"
    elif grep -q '^BORON_' "$log";then exit 1;fi
    if [[ -f pack/mods/aero-pack-test.jar ]];then grep -Fxq 'AERO_PACK poses=32 draws=5' "$log";fi
    grep '^TRANSFER ' "$log" >"${log%.log}.obs"
  done
)
for arm in control candidate;do trial "$arm";done
identity | cmp - "$out/inputs.sha256"
echo "Remote $pack observations: $out"
