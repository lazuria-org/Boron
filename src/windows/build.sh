#!/usr/bin/env bash
# Cross-compile the Windows x64 session reader without a C runtime dependency.
set -euo pipefail
work=$1
headers=${MINGW_HEADERS:-/usr/share/mingw-w64/include}
if [[ ! -f $headers/windows.h ]]; then headers=$HOME/.local/share/lazuria/boron-win64/include; fi
test -s "$headers/windows.h" || { echo 'Install mingw-w64-common or set MINGW_HEADERS to its include directory.' >&2; exit 2; }
out=$work/classes/dev/boron
mkdir -p "$out"
dll=$out/boron-session-x64.dll
cat >"$work/kernel32.def" <<'END'
LIBRARY KERNEL32.dll
EXPORTS
CloseHandle
CreateFileW
GetDriveTypeW
GetFileInformationByName
GetFileInformationByHandleEx
ReadFile
END
lld-link /lib /machine:x64 /def:"$work/kernel32.def" /out:"$work/kernel32.lib"
clang --target=x86_64-w64-windows-gnu -std=c17 -O2 -Wall -Wextra -Werror -ffreestanding \
  -isystem "$headers" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
  -c src/windows/session.c -o "$work/session.obj"
lld-link /dll /noentry /nodefaultlib /machine:x64 /timestamp:0 /dynamicbase /nxcompat \
  /out:"$dll" "$work/session.obj" "$work/kernel32.lib"
digest=$(sha256sum < "$dll" | cut -c1-64)
printf 'package dev.boron; final class SessionImage { static final String SHA="%s"; }\n' "$digest" >"$work/SessionImage.java"
echo "$work/SessionImage.java" >>"$work/sources"
