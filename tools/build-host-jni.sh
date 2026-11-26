#!/bin/sh
# Builds libjni_latinime.so for the host (Linux x86_64) so the Robolectric integration and
# screenshot tests can run the real LatinIME service.
# Usage: tools/build-host-jni.sh <output-dir>
set -e
OUT="${1:?output dir}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
mkdir -p "$OUT"
cd "$ROOT/native/jni"
SRCS=$(sed -n 's/^    \([^ ]*\.cpp\)$/\1/p' CMakeLists.txt)
${CXX:-g++} -std=c++17 -O1 -shared -fPIC -DHOST_TOOL -w -Isrc \
    -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" $SRCS -o "$OUT/libjni_latinime.so"
echo "Built $OUT/libjni_latinime.so"
