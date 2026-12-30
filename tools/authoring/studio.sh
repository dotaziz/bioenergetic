#!/usr/bin/env bash
# Runs the studio with at most three copies at once, so many authors can share one computer.
# Usage: STUDIO=<studio binary> LOCKS=<folder> studio.sh check|sheet|where ...
set -euo pipefail
studio="${STUDIO:?set STUDIO to the studio binary}"
locks="${LOCKS:?set LOCKS to a folder for lock files}"
mkdir -p "$locks"
for _ in $(seq 1 600); do
  for slot in 1 2 3; do
    exec {fd}>"$locks/slot$slot"
    if flock -n "$fd"; then
      timeout 90 "$studio" "$@"
      exit
    fi
    exec {fd}>&-
  done
  sleep 0.5
done
echo "No free studio slot after five minutes" >&2
exit 3
