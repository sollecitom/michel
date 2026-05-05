#!/usr/bin/env bash
# start.sh — convenience launcher for the Michel command processor.
#
# Builds (incrementally) and runs the :app module via the Gradle wrapper.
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
exec ./gradlew --quiet --console=plain \
    -Pmichel.workdir="$WORKDIR" \
    :app:run
