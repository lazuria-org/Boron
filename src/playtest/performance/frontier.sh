#!/usr/bin/env bash
# The classic agent runs on the private server. The second, test-only agent observes it.
set -euo pipefail
umask 077
server=$(realpath "${SERVER_JAR:-${WORLDLINE_HOME:-$HOME/.local/share/worldline/independent-3}/inputs/artifacts/minecraft-b1.7.3-server.jar}")
vm=${GAME_JDK:-$HOME/.local/share/jdk/8}/bin/java
asm=${BORON_DEPS:-$HOME/.local/share/lazuria/boron-173}/asm-9.10.1.jar
jar=$(realpath build/dist/boron-classic.jar)
src=src/playtest/performance
work=$(mktemp -d "${TMPDIR:-/tmp}/frontier.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
printf '%s  %s\n' 033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d "$server" | sha256sum --quiet -c -
"$vm" -version 2>&1 | grep 'version "1\.8\.'
javac -Xlint:all,-options -Werror --release 8 -proc:none -cp "$server:$jar:$asm" -d "$work/classes" "$src"/{Frontier,FrontierAudit,ScheduledTest,ScheduledMembershipTest}.java
printf 'Premain-Class: FrontierAudit\n' >"$work/manifest"
jar --create --date=2000-01-01T00:00:00Z --file "$work/audit.jar" --manifest "$work/manifest" -C "$work/classes" .
sha256sum "$server" "$jar" "$vm" "$asm" "$work/audit.jar"
cd "$work"
run() {
  local mode=$1 seed=$2 label=$3 log=$1-$2-$3
  local opts=()
  [[ $label == control ]] || opts+=("-javaagent:$jar=server")
  [[ $mode != world ]] || opts+=("-javaagent:$work/audit.jar")
  mkdir "$log.world"
  "$vm" -XX:ActiveProcessorCount=6 -XX:+UseSerialGC -Xmx1300m "${opts[@]}" -cp "$work/audit.jar:$server:$asm" \
      Frontier "$work/$log.world" "$seed" "$mode" >"$log" 2>&1 || { tail -20 "$log" >&2; exit 1; }
  if [[ $label != control ]];then
    grep -Fxq 'BORON_FORECAST pk calls=3' "$log"
    grep -Fxq 'BORON_FORECAST_HIT mp' "$log"
  fi
  if [[ $mode == world ]];then
    # World population varies even across controls. Audit the exact noise requests in this JVM.
    grep -Fx "AUDIT sites=3 calls=3840" "$log"
  else
    grep "^FRONTIER $mode $seed 1280 " "$log" >"$log.digest"
    echo "$mode $seed $label"
    grep '^COST ' "$log"
  fi
}
for seed in 173 -173;do
  order=(control candidate)
  if [[ $seed == 173 ]];then order=(candidate control);fi
  for mode in fast turn;do
    for arm in "${order[@]}";do run "$mode" "$seed" "$arm";done
    cmp "$mode-$seed-control.digest" "$mode-$seed-candidate.digest"
    cat "$mode-$seed-control.digest"
  done
  run world "$seed" audit
done
"$vm" -cp "$work/classes:$jar" ScheduledMembershipTest
"$vm" -jar "$jar" prepare "$work/overlay.jar" "$server" >install.log
grep -Fxq 'BORON_SCHEDULE ki' install.log
grep -Fxq 'BORON_MEMBERSHIP dj' install.log
for arm in control candidate overlay;do
    args=()
    classpath="$work/classes:$server"
    if [[ $arm == overlay ]];then classpath="$work/overlay.jar:$classpath";fi
    if [[ $arm == candidate ]];then args+=("-javaagent:$jar=server");fi
    "$vm" -XX:ActiveProcessorCount=6 "${args[@]}" -cp "$classpath" ScheduledTest "$work/updates-$arm" "$work/order-$arm" >"scheduled-$arm"
    expected=dev.boron.ScheduledSet
    if [[ $arm == control ]];then expected=java.util.HashSet;fi
    grep -Fxq "MEMBERS $expected" "scheduled-$arm"
done
grep -Fxq 'BORON_SCHEDULE ki' scheduled-candidate
grep -Fxq 'BORON_MEMBERSHIP dj' scheduled-candidate
cmp order-control order-candidate
cmp order-control order-overlay
cmp <(grep '^BUCKET_KEYS ' scheduled-candidate) <(grep '^BUCKET_KEYS ' scheduled-overlay)
before=$(awk '$1=="BUCKET_KEYS" {print $2}' scheduled-control)
after=$(awk '$1=="BUCKET_KEYS" {print $2}' scheduled-candidate)
[[ $after -eq 66048 && $after -gt $before ]]
echo "Matched 66048 scheduled updates, distinct hashes $before -> $after"
