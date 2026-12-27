#!/usr/bin/env bash
# Private disposable paths only. The caller owns and clears the temporary directory.
set -euo pipefail
sandbox=$1/preparation
mkdir "$sandbox"
./boron prepare "$sandbox/New level" -173 2 -1 0 >"$sandbox/output"
grep -F 'center=-1,0 radius=2 verified=49 time=0' "$sandbox/output"
test -s "$sandbox/New level/level.dat"
test -s "$sandbox/New level/region/r.-1.-1.mcr"
test -s "$sandbox/New level/region/r.0.0.mcr"
snapshot() {
  (cd "$sandbox/New level" && find . -type f -print0 | sort -z | xargs -0 sha256sum)
}
snapshot >"$sandbox/original"
if ./boron prepare "$sandbox/New level" 7 1 >"$sandbox/refusal" 2>&1; then exit 1; fi
grep -Fq FileAlreadyExistsException "$sandbox/refusal"
snapshot >"$sandbox/after"
cmp "$sandbox/original" "$sandbox/after"
if ./boron prepare "$sandbox/invalid" 7 15 >"$sandbox/range" 2>&1; then exit 1; fi
grep -Fq 'radius must be' "$sandbox/range"
test ! -e "$sandbox/invalid"
echo 'offline preparation, range and existing-world checks passed'
