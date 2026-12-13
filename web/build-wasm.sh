#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
OUT_DIR="$ROOT_DIR/web/src/wasm"

if ! command -v wasm-pack >/dev/null 2>&1; then
  echo "error: wasm-pack is required. Install with: brew install wasm-pack  (or: cargo install wasm-pack)" >&2
  exit 1
fi

mkdir -p "$OUT_DIR"

wasm-pack build "$ROOT_DIR/core/openboard-sync-wasm" \
  --target web \
  --release \
  --out-dir "$OUT_DIR" \
  --out-name openboard_sync_wasm

# Remove wasm-pack's inner .gitignore so generated bindings are visible to Vite and git if desired.
rm -f "$OUT_DIR/.gitignore" "$OUT_DIR/package.json"

echo "Built WASM bindings into $OUT_DIR"
