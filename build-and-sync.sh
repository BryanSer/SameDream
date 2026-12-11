#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Same Dream — Production Build & Cloudflare Sync Script
# 1. Clean stale WasmJS cache & compile shared-core JS + Compose WasmJS
# 2. Sync outputs to deploy/cloudflare-web/{src/engine,public}
# 3. Strip *.map sourcemaps from public/
# 4. Inject parallel <link rel="preload"> tags, SHA-256 cache-busted entry JS,
#    and exact raw byte budget into public/index.html
# 5. Generate Cloudflare Static Assets public/_headers for immutable caching
# ==============================================================================

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="$ROOT_DIR/deploy/cloudflare-web"
PUBLIC_DIR="$DEPLOY_DIR/public"
ENGINE_DIR="$DEPLOY_DIR/src/engine"
ENTRY_JS="samedreamWeb.js"

SKIP_GRADLE=0
for arg in "$@"; do
  case "$arg" in
    --skip-gradle) SKIP_GRADLE=1 ;;
  esac
done

if [[ "$SKIP_GRADLE" -eq 0 ]]; then
  echo "==> Cleaning stale WasmJS incremental caches..."
  rm -rf "$ROOT_DIR/composeApp/build/compileSync" \
         "$ROOT_DIR/composeApp/build/dist" \
         "$ROOT_DIR/composeApp/build/kotlin-webpack"

  echo "==> Building shared-core JS library & Compose WasmJS production bundle..."
  (
    cd "$ROOT_DIR"
    ./gradlew :shared-core:jsBrowserProductionLibraryDistribution \
              :composeApp:wasmJsBrowserDistribution \
              --max-workers=2 --no-daemon
  )
fi

echo "==> Syncing shared-core JS engine -> deploy/cloudflare-web/src/engine/"
rm -rf "$ENGINE_DIR"
mkdir -p "$ENGINE_DIR"
cp "$ROOT_DIR/shared-core/build/dist/js/productionLibrary/"*.mjs "$ENGINE_DIR/"

echo "==> Syncing Compose WasmJS bundle -> deploy/cloudflare-web/public/"
rm -rf "$PUBLIC_DIR"
mkdir -p "$PUBLIC_DIR"
cp -R "$ROOT_DIR/composeApp/build/dist/wasmJs/productionExecutable/"* "$PUBLIC_DIR/"

echo "==> Removing *.map sourcemaps from production public/..."
find "$PUBLIC_DIR" -name "*.map" -type f -delete

echo "==> Injecting parallel <link rel=\"preload\"> tags, JS hash, and byte budget..."
python3 - "$PUBLIC_DIR" "$ENTRY_JS" <<'PY'
import hashlib, os, re, sys

public_dir, entry_js = sys.argv[1], sys.argv[2]
index_path = os.path.join(public_dir, "index.html")
entry_path = os.path.join(public_dir, entry_js)

if not os.path.isfile(entry_path):
    raise SystemExit(f"Error: entry JS not found at {entry_path}")
if not os.path.isfile(index_path):
    raise SystemExit(f"Error: index.html not found at {index_path}")

entry_bytes = open(entry_path, "rb").read()
entry_hash = hashlib.sha256(entry_bytes).hexdigest()[:10]
entry_href = f"{entry_js}?v={entry_hash}"

wasm_files = sorted(
    f for f in os.listdir(public_dir)
    if f.endswith(".wasm") and os.path.isfile(os.path.join(public_dir, f))
)

font_files = []
for dp, _, files in os.walk(public_dir):
    for fn in sorted(files):
        if fn.lower().endswith((".ttf", ".otf")):
            rel = os.path.relpath(os.path.join(dp, fn), public_dir).replace(os.sep, "/")
            font_files.append(rel)
font_files.sort()

# Compute exact raw byte budget tracked by the streaming fetch interceptor (.wasm + fonts)
byte_budget = 0
for wf in wasm_files:
    byte_budget += os.path.getsize(os.path.join(public_dir, wf))
for ff in font_files:
    byte_budget += os.path.getsize(os.path.join(public_dir, ff))

preload_lines = [
    f'  <link rel="preload" href="{entry_href}" as="script" />',
]
for wf in wasm_files:
    preload_lines.append(f'  <link rel="preload" href="{wf}" as="fetch" crossorigin="anonymous" />')
for ff in font_files:
    preload_lines.append(f'  <link rel="preload" href="{ff}" as="fetch" crossorigin="anonymous" />')

preloads_block = "\n".join(preload_lines)

html = open(index_path, encoding="utf-8").read()
if "<!-- APP_PRELOADS -->" not in html:
    raise SystemExit("Error: <!-- APP_PRELOADS --> placeholder missing in index.html")

html = html.replace("<!-- APP_PRELOADS -->", preloads_block.lstrip(), 1)
html = re.sub(
    r'/\*__APP_BYTE_BUDGET__\*/\d+',
    f'/*__APP_BYTE_BUDGET__*/{byte_budget}',
    html,
    count=1,
)
html = html.replace(
    f'<script src="{entry_js}"></script>',
    f'<script src="{entry_href}"></script>',
    1,
)

open(index_path, "w", encoding="utf-8").write(html)

print(f"  Entry JS   : {entry_href} ({len(entry_bytes) / 1024:.1f} KB)")
print(f"  Wasm files : {', '.join(wasm_files)}")
print(f"  Font files : {', '.join(font_files)}")
print(f"  Byte budget: {byte_budget:,} bytes ({byte_budget / (1024 * 1024):.2f} MB)")
PY

echo "==> Writing Cloudflare static asset cache rules -> deploy/cloudflare-web/public/_headers"
cat > "$PUBLIC_DIR/_headers" <<EOF
/*.wasm
  Cache-Control: public, max-age=31536000, immutable

/$ENTRY_JS
  Cache-Control: public, max-age=31536000, immutable

/composeResources/*
  Cache-Control: public, max-age=2592000, stale-while-revalidate=604800

/
  Cache-Control: public, max-age=0, must-revalidate

/index.html
  Cache-Control: public, max-age=0, must-revalidate
EOF

MAP_COUNT="$(find "$PUBLIC_DIR" -name "*.map" -type f | wc -l | tr -d ' ')"
echo "==> Sync complete! Remaining *.map files: $MAP_COUNT"
