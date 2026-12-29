#!/usr/bin/env bash
# Eigen 3.4.1 (header-only) instalado en el prefijo de la ABI con Eigen3Config.cmake.
source "$(dirname "$0")/android.sh" "$@"

rm -rf "$build/eigen"
cmake -S "$src/eigen" -B "$build/eigen" "${cmake_args[@]}" \
  -DBUILD_TESTING=OFF \
  -DEIGEN_BUILD_DOC=OFF \
  -DEIGEN_BUILD_PKGCONFIG=ON \
  -DEIGEN_BUILD_DEMOS=OFF

cmake --install "$build/eigen"
test -s "$prefix/include/eigen3/Eigen/Core"
test -s "$prefix/share/eigen3/cmake/Eigen3Config.cmake"
