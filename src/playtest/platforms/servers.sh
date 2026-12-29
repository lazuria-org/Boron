#!/usr/bin/env bash
# Independent control and candidate hosts. All data and logs stay in a fresh private directory.
set -euo pipefail
umask 077
dist=$(realpath build/dist)
game=$(realpath "${SERVER_JAR:?original Beta server}")
libs=$(realpath "${BABRIC_LIBS:?Babric runtime libraries}")
api=$(realpath "${STATION_API:?StationAPI jar}")
printf '%s  %s\n' 033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d "$game" | sha256sum --quiet -c -
out=$(mktemp -d "${TMPDIR:-/tmp}/boron-servers.XXXXXXXX")
echo "$out"
deps=${BORON_DEPS:-$HOME/.local/share/lazuria/boron-173}
mkdir "$out/palette"
unzip -p "$api" 'META-INF/jars/station-flattening-*.jar' >"$out/flatten.jar"
unzip -p "$api" 'META-INF/jars/fastutil-*.jar' >"$out/fastutil.jar"
palette="$out/palette:$out/flatten.jar:$out/fastutil.jar:$deps/asm-9.10.1.jar:$deps/asm-tree-9.10.1.jar:$libs/*:$dist/boron-stationapi.jar"
javac -proc:none --release 17 -Xlint:all,-options -Werror -cp "$palette" -d "$out/palette" src/playtest/platforms/PaletteTest.java
java -cp "$palette" dev.boron.PaletteTest ${BORON_PALETTE_CAPTURE:+"$BORON_PALETTE_CAPTURE"}
javac -proc:none --release 17 -Xlint:all,-options -Werror -d "$out/audit" src/playtest/platforms/StateAudit.java
printf 'Premain-Class: StateAudit\n' >"$out/manifest"
jar cfm "$out/audit.jar" "$out/manifest" -C "$out/audit" .
# The seed alone leaves the starting region dependent on spawn selection.
# Generate once with the original server and give all arms the same bytes.
./boron prepare "$out/starter" 777777 14
run() (
  side=$1 arm=$2
  home=$out/$side-$arm
  mkdir -p "$home/mods"
  cd "$home"
  cp -R "$out/starter" world
  # Use the same seed and disable spontaneous spawns in the fixture.
  printf '%s\n' server-ip=127.0.0.1 server-port="${BORON_TEST_PORT:-29843}" level-name=world level-seed=777777 spawn-monsters=false spawn-animals=false >server.properties
  args=(-Xmx800m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Djava.awt.headless=true -Duser.home="$home")
  if [[ $side == classic ]]; then
    vm=${GAME_JDK:?Java 8 home}/bin/java
    if [[ $arm == candidate ]]; then args+=("-javaagent:$dist/boron-classic.jar=server"); fi
    if [[ $arm == local ]]; then
      "$vm" -jar "$dist/boron-classic.jar" prepare "$home/local.jar" "$game" >prepare.log
      args+=(-verbose:class -jar "$home/local.jar")
    else
      args+=(-cp "$game" net.minecraft.server.MinecraftServer)
    fi
  else
    vm=${JAVA_HOME:?Java 21 home}/bin/java
    cp "$api" mods/
    if [[ $arm == candidate ]]; then
      cp "$dist/boron-stationapi.jar" mods/
      args+=("-javaagent:$out/audit.jar")
    fi
    args+=(-Dfabric.gameVersion=b1.7.3 -cp "$libs/*:$game" net.fabricmc.loader.impl.launch.knot.KnotServer)
  fi
  mkfifo console
  exec 3<>console
  timeout -k 5 300 "$vm" "${args[@]}" nogui <console 3>&- >host.log 2>&1 &
  pid=$!
  trap 'echo stop >&3' EXIT
  # Queue commands before the first simulation tick. Polling for ready would
  # give each server a different amount of time to advance the world.
  printf 'list\nsave-all\nstop\n' >&3
  wait "$pid"
  trap - EXIT
  grep -q 'Done (' host.log
  grep -qi 'Connected players:' host.log
  grep -qi 'Save complete' host.log
  grep -qi 'Saving chunks' host.log
  grep -qi 'Stopping server' host.log
  test -s world/level.dat
  find world -name '*.mcr' -size +8192c -print -quit | grep -q .
  if grep -E 'Exception in thread|\[SEVERE\]|FAILED TO BIND|Unexpected exception' host.log; then exit 1; fi
  if [[ $arm == candidate ]]; then
    grep "BORON_READY $side" host.log
    grep 'BORON_REGION ' host.log
    grep 'BORON_REGION_IO ' host.log
    grep 'BORON_REGION_READ ' host.log
    grep 'BORON_SECTOR ' host.log
    grep 'BORON_SESSION ' host.log
    grep 'BORON_SESSION_BATCH ' host.log
    grep 'BORON_SESSION_WORLD ' host.log
    grep 'BORON_CHUNKS ' host.log
    if [[ $side == stationapi ]]; then
      grep 'BORON_PALETTE ' host.log
      grep 'BORON_STATE_WRITER ' host.log
      grep 'StationAPI verified state tags ' host.log
    fi
  elif [[ $arm == local ]]; then
    # The no-player host loads jx and he. Check the dormant jb patch in the archive separately.
    javap -classpath "$home/local.jar" -c -p jb >jb.txt
    grep -Fq 'dev/boron/ChunkIndex.read' jb.txt
    for cls in jx he; do
      grep -F "[Loaded $cls from " host.log | grep 'local.jar'
    done
    grep 'BORON_REGION jx' prepare.log
    grep 'BORON_REGION_IO jx' prepare.log
    grep 'BORON_REGION_READ jx' prepare.log
    grep 'BORON_SECTOR jx' prepare.log
    grep 'BORON_SESSION dq' prepare.log
    grep 'BORON_SESSION_WORLD dj' prepare.log
    grep 'BORON_SESSION_BATCH he' prepare.log
    grep 'BORON_SESSION_BATCH jb' prepare.log
    grep 'BORON_CHUNKS he' prepare.log
    grep 'BORON_CHUNKS jb' prepare.log
  elif grep 'BORON_' host.log; then exit 1; fi
  echo "$side $arm saved"
)
for side in classic stationapi; do
  for arm in control candidate; do run "$side" "$arm"; done
done
run classic local
javac -proc:none --release 8 -Xlint:all,-options -Werror -cp "$game" -d "$out/read" src/playtest/platforms/Readback.java
"$GAME_JDK/bin/java" -Xmx128m -cp "$out/read:$game" Readback "$out"
