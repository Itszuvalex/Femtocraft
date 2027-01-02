#!/usr/bin/env bash
# Measures what a large base costs (src/main/kotlin/.../dev/DevBenchmark.kt) and prints the BENCH lines. Needs the same
# Java as any other Gradle run.
#   tools/bench.sh [server] [gradle args]  tick time and network traffic: builds the base in a fresh flat world
#   tools/bench.sh client [gradle args]    frame time of the visual effects: opens the client on one scene after another
#                                          (without a display, run it under xvfb-run); a picture of each in screenshots/
# Everything is under run/bench, with a flight recording of the run in bench.jfr (JDK Mission Control, or `jfr print`).
set -euo pipefail
cd "$(dirname "$0")/.."
side=server
case "${1:-}" in server|client) side=$1; shift ;; esac
bench=run/bench
mkdir -p $bench
echo "eula=true" > $bench/eula.txt
cat > $bench/server.properties <<'P'
level-type=minecraft\:flat
online-mode=false
spawn-monsters=false
generate-structures=false
server-port=25599
max-tick-time=-1
pause-when-empty-seconds=-1
P
run() { ./gradlew "$@" -Pbench > $bench/log.txt 2>&1 || { tail -40 $bench/log.txt; exit 1; }; }
if [ $side = server ] || [ ! -d $bench/world ]; then
    rm -rf $bench/world
    run runServer "$@"
fi
if [ $side = client ]; then
    # The server run leaves its flat world empty: play in a copy.
    rm -rf $bench/saves/bench
    mkdir -p $bench/saves
    cp -r $bench/world $bench/saves/bench
    rm -f $bench/saves/bench/session.lock
    [ -f $bench/options.txt ] || printf 'onboardAccessibility:false\nenableVsync:false\nmaxFps:260\npauseOnLostFocus:false\nrenderDistance:6\n' > $bench/options.txt
    run runClient "$@"
fi
grep -o "BENCH .*" $bench/log.txt
