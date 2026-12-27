#!/usr/bin/env bash
# Copies the canonical page translation script into the iOS app.
# Source of truth: scripts/page-translation.
#   scripts/page-translation/sync.sh          write the copy
#   scripts/page-translation/sync.sh --check  fail if the copy is out of date
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
src="$here/page-translation.js"

targets=(
    "$root/ios/ZenCompanion/Browser/Translation/page-translation.js"
)

check=0
case "${1:-}" in
    "") ;;
    --check) check=1 ;;
    *)
        echo "usage: sync.sh [--check]" >&2
        exit 2
        ;;
esac

tmp="$(mktemp)"
trap 'rm -f "$tmp"' EXIT

{
    echo "/* Source: scripts/page-translation in the Z-Sync repository."
    echo "   Do not edit this copy. */"
    cat "$src"
} > "$tmp"

status=0
for target in "${targets[@]}"; do
    if [ "$check" = 1 ]; then
        if [ -f "$target" ] && cmp -s "$tmp" "$target"; then
            echo "ok $target"
        else
            echo "stale $target" >&2
            status=1
        fi
    else
        mkdir -p "$(dirname "$target")"
        cp "$tmp" "$target"
        echo "wrote $target"
    fi
done
exit "$status"
