#!/usr/bin/env bash
# Local official server, independent scratch home per arm. Keep only logs and the input manifest.
set -euo pipefail
umask 077
work=$(realpath -m "$1")
asm=${BORON_DEPS:-$HOME/.local/share/lazuria/boron-173}/asm-9.10.1.jar
jar=$(realpath build/dist/boron-classic.jar)
src=src/playtest/performance
vm=${GAME_JDK:-$HOME/.local/share/jdk/8}/bin/java
server=$(realpath "${SERVER_JAR:-${WORLDLINE_HOME:-$HOME/.local/share/worldline/independent-3}/inputs/artifacts/minecraft-b1.7.3-server.jar}")
printf '%s  %s\n' 033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d "$server" | sha256sum --quiet -c -
"$vm" -version 2>&1 | grep 'version "1\.8\.'
mkdir "$work"
scratch=$(mktemp -d "${TMPDIR:-/tmp}/expedition.XXXXXXXX")
trap 'rm -rf -- "$scratch"' EXIT
mkdir -p "$work/classes"
javac --release 8 -Xlint:all,-options -Werror -proc:none -cp "$server:$asm" -d "$work/classes" "$src"/Expedition*.java
printf 'Premain-Class: ExpeditionMeter\n' >"$work/manifest"
jar --create --file "$work/meter.jar" --manifest "$work/manifest" -C "$work/classes" .
run() (
    arm=$1 players=$2 length=$3 seed=$4
    home=$scratch/$arm-$players-$seed
    trace=$work/$arm-$players-$seed.log
    mkdir "$home"
    cd "$home"
    printf 'server-ip=127.0.0.1\nserver-port=29821\nlevel-seed=%s\nview-distance=6\nmax-players=6\nspawn-monsters=false\nspawn-animals=false\nallow-flight=true\nonline-mode=false\nallow-nether=false\n' "$seed" >server.properties
    args=()
    if [[ $arm == candidate ]];then args+=("-javaagent:$jar=server");fi
    timeout -k 6 150 "$vm" -XX:ActiveProcessorCount=6 -XX:+UseSerialGC -Xms1g -Xmx2300m -Duser.home="$home" \
        "${args[@]}" "-javaagent:$work/meter.jar" -cp "$work/meter.jar:$server:$asm" Expedition "$players" "$length" "$seed" </dev/null >"$trace" 2>&1 || { tail -18 "$trace";exit 1; }
    if grep -E 'aborting lighting|\[SEVERE\]|AssertionError|Exception in thread' "$trace";then exit 1;fi
    echo "$arm $players $seed"
    grep -E '^(GUEST |EXPEDITION |TIME |ROUTE )' "$trace"
    grep -Fxq 'EXPEDITION saved' "$trace"
)

sha256sum "$jar" "$server" "$asm" "$vm" "$work/meter.jar" "$src"/Expedition*.java >"$work/inputs.sha256"
for seed in 173 -173;do
    order=(control candidate)
    if [[ $seed == -173 ]];then order=(candidate control);fi
    for n in 2 4;do
        for arm in "${order[@]}";do run "$arm" "$n" 320 "$seed";done
        cmp <(grep '^CHUNK ' "$work/control-$n-$seed.log") <(grep '^CHUNK ' "$work/candidate-$n-$seed.log")
    done
done
sha256sum -c --quiet "$work/inputs.sha256"
