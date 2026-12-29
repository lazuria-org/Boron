#!/usr/bin/env bash
# Replay the installed Silver configuration in fresh, loopback-only hosts.
set -euo pipefail
base=$(realpath "${SILVER_GAME:?path to the prepared Silver game}")
loader=$(realpath "${LAZURIA:?built loader tree}")
libs=$(realpath "${MANGO_LIBS:?cached libraries}")
candidate=$(realpath "$1")
out=$2
work=$3
mkdir "$out" "$work/pack"
dist=$loader/target/loader/dist
deps=$loader/local/loader-deps
game=$loader/local/game/minecraft-b1.7.3-client.jar
bridge=$(realpath "${SILVER_CLIENT:?original 1.2.5 client JAR}")
runtime=("$dist/lazuria-loader-nullgl-0.1.0.jar" "$deps/lwjgl-2.9.3.jar")
for f in "$libs"/*.jar; do [[ $f == *intermediary-upstream* ]] || runtime+=("$f"); done
runtime+=("$deps/fabric-loader-0.19.3.jar" "$deps"/asm{,-analysis,-commons,-tree,-util}-9.10.1.jar
          "$deps/sponge-mixin-0.17.3+mixin.0.8.7.jar" "$deps/calamus-intermediary-gen2-b1.7.3-v2.jar"
          "$dist/lazuria-loader-launch-0.1.0.jar" "$game")
cp=$(IFS=:; echo "${runtime[*]}")
(
  cd "$base"
  shopt -s nullglob
  inputs=(JarModAgent-*.jar agent Herobrine texturepacks assets bin buildcraft config coremods jarmods jarmods.list
          libraries millenaire mods pfaeff *.cfg *.props *.properties BTWConfig.txt IDResolver.txt options.txt
          shiftablearmor_ids.txt lazuria.toml)
  [[ -z $(find "${inputs[@]}" -type l -print -quit) ]] || exit 2
  tar --exclude='*loader-b1.7.3-client-*.jar' --exclude='*.log' --exclude='*.lck' \
      --exclude='server.properties' -cf - -- "${inputs[@]}"
) | tar -xf - -C "$work/pack"
cd "$work"
cp "$dist/lazuria-loader-b1.7.3-client-0.1.0.jar" pack/mods/
test -f pack/mods/buildcraft-client-B-transport-3.1.5.zip
test -f pack/mods/LogisticsPipes-BC3-0.2.5B.zip
test ! -e pack/mods/boron.jar
# This host uses a reviewed ModLoader replacement provider. Verify its identity
# before requiring the stock-provider optimization to stay out of this pack.
provider=672748b7f2afdead54899e82e2c91ff1cc2427b0abf0824104b9da05fdda76b8
providers=0
for file in pack/jarmods/*.jar; do
  if unzip -p "$file" ok.class >provider.class 2>/dev/null; then
    [[ $(sha256sum <provider.class | cut -d' ' -f1) == "$provider" ]]
    ((providers+=1))
  fi
done
[[ $providers == 1 ]]
printf '\n[host]\nbroadcast = false\n' >>pack/lazuria.toml
printf 'server-ip=127.0.0.1\nserver-port=28974\nlevel-name=world\nlevel-seed=777777\nview-distance=4\nspawn-animals=false\nspawn-monsters=false\n' >pack/server.properties
identity() {
  sha256sum "$GAME_JDK/bin/java" "$GAME_JDK/jre/lib/rt.jar" "$candidate" "$bridge" "${runtime[@]}"
  find pack -type f -print0 | LC_ALL=C sort -z | xargs -0 sha256sum
}
identity >"$out/inputs.sha256"
trial() (
  label=$1
  log=$out/$label.log
  home=$work/$label
  mkdir "$home"
  cp -R pack "$home/.minecraft"
  cd "$home/.minecraft"
  if [[ $label == b* ]]; then cp "$candidate" mods/boron.jar; fi
  mkfifo "$home/in"
  exec 7<>"$home/in"
  : >"$log"
  ALSOFT_DRIVERS=null timeout -k 8 360 "$GAME_JDK/bin/java" -Xmx1900m -XX:ActiveProcessorCount=3 \
    -Dlazuria.host.console=raw -Dlazuria.bridge125.client-jar="$bridge" -Djava.awt.headless=true -Dfabric.gameVersion=b1.7.3 -Duser.home="$home" -Dlazuria.host.port=28974 \
    -cp "$cp" lazuria.launch.Launch host --gameDir "$PWD" <&7 >"$log" 2>&1 &
  pid=$!
  while kill -0 "$pid" 2>/dev/null; do
    if grep -q '^\[host\] Done: hosting dedicated on 127.0.0.1:28974' "$log"; then
      printf 'list\nstop\n' >&7
      break
    fi
    sleep .5
  done
  wait "$pid" || { cp lazuria-loader.log "$out/$label.loader" || :; exit 2; }
  if [[ $label == b* ]]; then
    grep -Fxq 'BORON_READY client' "$log"
    if grep -q '^BORON_CHUNKS ' "$log"; then echo 'Foreign provider changed' >&2; exit 1; fi
    if grep -q "^BORON_TERRAIN " "$log"; then echo "Pack renderer changed" >&2; exit 1; fi
  else
    if grep -q '^BORON_' "$log"; then exit 2; fi
  fi
  grep -Fxq 'Starting BuildCraft 3.1.5' "$log"
  grep -Fxq 'Mod Loaded: mod_IC2 v1.00' "$log"
  grep -q '^\[host\] Connected players:' "$log"
  grep -Fxq '[host] Stopped' "$log"
  grep -q '^\[host\] conservation moves=0 violations=0 crafts=0 items=[0-9]' "$log"
  grep -E '^Mod Loaded: |^Starting BuildCraft |^\[host\] (Connected players|Stopped)' "$log" >"$out/$label.obs"
)
for arm in a1 b1 b2 a2; do trial "$arm"; done
identity | cmp - "$out/inputs.sha256"
for arm in a2 b1 b2; do cmp "$out/a1.obs" "$out/$arm.obs"; done
echo 'Silver host startup, list, save and stop matched twice' | tee "$out/summary"
