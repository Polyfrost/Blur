#!/usr/bin/env bash
set -uo pipefail
node=$1
mc=${node%-*}
jar=$(ls versions/$node/build/libs/*.jar | grep -v sources)
echo "== $node $(basename "$jar")"
bad=0
for s in View Edit Sign; do
    out=$(javap -v -p -cp "$jar" eu.midnightdust.blur.mixin.MixinBook${s}Screen)
    mixin=$(grep -oE 'value=\[class L[^;]+;' <<<"$out" | head -1 | sed 's/.*class L//;s/;$//')
    target=$(grep -oE 'target="[^"]+"' <<<"$out" | head -1)
    echo "MixinBook${s}Screen @Mixin($mixin) $target"
    if [[ $s == Sign && ( $mc == 1.21.1 || $mc == 1.21.5 ) && -z $target ]]; then continue; fi
    case $mc in
        1.21.1|1.21.5|1.21.8) [[ $target != *IIF* && $target == *"$mixin;"* ]] || bad=1 ;;
        26.4) [[ $target != *IIF* && $target == *';)V"' ]] || bad=1 ;;
        *) [[ $target == *'IIF)V"' ]] || bad=1 ;;
    esac
    if [[ $node == *-fabric && $mc == 1.* ]]; then [[ $target == *';method_'* ]] || bad=1; fi
done
[ $bad = 0 ] && echo "$node targets ok" || { echo "$node targets WRONG"; exit 1; }
