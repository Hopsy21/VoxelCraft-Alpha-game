#!/bin/sh
# Builds the studio core and runs its tests on a PC (needs cmake, a C++17 compiler and zlib).
set -e
cd "$(dirname "$0")/.."
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release >/dev/null
cmake --build build -j8
./build/vcstudio_tests
./build/vcstudio check templates/starter
