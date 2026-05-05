#!/usr/bin/env bash
# start.sh — convenience launcher for the Michel command processor.
#
# Builds the :app installDist (incremental) and execs the generated launcher script
# directly so the JVM is the foreground process. CTRL+C delivers SIGINT straight to
# the JVM, which lets the shutdown hook run cleanly (graceful child termination +
# stderr goodbye line).
#
# (The previous `./gradlew :app:run` flow had gradle wrap the JVM and forcefully
# kill it on SIGINT, dropping the stderr goodbye.)
#
# Usage:
#   ./start.sh                       # workdir = <michel>/ (default)
#   ./start.sh /path/to/workdir      # workdir = the given directory
#   ./start.sh -h | --help           # this help
#
# Michel creates a `.michel_state/` folder under the chosen workdir, containing three
# fixed-name files:
#   .michel_state/input    — append-only command log (JSONL)
#   .michel_state/output   — append-only event log   (JSONL)
#   .michel_state/cursor   — line offset (single integer)
#
# Per-handler context (cwd for gradle/just, root for harbor, etc.) is NOT configured here.
# It belongs in each command's payload — Michel itself is location-agnostic.
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)

case "${1:-}" in
    -h|--help)
        sed -n '/^# start.sh/,/^set -euo/p' "$0" | sed '$d' | sed 's/^# \{0,1\}//'
        exit 0
        ;;
esac

WORKDIR=${1:-$HERE}

cd "$HERE"
./gradlew --quiet --console=plain :app:installDist

# Resolve the launcher script gradle's `application` plugin generated.
LAUNCHER="$HERE/app/build/install/app/bin/app"
if [[ ! -x "$LAUNCHER" ]]; then
    echo "[start.sh] launcher not found at $LAUNCHER — installDist may have failed" >&2
    exit 1
fi

# Pass workdir via the same -D system property the gradle :run task used to set.
# The application-plugin launcher reads JVM opts from JAVA_OPTS (args after the
# script name become app args, not JVM args). `exec` makes the JVM the foreground
# process so CTRL+C reaches it directly.
JAVA_OPTS="-Dmichel.workdir=$WORKDIR" exec "$LAUNCHER"
