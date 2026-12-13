#!/usr/bin/env bash
# Builds libopenboard_core.so for Android and generates UniFFI Kotlin bindings.
#
# Usage:
#   ./android/build-rust.sh                  # builds arm64-v8a (release) + Kotlin bindings
#   ./android/build-rust.sh --all-abis       # builds arm64-v8a + x86_64 + Kotlin bindings
#   ./android/build-rust.sh --debug          # debug Rust build (faster iteration)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CORE_DIR="$ROOT_DIR/core"
ANDROID_DIR="$ROOT_DIR/android"
JNI_LIBS_DIR="$ANDROID_DIR/app/src/main/jniLibs"
KOTLIN_OUT_DIR="$ANDROID_DIR/app/src/main/java"

# Ensure Homebrew rustup / cargo are on PATH if present
[[ -d /opt/homebrew/opt/rustup/bin ]] && export PATH="/opt/homebrew/opt/rustup/bin:$PATH"
[[ -d "$HOME/.cargo/bin" ]] && export PATH="$HOME/.cargo/bin:$PATH"

PROFILE="release"
CARGO_PROFILE_FLAG="--release"
ABIS=("arm64-v8a")

for arg in "$@"; do
  case "$arg" in
    --debug)
      PROFILE="debug"
      CARGO_PROFILE_FLAG=""
      ;;
    --all-abis)
      ABIS=("arm64-v8a" "x86_64")
      ;;
    *)
      echo "Unknown option: $arg" >&2
      exit 1
      ;;
  esac
done

# Locate Android SDK & NDK
ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
if [[ ! -d "$ANDROID_SDK" ]]; then
  echo "Android SDK not found. Set ANDROID_HOME." >&2
  exit 1
fi

if [[ -n "${ANDROID_NDK_HOME:-}" && -d "$ANDROID_NDK_HOME" ]]; then
  NDK_DIR="$ANDROID_NDK_HOME"
else
  NDK_DIR="$(ls -d "$ANDROID_SDK"/ndk/* 2>/dev/null | sort -V | tail -n 1 || true)"
fi

if [[ -z "$NDK_DIR" || ! -d "$NDK_DIR" ]]; then
  echo "Android NDK not found under $ANDROID_SDK/ndk. Install NDK via sdkmanager." >&2
  exit 1
fi

HOST_TAG="$(ls "$NDK_DIR/toolchains/llvm/prebuilt" | head -n 1)"
TOOLCHAIN_BIN="$NDK_DIR/toolchains/llvm/prebuilt/$HOST_TAG/bin"
API_LEVEL=26

echo "Using NDK: $NDK_DIR ($HOST_TAG)"

mkdir -p "$JNI_LIBS_DIR" "$KOTLIN_OUT_DIR"

build_abi() {
  local abi="$1"
  local rust_target=""
  local clang_prefix=""
  local target_env=""

  case "$abi" in
    arm64-v8a)
      rust_target="aarch64-linux-android"
      clang_prefix="aarch64-linux-android${API_LEVEL}"
      target_env="AARCH64_LINUX_ANDROID"
      ;;
    x86_64)
      rust_target="x86_64-linux-android"
      clang_prefix="x86_64-linux-android${API_LEVEL}"
      target_env="X86_64_LINUX_ANDROID"
      ;;
    *)
      echo "Unsupported ABI: $abi" >&2
      exit 1
      ;;
  esac

  local cc="$TOOLCHAIN_BIN/${clang_prefix}-clang"
  local cxx="$TOOLCHAIN_BIN/${clang_prefix}-clang++"
  local ar="$TOOLCHAIN_BIN/llvm-ar"
  local ranlib="$TOOLCHAIN_BIN/llvm-ranlib"

  if [[ ! -x "$cc" ]]; then
    echo "NDK compiler not found: $cc" >&2
    exit 1
  fi

  echo "Building openboard-core for $abi ($rust_target, $PROFILE)..."
  (
    cd "$CORE_DIR"
    export "CC_${rust_target//-/_}=$cc"
    export "CXX_${rust_target//-/_}=$cxx"
    export "AR_${rust_target//-/_}=$ar"
    export "RANLIB_${rust_target//-/_}=$ranlib"
    export "CARGO_TARGET_${target_env}_LINKER=$cc"
    export "CARGO_TARGET_${target_env}_AR=$ar"
    # 16 KB ELF page-size alignment required by Android 15+ devices
    export "CARGO_TARGET_${target_env}_RUSTFLAGS=-C link-arg=-Wl,-z,max-page-size=16384"
    # libsqlite3-sys (rusqlite bundled) respects CC_<target>
    cargo build --lib $CARGO_PROFILE_FLAG --target "$rust_target"
  )

  local so_src="$CORE_DIR/target/$rust_target/$PROFILE/libopenboard_core.so"
  local so_dst="$JNI_LIBS_DIR/$abi/libopenboard_core.so"
  mkdir -p "$(dirname "$so_dst")"
  cp "$so_src" "$so_dst"
  echo "Copied $so_dst ($(du -h "$so_dst" | awk '{print $1}'))"
}

for abi in "${ABIS[@]}"; do
  build_abi "$abi"
done

# Generate UniFFI Kotlin bindings from the freshly built arm64-v8a .so
PRIMARY_SO="$JNI_LIBS_DIR/arm64-v8a/libopenboard_core.so"
echo "Generating UniFFI Kotlin bindings..."
(
  cd "$CORE_DIR"
  cargo run --release --quiet --bin uniffi-bindgen -- \
    generate --library "$PRIMARY_SO" --language kotlin --out-dir "$KOTLIN_OUT_DIR"
)

# Work around UniFFI Kotlin generator collision when a Rust Error variant has a field named `message`
# (which collides with Kotlin's Throwable.message).
KT_FILE="$KOTLIN_OUT_DIR/uniffi/openboard_core/openboard_core.kt"
python3 - "$KT_FILE" <<'PY'
import sys, pathlib
p = pathlib.Path(sys.argv[1])
src = p.read_text(encoding="utf-8")
start = src.find("sealed class CoreException:")
end = src.find("\n\n\n\nenum class ImportMode", start)
if start != -1 and end != -1:
    block = src[start:end]
    block = block.replace("val `message`: kotlin.String", "val `errorMessage`: kotlin.String")
    block = block.replace('"message=${ `message` }"', "`errorMessage`")
    block = block.replace("value.`message`", "value.`errorMessage`")
    src = src[:start] + block + src[end:]
    p.write_text(src, encoding="utf-8")
PY

echo "Done! Kotlin bindings at $KT_FILE"
