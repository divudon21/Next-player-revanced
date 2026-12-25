#!/usr/bin/env bash
set -euo pipefail

script_dir=$(cd "$(dirname "$0")" && pwd)
main_cpp="$script_dir/../../main/cpp"
mocks="$script_dir/host_mocks"
build=$(mktemp -d)
trap 'rm -rf "$build"' EXIT

cxx=${CXX:-g++}
flags=(-std=c++17 -O2 -Wall -Wextra -Wno-unused-parameter "-I$mocks" "-I$main_cpp")

for src in ffcommon.cpp ffextractor.cpp ffaudio.cpp ffvideo.cpp; do
    "$cxx" "${flags[@]}" -fsyntax-only "$main_cpp/$src"
done

"$cxx" "${flags[@]}" \
    "$script_dir/ffextractor_helpers_test.cpp" "$mocks/mock_ffmpeg.cpp" \
    -o "$build/ffextractor_helpers_test"
"$build/ffextractor_helpers_test"

"$cxx" "${flags[@]}" \
    "$script_dir/ffaudio_helpers_test.cpp" "$main_cpp/ffcommon.cpp" "$mocks/mock_ffmpeg.cpp" \
    -o "$build/ffaudio_helpers_test"
"$build/ffaudio_helpers_test"

"$cxx" "${flags[@]}" \
    "$script_dir/ffvideo_helpers_test.cpp" "$main_cpp/ffcommon.cpp" "$mocks/mock_ffmpeg.cpp" \
    -o "$build/ffvideo_helpers_test"
"$build/ffvideo_helpers_test"
