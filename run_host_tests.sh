#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
ROM="$(realpath "$1")"
JDK="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
gcc -shared -fPIC -std=c99 -Wall -Wextra -Werror -I"$JDK/include" -I"$JDK/include/linux" embedded/core_host.c embedded/core_jni.c -ldl -lm -o "$OUT/libtt2_embedded.so"
gcc -shared -fPIC embedded/tests/mock_core.c -o "$OUT/libmock.so"
javac --release 8 -d "$OUT" embedded/java/org/tt2hd/embedded/*.java embedded/tests/EmbeddedCoreTest.java embedded/tests/GameLoopTest.java embedded/tests/PcmQueueTest.java
java -Djava.library.path="$OUT" -cp "$OUT" EmbeddedCoreTest "$OUT/libmock.so" "$OUT" "$ROM"
java -Djava.library.path="$OUT" -cp "$OUT" GameLoopTest "$OUT/libmock.so" "$ROM"
java -cp "$OUT" PcmQueueTest
