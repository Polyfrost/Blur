#!/usr/bin/env bash
set -uo pipefail
mc=$1 blur=$2 mods=$3 probe=$4 expect=$5
root=$PWD
work=$root/game
mkdir -p "$work/mods" shots
printf 'onboardAccessibility:false\nnarrator:0\npauseOnLostFocus:false\n' > "$work/options.txt"

get() { curl -fsSL --retry 3 -o "$work/mods/$(basename "$1" | sed 's/%2B/+/g')" "$1"; }
m=https://cdn.modrinth.com/data
case $mc in
    1.21.11) get $m/P7dR8mSH/versions/aBAd8A8F/fabric-api-0.141.7%2B1.21.11.jar; released=$m/NK39zBp2/versions/Pxp7AHo5/blur-fabric-6.4.0%2B1.21.11.jar ;;
    26.3) get $m/P7dR8mSH/versions/uim1dISX/fabric-api-0.170.0%2B26.3.jar; released=$m/NK39zBp2/versions/Zh4scRaX/blur-fabric-6.4.0%2B26.3.jar ;;
    26.4) get $m/P7dR8mSH/versions/ePTbzLyF/fabric-api-0.170.0%2B26.4.1.jar; released=$m/NK39zBp2/versions/tZ6p0vMX/blur-fabric-6.4.0%2B26.4.jar ;;
esac
fixed=$(ls fixed/*.jar | grep -v sources)
if [ "$blur" = released ]; then get "$released"; else cp "$fixed" "$work/mods/"; fi
if [ "$mods" = armor ]; then
    get $m/bbGCtEvb/versions/rbHOYHpD/ArmorStatues-v21.11.1-mc1.21.11-Fabric.jar
    get $m/QAGBst4M/versions/xTX7sOwU/PuzzlesLib-v21.11.13-mc1.21.11-Fabric.jar
    get $m/ohNO6lps/versions/uXrWPsCu/ForgeConfigAPIPort-v21.11.1-mc1.21.11-Fabric.jar
fi

launcher=(portablemc --main-dir "$root/mcdir" --work-dir "$work")
version=$mc
[ "$mc" = 26.4 ] && version=26.4.1
opts=""
if [ "$probe" = yes ]; then
    classes=""
    for s in View Edit Sign; do
        c=$(javap -v -p -cp "$fixed" eu.midnightdust.blur.mixin.MixinBook${s}Screen | grep -oE 'value=\[class L[^;]+;' | head -1 | sed 's/.*class L//;s/;$//;s#/#.#g')
        classes+="${classes:+,}$c"
    done
    curl -fsSL -o loader.jar https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar
    mkdir -p probe-out
    javac --release 21 -cp loader.jar -d probe-out .github/check/probe/Probe.java
    cp .github/check/probe/fabric.mod.json probe-out/
    jar cf "$work/mods/probe.jar" -C probe-out .
    opts="-Dprobe.classes=$classes"
fi
ls "$work/mods"

export JAVA_TOOL_OPTIONS="$opts"
xvfb-run -a -s '-screen 0 1280x720x24' bash -c '
    "$@" > console.log 2>&1 &
    pid=$!
    for i in $(seq 120); do
        kill -0 $pid 2>/dev/null || break
        grep -q "Sound engine started\|OpenAL initialized\|#@!@# Game crashed" "$0/logs/latest.log" 2>/dev/null && break
        sleep 5
    done
    sleep 60
    if kill -0 $pid 2>/dev/null; then echo alive > state; import -window root shots/screen.png; kill $pid; pkill -f KnotClien[t]; else echo exited > state; fi
    wait $pid
    echo "launcher exit $?"
' "$work" "${launcher[@]}" start "fabric:$version:0.20.1" -u Tester --jvm "$JAVA_HOME/bin/java"

cp console.log shots/
cp "$work/logs/latest.log" shots/ 2>/dev/null
cp -r "$work/crash-reports" shots/ 2>/dev/null
log=shots/latest.log
state=$(cat state)
echo "state: $state"
grep -E 'PROBE|Game crashed|Critical injection|InjectionError|Scanned 0|Sound engine started|MixinApplyError|Mixin apply.*failed' "$log" | head -30
ok=$(grep -c 'PROBE ok' "$log"); fail=$(grep -c 'PROBE fail' "$log")
case $expect in
    crash) [ "$state" = exited ] && grep -q 'MixinBook' "$log" ;;
    title) [ "$state" = alive ] && ! grep -q 'Game crashed\|MixinBook.*failed' "$log" && grep -q 'Sound engine started' "$log" && { [ "$probe" = no ] || [ "$ok" = 3 ]; } ;;
    probefail) [ "$fail" = 3 ] ;;
esac
result=$?
echo "expected $expect, probe ok=$ok fail=$fail, result=$result"
exit $result
