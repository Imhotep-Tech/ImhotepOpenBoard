#!/bin/zsh
# Builds ImhotepOpenBoard release artifacts locally on your MacBook (zero GitHub Actions quota):
#   - dist/ImhotepOpenBoard-<version>.dmg
#   - dist/ImhotepOpenBoard-<version>-android-arm64.apk
#
# Usage:
#   ./release.sh                     # build both .dmg and .apk (default VERSION=1.0.0)
#   VERSION=1.1.0 ./release.sh       # build with a custom version
#   ./release.sh --install           # also install the APK onto a connected ADB phone
#   ./release.sh --upload            # also upload dist/*.dmg & dist/*.apk to GitHub Release v<version> (requires `gh`)
set -euo pipefail
here=${0:A:h}
cd "$here"

version=${VERSION:-1.0.0}
do_install=0
do_upload=0
for arg in "$@"; do
  case "$arg" in
    --install) do_install=1 ;;
    --upload)  do_upload=1 ;;
    *) echo "Unknown option: $arg" >&2; exit 1 ;;
  esac
done

mkdir -p dist

echo "==> 1/2 Building macOS DMG (ImhotepOpenBoard v$version)"
VERSION="$version" ./build.sh --dmg
cp "dist/ImhotepOpenBoard-$version.dmg" dist/ImhotepOpenBoard.dmg

echo "==> 2/2 Building Android arm64 APK (ImhotepOpenBoard v$version)"
./android/build-rust.sh
(cd android && ./gradlew assembleRelease --quiet)
cp android/app/build/outputs/apk/release/app-release.apk "dist/ImhotepOpenBoard-$version-android-arm64.apk"
cp "dist/ImhotepOpenBoard-$version-android-arm64.apk" dist/ImhotepOpenBoard-android-arm64.apk

echo ""
echo "Built release artifacts in dist/:"
ls -lh "dist/ImhotepOpenBoard-$version.dmg" "dist/ImhotepOpenBoard-$version-android-arm64.apk"

if [[ $do_install -eq 1 ]]; then
  echo ""
  echo "==> Installing APK onto connected Android device..."
  adb install -r "dist/ImhotepOpenBoard-$version-android-arm64.apk"
fi

if [[ $do_upload -eq 1 ]]; then
  if ! command -v gh >/dev/null 2>&1; then
    echo "GitHub CLI (gh) not found. Install with 'brew install gh' or upload dist/ files manually on GitHub Releases." >&2
    exit 1
  fi
  tag="v$version"
  echo ""
  echo "==> Publishing GitHub Release $tag..."
  if gh release view "$tag" >/dev/null 2>&1; then
    gh release upload "$tag" \
      "dist/ImhotepOpenBoard-$version.dmg" \
      "dist/ImhotepOpenBoard.dmg" \
      "dist/ImhotepOpenBoard-$version-android-arm64.apk" \
      "dist/ImhotepOpenBoard-android-arm64.apk" \
      --clobber
  else
    gh release create "$tag" \
      "dist/ImhotepOpenBoard-$version.dmg" \
      "dist/ImhotepOpenBoard.dmg" \
      "dist/ImhotepOpenBoard-$version-android-arm64.apk" \
      "dist/ImhotepOpenBoard-android-arm64.apk" \
      --title "ImhotepOpenBoard $version" \
      --generate-notes
  fi
fi
