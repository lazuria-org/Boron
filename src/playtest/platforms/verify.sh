#!/usr/bin/env bash
# Exercise each published artifact in isolation with the local Worldline SDK.
set -euo pipefail
work=$1
sdk=${WORLDLINE_SDK:-$HOME/.local/share/worldline/v1}
export WL_REFERENCE_JAR=${WL_REFERENCE_JAR:-${WORLDLINE_HOME:-$HOME/.local/share/worldline/independent-3}/inputs/artifacts/minecraft-b1.7.3-client.jar}
export GAME_JDK=${GAME_JDK:-$HOME/.local/share/jdk/8}
mkdir "$work/shared"
cp src/playtest/lab/{Experiment,SaveExperiment}.java "$work/shared/"
cmp build/boron.jar build/dist/boron-lazuria.jar
for edition in lazuria classic stationapi; do
  jar=build/dist/boron-$edition.jar
  echo "Worldline $edition"
  cmp "$work/dist/boron-$edition.jar" "$jar"
  jar tf "$jar" >"$work/contents"
  reject() { if grep -E "$1" "$work/contents"; then echo "Unexpected entry in $jar" >&2; exit 1; fi; }
  reject '^(net/minecraft/|org/objectweb/|lazuria/|worldline/|RouteClient|mod_BoronProbe)'
  case $edition in
    lazuria)
      reject '^boron.mixins.json|^dev/boron/(Station|Classic|mixin/)'
      grep -qx dev/boron/Boron.class "$work/contents"
      ;;
    classic)
      reject '^fabric.mod.json|^dev/boron/(Station|Boron|mixin/)'
      grep -qx ASM-LICENSE.txt "$work/contents"
      "${GAME_JDK:?Java 8 home}/bin/java" "-javaagent:$jar=client" -version >"$work/empty" 2>&1
      grep -q 'Boron classic inactive' "$work/empty"
      bash src/playtest/platforms/install.sh "$jar" "$work"
      ;;
    stationapi)
      reject '^dev/boron/(Boron|Classic|Terrain|Render|Mesh|Horizon)'
      grep -qx fabric.mod.json "$work/contents"
      ;;
  esac
  "$sdk/playtest" bake driver src/playtest/probes "$work/$edition.driver.jar" "$jar" "$sdk/probe.jar"
  "$sdk/wl" check "$jar" "$work/$edition.driver.jar"
  (
    driver=src/playtest/lab
    if [[ $edition == stationapi ]]; then
      export GAME_JDK=$JAVA_HOME
      driver=$work/shared
    else
      "$sdk/experiment.sh" "$jar" "$driver" chamber terrain 173
    fi
    for scenario in chunks visibility saves; do
      "$sdk/experiment.sh" "$jar" "$driver" chamber "$scenario" 173
      "$sdk/experiment.sh" "$jar" "$driver" lab "$scenario" 173
    done
    "$sdk/experiment.sh" "$jar" src/playtest/performance/writes lab writes 173
    "$sdk/experiment.sh" "$jar" src/playtest/performance/reads lab reads 173
    "$sdk/experiment.sh" "$jar" src/playtest/performance/sectors lab sectors 173
  )
  cmp "$work/dist/boron-$edition.jar" "$jar"
done
(cd build/dist && sha256sum -c SHA256SUMS)
