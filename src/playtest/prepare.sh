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
# A start just west of zero and a southbound path exercise floor division
# and independent X/Z strides. The extra ring is included in the readback.
./boron prepare "$sandbox/route" 777777 route 1 80 -1 0 >"$sandbox/route.log"
grep -F 'route=-1,0..0,80 verified=672 time=0 bounds=-12,-11..11,16' "$sandbox/route.log"
test -s "$sandbox/route/region/r.-1.-1.mcr"
test -s "$sandbox/route/region/r.0.0.mcr"
if ./boron prepare "$sandbox/New level" 7 route 0 80 0 0 >"$sandbox/exists" 2>&1; then exit 1; fi
grep -Fq FileAlreadyExistsException "$sandbox/exists"
snapshot | cmp - "$sandbox/original"
if ./boron prepare "$sandbox/long" 7 route 65536 0 0 0 >"$sandbox/budget" 2>&1; then exit 1; fi
grep -Fq 'route exceeds' "$sandbox/budget"
test ! -e "$sandbox/long"
if ./boron prepare "$sandbox/overflow" 7 route 2147483647 0 1 0 >"$sandbox/bounds" 2>&1; then exit 1; fi
grep -Fq 'route outside world' "$sandbox/bounds"
test ! -e "$sandbox/overflow"
echo 'offline preparation, range and existing-world checks passed'
