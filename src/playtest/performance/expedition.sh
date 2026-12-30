#!/usr/bin/env bash
# Local official server, independent scratch home per arm. Keep only logs and the input manifest.
set -euo pipefail
umask 077
work=$(realpath -m "$1")
profile=${2:-standard}
case $profile in
    standard|8|50|gc) ;;
    *) exit 2 ;;
esac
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
    path=${5:-standard}
    key=$arm-$players-$seed
    if [[ $path != standard ]];then key=$key-$path;fi
    home=$scratch/$key
    trace=$work/$key.log
    mkdir "$home"
    cd "$home"
    printf 'server-ip=127.0.0.1\nserver-port=29821\nlevel-seed=%s\nview-distance=6\nmax-players=50\nspawn-monsters=false\nspawn-animals=false\nallow-flight=true\nonline-mode=false\nallow-nether=false\n' "$seed" >server.properties
    args=()
    if [[ $arm == candidate ]];then args+=("-javaagent:$jar=server");fi
    heap=(-Xms1g -Xmx2300m)
    collector=(-XX:+UseSerialGC)
    if [[ $profile == 8 || $profile == 50 ]];then heap=(-Xms2g -Xmx6g);fi
    if [[ $profile == 8 || $profile == 50 || $path == g1 ]];then
        collector=(-XX:+UseG1GC -XX:MaxGCPauseMillis=40)
    fi
    if [[ $profile == gc ]];then
        args+=("-XX:StartFlightRecording=filename=$work/$key.jfr,settings=profile,dumponexit=true")
    fi
    timeout -k 6 900 "$vm" -XX:ActiveProcessorCount=6 "${collector[@]}" "${heap[@]}" -Duser.home="$home" \
        "${args[@]}" "-javaagent:$work/meter.jar" -cp "$work/meter.jar:$server:$asm" Expedition "$players" "$length" "$seed" "$path" </dev/null >"$trace" 2>&1 || { tail -18 "$trace";exit 1; }
    if grep -E 'aborting lighting|\[SEVERE\]|AssertionError|Exception in thread' "$trace";then exit 1;fi
    if [[ $profile == 50 && $arm == candidate ]];then
        grep -Fxq 'BORON_MEMBERSHIP dj' "$trace"
        grep -Fxq 'BORON_SCHEDULE ki' "$trace"
    fi
    echo "$arm $players $seed"
    grep -E '^(GUEST |EXPEDITION |TIME |ROUTE )' "$trace"
    grep -Fxq 'EXPEDITION saved' "$trace"
)

printf '%s\n' "$profile" >"$work/profile-$profile"
sha256sum "$jar" "$server" "$asm" "$vm" "$work/meter.jar" "$src"/Expedition*.java "$work/profile-$profile" >"$work/inputs.sha256"
if [[ $profile == gc ]];then
    for mode in serial g1;do run candidate 4 320 -173 "$mode";done
elif [[ $profile == 50 ]];then
    for mode in shared spread;do
        order=(control candidate)
        if [[ $mode == spread ]];then order=(candidate control);fi
        for arm in "${order[@]}";do run "$arm" 50 320 173 "$mode";done
        cmp <(grep '^CHUNK ' "$work/control-50-173-$mode.log") <(grep '^CHUNK ' "$work/candidate-50-173-$mode.log")
    done
else
    lanes=(2 4)
    if [[ $profile == 8 ]];then lanes=(8);fi
    for seed in 173 -173;do
        order=(control candidate)
        if [[ $seed == -173 ]];then order=(candidate control);fi
        for n in "${lanes[@]}";do
            for arm in "${order[@]}";do run "$arm" "$n" 320 "$seed";done
            cmp <(grep '^CHUNK ' "$work/control-$n-$seed.log") <(grep '^CHUNK ' "$work/candidate-$n-$seed.log")
        done
    done
fi
sha256sum -c --quiet "$work/inputs.sha256"
