#!/usr/bin/env bash
# Calibrate the private recorder even without a game install. Run from the checkout.
set -euo pipefail
umask 077
asm=$(realpath "${BORON_DEPS:-$HOME/.local/share/lazuria/boron-173}/asm-9.10.1.jar")
work=$(mktemp -d "${TMPDIR:-/tmp}/frame-flight.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
javac -Xlint:all -Werror --release 21 -proc:none -cp "$asm" -d "$work/agent" src/playtest/performance/FrameFlight.java
cd "$work"
printf 'Premain-Class: FrameFlight\n' >manifest
jar --create --file flight.jar --manifest manifest -C agent .
cat >AeroClient.java <<'JAVA'
final class AeroClient {
    static final class Machines {}
    void move(int frame,int count) throws InterruptedException {
        if (frame==162) Thread.sleep(140);
    }
    void runScene(Machines machines,int lap,int phase) throws InterruptedException {
        for (int i=0;i<960;i++) move(i,960);
    }
    public static void main(String[] args) throws InterruptedException {
        new AeroClient().runScene(new Machines(),1,0);
        Runtime.getRuntime().halt(0);
    }
}
JAVA
javac -proc:none --release 21 -d driver AeroClient.java
java -javaagent:flight.jar -cp "driver:$asm" AeroClient >observer.log
grep -Fx 'PLAYTEST_STALL watching movement' observer.log
grep -Fx 'PLAYTEST_STALL recording movement' observer.log
files=(slow-lap-1-*/movement.tsv)
[[ ${#files[@]} == 1 ]]
awk -F '\t' 'NR==164 {found=($1==162 && $3>=100000000)} END {exit !(found && NR==961)}' "${files[0]}"
jfr print --events jdk.ThreadSleep "${files[0]%/*}/flight.jfr" >sleep.txt
grep -F 'AeroClient.move(' sleep.txt
echo 'Flight recorder retained the delayed movement before JVM halt.'
