#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
: "${SDK:?Set ANDROID_HOME or ANDROID_SDK_ROOT}"
NDK="$SDK/ndk/28.0.13004108"
[[ -x "$NDK/ndk-build" ]] || { echo "NDK 28.0.13004108 missing" >&2; exit 1; }
REF="${1:-master}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
git clone --no-checkout https://github.com/libretro/libretro-fceumm.git "$WORK/core"
git -C "$WORK/core" checkout --detach "$REF"
git -C "$WORK/core" submodule update --init --recursive
python3 "$ROOT/patch_core_hd.py" "$WORK/core"
SHA="$(git -C "$WORK/core" rev-parse HEAD)"
[[ -f "$WORK/core/jni/Android.mk" ]] || { echo "Upstream Android.mk missing" >&2; exit 1; }
(
  cd "$WORK/core/jni"
  "$NDK/ndk-build" -j2 APP_ABI=arm64-v8a APP_PLATFORM=android-26 \
     NDK_LIBS_OUT="$WORK/libs" NDK_OUT="$WORK/obj"
)
CORE="$WORK/libs/arm64-v8a/libretro.so"
if [[ ! -f "$CORE" ]]; then
  # Upstream can rename its module. Accept only a single candidate, then check exports.
  mapfile -t candidates < <(find "$WORK/libs/arm64-v8a" -maxdepth 1 -type f -name '*.so' ! -name 'libc++_shared.so')
  [[ "${#candidates[@]}" = 1 ]] || { echo "Ambiguous core output" >&2; exit 1; }
  CORE="${candidates[0]}"
fi
python3 "$ROOT/prepare_core.py" --archive "$CORE"
mkdir -p "$ROOT/dist"
printf '%s\n' "$SHA" > "$ROOT/dist/fceumm_commit.txt"
# Include the exact checked-out source tree, including submodules, without Git databases.
tar --exclude=.git -C "$WORK" -czf "$ROOT/dist/fceumm-corresponding-source.tar.gz" core
python3 - "$ROOT/core_provenance.json" "$SHA" <<'PYCODE'
import json, sys
from pathlib import Path
p=Path(sys.argv[1]); d=json.loads(p.read_text())
d.update(upstream="https://github.com/libretro/libretro-fceumm",commit=sys.argv[2],ndk="28.0.13004108",abi="arm64-v8a")
p.write_text(json.dumps(d,indent=2)+"\n")
PYCODE
cp "$ROOT/core_provenance.json" "$ROOT/dist/"
