#!/usr/bin/env bash
# OpenSees v3.8.0 (binario Tcl + módulo OpenSeesPy Python 3.11) para Android NDK r30.
# Incluye SuperLU 5.1.1, UMFPACK/AMD, CSPARSE, ITPACK, ARPACK, TetGen, Triangle,
# PFEM, Reliability, Thermal, Damage, HDF5/H5DRM, Eigen3, OpenBLAS, Tcl 8.6.19
# y MUMPS 5.7.3 secuencial (METIS 64-bit, SCOTCH 64-bit, PORD) compartiendo
# libgfortran.so y libgomp.so únicas (cero libomp.so, páginas de 16 KiB).
source "$(dirname "$0")/fortran.sh" "$@"

for dep in "$prefix/lib/libopenblas.so" "$prefix/lib/libhdf5.so" \
           "$prefix/lib/libhdf5_hl.so" "$prefix/lib/libtcl8.6.so" \
           "$prefix/lib/libpython3_11.so" "$prefix/lib/libgfortran.so" \
           "$prefix/lib/libgomp.so" "$prefix/lib/libdmumps.so" \
           "$prefix/lib/libmumps_common.so" "$prefix/lib/libpord.so" \
           "$prefix/lib/libmpiseq.so" "$prefix/lib/libmetis.so" \
           "$prefix/lib/libscotch.so" "$prefix/lib/libscotcherr.so" \
           "$prefix/lib/libesmumps.so" "$prefix/include/eigen3/Eigen/Core"; do
  test -s "$dep" || { echo "Falta dependencia: $dep" >&2; exit 1; }
done

hostpy="$work/host/py311/bin/python3.11"
rt_builtins="$("$CC" -rtlib=compiler-rt -print-libgcc-file-name 2>/dev/null || true)"
test -s "$rt_builtins" || { echo "No se encontró compiler-rt builtins para $abi" >&2; exit 1; }

ops_cflags="$flags -O2 -Wno-error -Wno-implicit-function-declaration -Wno-format -I$prefix/include -I$prefix/include/eigen3"
ops_cxxflags="$flags -O2 -std=c++17 -Wno-error -Wno-c++11-narrowing -Wno-deprecated-declarations -Wno-inconsistent-missing-override -Wno-writable-strings -I$prefix/include -I$prefix/include/eigen3"
ops_fflags="-fPIC -O2 -fallow-argument-mismatch -w -I$prefix/include"
# OpenSees usa símbolos de Fortran y números complejos; enlazamos libgfortran.so, libgomp.so y compiler-rt.
ops_ldflags="$ldflags -L$prefix/lib -Wl,--push-state,--whole-archive,$rt_builtins,--pop-state"

mumps_libs="$prefix/lib/libdmumps.so;$prefix/lib/libmumps_common.so;$prefix/lib/libpord.so;$prefix/lib/libmpiseq.so;$prefix/lib/libesmumps.so;$prefix/lib/libscotch.so;$prefix/lib/libscotcherr.so;$prefix/lib/libmetis.so"
extra_libs="$prefix/lib/libgfortran.so;$prefix/lib/libgomp.so;$prefix/lib/libhdf5_hl.so;m"

if [[ "${CAE_FRESH_BUILD:-0}" == "1" ]]; then
  rm -rf "$build/opensees"
fi
if [[ ! -f "$build/opensees/build.ninja" ]]; then
cmake -S "$src/opensees" -B "$build/opensees" "${cmake_args[@]}" \
  -DOPS_FINAL_TARGET=OpenSeesPy \
  -DOPS_USE_MUMPS_SEQ=ON \
  -DOPS_MUMPS_INCLUDE_DIR="$prefix/include" \
  -DOPS_MUMPS_SEQ_INCLUDE_DIR="$prefix/include_seq" \
  -DMUMPS_LIBRARIES="$mumps_libs" \
  -DOPS_ANDROID_EXTRA_LIBS="$extra_libs" \
  -DCMAKE_Fortran_COMPILER="$FC" \
  -DCMAKE_C_FLAGS="$ops_cflags" \
  -DCMAKE_CXX_FLAGS="$ops_cxxflags" \
  -DCMAKE_Fortran_FLAGS="$ops_fflags" \
  -DCMAKE_EXE_LINKER_FLAGS="$ops_ldflags" \
  -DCMAKE_SHARED_LINKER_FLAGS="$ops_ldflags" \
  -DCMAKE_MODULE_LINKER_FLAGS="$ops_ldflags" \
  -DTCL_INCLUDE_PATH="$prefix/include" \
  -DTCL_INCLUDE_DIR="$prefix/include" \
  -DTCL_LIBRARY="$prefix/lib/libtcl8.6.so" \
  -DPython_EXECUTABLE="$hostpy" \
  -DPython_INCLUDE_DIRS="$prefix/include/python3.11" \
  -DPython_LIBRARIES="$prefix/lib/libpython3_11.so" \
  -DPython3_EXECUTABLE="$hostpy" \
  -DPython3_INCLUDE_DIR="$prefix/include/python3.11" \
  -DPython3_LIBRARY="$prefix/lib/libpython3_11.so" \
  -DLAPACK_LIBRARIES="$prefix/lib/libopenblas.so" \
  -DLAPACK_FOUND=TRUE \
  -DHDF5_FOUND=TRUE \
  -DHDF5_VERSION="1.14.6" \
  -DHDF5_INCLUDE_DIR="$prefix/include" \
  -DHDF5_LIBRARIES="$prefix/lib/libhdf5.so;$prefix/lib/libhdf5_hl.so" \
  -DEigen3_DIR="$prefix/share/eigen3/cmake" \
  -DEigen3_INCLUDE_DIR="$prefix/include/eigen3" \
  -DMPI_FOUND=FALSE \
  -DMKL_FOUND=FALSE
fi

cmake --build "$build/opensees" --target OpenSees --parallel "$jobs"
cmake --build "$build/opensees" --target OpenSeesPy --parallel "$jobs"

ops_bin="$build/opensees/OpenSees"
ops_py="$build/opensees/opensees.so"
test -x "$ops_bin" || { echo "No se generó el ejecutable OpenSees" >&2; exit 1; }
test -s "$ops_py" || { echo "No se generó el módulo opensees.so" >&2; exit 1; }

install -m 755 "$ops_bin" "$prefix/bin/OpenSees"
mkdir -p "$prefix/lib/python3.11/site-packages/openseespy/opensees"
install -m 755 "$ops_py" "$prefix/lib/python3.11/site-packages/opensees.so"

# Alias estándar openseespy.opensees -> módulo nativo opensees
cat > "$prefix/lib/python3.11/site-packages/openseespy/__init__.py" <<'EOF'
from . import opensees
__all__ = ["opensees"]
EOF
cat > "$prefix/lib/python3.11/site-packages/openseespy/opensees/__init__.py" <<'EOF'
from opensees import *
import opensees as _ops
__doc__ = getattr(_ops, "__doc__", None)
EOF

# Auditar ELF (16 KiB, sin RPATH/RUNPATH, sin libomp.so, sin _ZGV*, sin NEEDED versionados)
bash "$tools_dir/check-elf.sh" "$abi" \
  "$prefix/bin/OpenSees" \
  "$prefix/lib/python3.11/site-packages/opensees.so"
