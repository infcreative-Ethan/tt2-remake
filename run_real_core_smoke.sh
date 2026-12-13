#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
CORE="$(realpath "$1")"
ROM="$(realpath "$2")"
JDK="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
gcc -shared -fPIC -std=c99 -Wall -Wextra -Werror -I"$JDK/include" -I"$JDK/include/linux" embedded/core_host.c embedded/core_jni.c -ldl -lm -o "$OUT/libtt2_embedded.so"
javac --release 8 -d "$OUT" embedded/java/org/tt2hd/embedded/*.java embedded/tests/RealCoreSmoke.java
java -Djava.library.path="$OUT" -cp "$OUT" RealCoreSmoke "$CORE" "$ROM"
