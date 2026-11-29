#!/usr/bin/env bash
# Installs the TumPlanner desktop app on Arch Linux (and derivatives such as CachyOS) as a pacman package.
#
#   packaging/arch/install.sh          build from this checkout (needs JDK and Android SDK, like ./gradlew build)
#   packaging/arch/install.sh --ci     download the .deb of the newest dev build from GitHub (needs `gh auth login`)
#
# Update: run it again. Remove: sudo pacman -R tumplanner
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
root="$(cd "$here/../.." && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

case "${1:-}" in
    --ci)
        repo="$(git -C "$root" remote get-url origin | sed -E 's#(\.git)?$##; s#^.*github\.com[:/]##')"
        tag="$(gh release list --repo "$repo" --limit 50 --json tagName --jq '.[].tagName' | grep '^dev-' | sort -t- -k2 -n -r | head -n1)"
        [[ -n "$tag" ]] || { echo "No dev-* release found in $repo." >&2; exit 1; }
        echo "Downloading $tag from $repo"
        gh release download "$tag" --repo "$repo" --pattern '*.deb' --dir "$work/deb"
        deb="$(ls "$work"/deb/*.deb | head -n1)"
        # A .deb is an ar archive with data.tar.* inside; bsdtar reads both.
        mkdir -p "$work/extract"
        bsdtar -xOf "$deb" 'data.tar*' | bsdtar -xf - -C "$work/extract"
        app_dir="$(dirname "$(dirname "$(find "$work/extract" -path '*/bin/TumPlanner' -type f | head -n1)")")"
        version="1.0.${tag#dev-}"
        ;;
    "")
        echo "Building the app from $root"
        (cd "$root" && ./gradlew :composeApp:createDistributable --console=plain)
        app_dir="$root/composeApp/build/compose/binaries/main/app/TumPlanner"
        version="1.0.0.r$(git -C "$root" rev-list --count HEAD).g$(git -C "$root" rev-parse --short HEAD)"
        ;;
    *)
        sed -n '2,8p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
        exit 1
        ;;
esac

[[ -x "$app_dir/bin/TumPlanner" ]] || { echo "No app found at $app_dir." >&2; exit 1; }

cp "$here/PKGBUILD" "$work/"
cd "$work"
TUMPLANNER_APP_DIR="$app_dir" TUMPLANNER_VERSION="$version" makepkg --force --cleanbuild --syncdeps --install --needed
