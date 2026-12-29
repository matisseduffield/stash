#!/bin/bash
# Takes the parts of Stash that have nothing to do with windows, unchanged, from its source: take.sh <stash source>
set -e
here=$(cd "$(dirname "$0")" && pwd)
for f in $(sed -n 's/^pub mod \(.*\);/\1/p' "$1/src/lib.rs"); do cp "$1/src/$f.rs" "$here/core/src/"; [ -d "$1/src/$f" ] && cp -r "$1/src/$f" "$here/core/src/"; done
cp "$1/src/wiping.rs" "$here/core/src/"
cp "$1"/assets/logos.{bin,txt} "$1"/assets/{LOGO-CREDITS,FONT-LICENSE}.txt "$here/core/assets/"
cd "$here/core" && patch -p1 < ../keys.patch
