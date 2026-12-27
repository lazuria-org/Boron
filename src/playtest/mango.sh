#!/usr/bin/env bash
# Compare only completed Worldline captures. Keep timing separate from delivery.
set -euo pipefail
report=$1
unresolved=0
for name in control candidate; do
  verdict=$(sed -n 's/^  "verdict": "\([a-z]*\)".*/\1/p' "$report/$name/report.json")
  case $verdict in
    pass) ;;
    unresolved) unresolved=1 ;;
    *) echo "Missing or failed $name verdict" >&2; exit 1 ;;
  esac
  for arm in solo1 solo2 host1 host2; do
    base=$report/$name/$arm
    [[ $(grep -c '^ROUTE row ' "$base.obs") == 12 ]]
    grep -Fxq 'ROUTE done' "$base.obs"
    if [[ $name == candidate ]]; then
      grep -Fxq 'BORON_READY client' "$base.log"
      if grep -Eq '^BORON_(TERRAIN|RENDER) ' "$base.log"; then
        echo "Unexpected terrain transform in headless $arm" >&2
        exit 1
      fi
    elif grep -q '^BORON_' "$base.log"; then
      echo "Boron found in control $arm" >&2
      exit 1
    fi
    grep '^ROUTE row ' "$base.obs" | cut -d' ' -f1-9 >"$base.delivery"
    grep '^ROUTE row ' "$base.obs" | cut -d' ' -f3,4,10 >"$base.first"
  done
done
for arm in solo1 solo2 host1 host2; do
  diff -u "$report/control/$arm.delivery" "$report/candidate/$arm.delivery"
  if ! cmp -s "$report/control/$arm.first" "$report/candidate/$arm.first"; then
    echo "First observed transfer tick differs in $arm" >&2
    unresolved=1
  fi
done
if ((unresolved)); then
  echo 'Mango unresolved. Delivery rows matched at 240 ticks. Check arm verdicts and *.first.' | tee "$report/summary"
  exit 2
fi
echo 'Mango transfers matched at 240 world ticks' | tee "$report/summary"
