#!/usr/bin/env bash
# Validación analítica real de OpenSees v3.8.0 (Tcl + OpenSeesPy + MUMPS/METIS/SCOTCH +
# SuperLU + UmfPack + BandGeneral + ARPACK modal + NumPy + Gmsh 5.0.0 OCCT)
# bajo QEMU Android (Bionic) en 1 y 4 hilos OpenMP.
source "$(dirname "$0")/android.sh" "$@"

case "$abi" in
  riscv64)
    echo "[$abi] Sin system.img oficial en sdkmanager para QEMU dinámico; ejecutando auditoría estática ELF."
    bash "$tools_dir/check-elf.sh" "$abi" \
      "$prefix/bin/OpenSees" \
      "$prefix/bin/python3.11" \
      "$prefix/bin/gmsh" \
      "$prefix/bin/tclsh8.6" \
      "$prefix/lib/python3.11/site-packages/opensees.so" \
      "$prefix/lib/libtcl8.6.so" \
      "$prefix/lib/libdmumps.so" \
      "$prefix/lib/libgmsh.so"
    exit 0
    ;;
esac

tmp="$(mktemp -d "$work/verify-ops-$abi-XXXXXX")"
trap 'rm -rf "$tmp"' EXIT

# 1. Prueba analítica Tcl: viga en voladizo (L=10, E=2e8, I=1e-4, P=-100 -> Uy = -1/60 = -0.0166666666666667)
# Probamos BandGeneral, SuperLU, UmfPack y Mumps (METIS ICNTL7=5 y SCOTCH ICNTL7=3)
cat > "$tmp/cantilever.tcl" <<'TCL'
foreach solverSpec {
    {BandGeneral {}}
    {SparseGEN {}}
    {UmfPack {}}
    {Mumps {-ICNTL7 5}}
    {Mumps {-ICNTL7 3}}
} {
    set sname [lindex $solverSpec 0]
    set sargs [lindex $solverSpec 1]
    wipe
    model BasicBuilder -ndm 2 -ndf 3
    node 1 0.0 0.0
    node 2 10.0 0.0
    fix 1 1 1 1
    geomTransf Linear 1
    element elasticBeamColumn 1 1 2 0.01 2.0e8 0.0001 1
    timeSeries Linear 1
    pattern Plain 1 1 {
        load 2 0.0 -100.0 0.0
    }
    eval system $sname $sargs
    numberer RCM
    constraints Plain
    integrator LoadControl 1.0
    algorithm Linear
    analysis Static
    set ok [analyze 1]
    if {$ok != 0} {
        puts stderr "FAIL TCL solver=$sname args=$sargs ok=$ok"
        exit 1
    }
    reactions
    set uy [nodeDisp 2 2]
    set rz [nodeDisp 2 3]
    set ry [nodeReaction 1 2]
    set mz [nodeReaction 1 3]
    set uy_ref [expr {-100.0 * 1000.0 / (3.0 * 2.0e8 * 0.0001)}]
    set rz_ref [expr {-100.0 * 100.0 / (2.0 * 2.0e8 * 0.0001)}]
    set err_u [expr {abs($uy - $uy_ref) / abs($uy_ref)}]
    set err_r [expr {abs($rz - $rz_ref) / abs($rz_ref)}]
    set err_ry [expr {abs($ry - 100.0) / 100.0}]
    set err_mz [expr {abs($mz - 1000.0) / 1000.0}]
    puts [format "TCL %-12s (%s): Uy=%.15g err=%.3e Rz=%.15g err=%.3e Ry=%.6f Mz=%.6f" \
        $sname $sargs $uy $err_u $rz $err_r $ry $mz]
    if {$err_u > 1e-12 || $err_r > 1e-12 || $err_ry > 1e-12 || $err_mz > 1e-12} {
        puts stderr "ERROR precision TCL solver=$sname"
        exit 2
    }
}
puts "TCL_VERIFY_OK"
exit 0
TCL

echo "=== [$abi] OpenSees Tcl (OMP_NUM_THREADS=1) ==="
TCL_LIBRARY="$prefix/lib/tcl8.6" OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1 \
  bash "$tools_dir/run-android.sh" "$abi" "$prefix/bin/OpenSees" "$tmp/cantilever.tcl" 2>&1 | tee "$tmp/tcl1.out"
grep -F "TCL_VERIFY_OK" "$tmp/tcl1.out" >/dev/null

echo "=== [$abi] OpenSees Tcl (OMP_NUM_THREADS=4) ==="
TCL_LIBRARY="$prefix/lib/tcl8.6" OMP_NUM_THREADS=4 OPENBLAS_NUM_THREADS=1 \
  bash "$tools_dir/run-android.sh" "$abi" "$prefix/bin/OpenSees" "$tmp/cantilever.tcl" 2>&1 | tee "$tmp/tcl4.out"
grep -F "TCL_VERIFY_OK" "$tmp/tcl4.out" >/dev/null

# 2. Prueba analítica Python (OpenSeesPy + alias openseespy.opensees + MUMPS + ARPACK modal + NumPy + Gmsh OCCT)
cat > "$tmp/verify_py.py" <<'PY'
import math, os, sys
import numpy as np
import opensees as ops
import openseespy.opensees as ops_alias

assert ops_alias.node is ops.node, "Alias openseespy.opensees mismatch"

# A. Voladizo analítico en múltiples solvers (incluyendo Mumps METIS y SCOTCH)
L, E, I, P = 10.0, 2.0e8, 1.0e-4, -100.0
uy_ref = P * (L ** 3) / (3.0 * E * I)
rz_ref = P * (L ** 2) / (2.0 * E * I)

solvers = [
    ("BandGeneral", ()),
    ("SparseGEN", ()),
    ("UmfPack", ()),
    ("Mumps", ("-ICNTL7", 5)),
    ("Mumps", ("-ICNTL7", 3)),
]
for sname, sargs in solvers:
    ops.wipe()
    ops.model("basic", "-ndm", 2, "-ndf", 3)
    ops.node(1, 0.0, 0.0)
    ops.node(2, L, 0.0)
    ops.fix(1, 1, 1, 1)
    ops.geomTransf("Linear", 1)
    ops.element("elasticBeamColumn", 1, 1, 2, 0.01, E, I, 1)
    ops.timeSeries("Linear", 1)
    ops.pattern("Plain", 1, 1)
    ops.load(2, 0.0, P, 0.0)
    ops.system(sname, *sargs)
    ops.numberer("RCM")
    ops.constraints("Plain")
    ops.integrator("LoadControl", 1.0)
    ops.algorithm("Linear")
    ops.analysis("Static")
    assert ops.analyze(1) == 0, f"analyze failed for {sname}"
    ops.reactions()
    uy = ops.nodeDisp(2, 2)
    rz = ops.nodeDisp(2, 3)
    ry = ops.nodeReaction(1, 2)
    mz = ops.nodeReaction(1, 3)
    eu = abs(uy - uy_ref) / abs(uy_ref)
    er = abs(rz - rz_ref) / abs(rz_ref)
    assert eu < 1e-12 and er < 1e-12, f"{sname}: eu={eu}, er={er}"
    assert abs(ry - 100.0) < 1e-9 and abs(mz - 1000.0) < 1e-9, f"{sname}: ry={ry}, mz={mz}"
    print(f"PY  {sname:12s} {str(sargs):16s}: Uy={uy:.15g} err={eu:.3e} Ry={ry:.6f} Mz={mz:.6f}")

# B. Análisis modal ARPACK sobre pórtico con masas nodales (verifica ARPACK + OpenBLAS + libgfortran)
ops.wipe()
ops.model("basic", "-ndm", 2, "-ndf", 3)
ops.node(1, 0.0, 0.0)
ops.node(2, 4.0, 0.0)
ops.node(3, 0.0, 3.0)
ops.node(4, 4.0, 3.0)
ops.fix(1, 1, 1, 1)
ops.fix(2, 1, 1, 1)
ops.mass(3, 10.0, 10.0, 1.0)
ops.mass(4, 10.0, 10.0, 1.0)
ops.geomTransf("Linear", 1)
ops.element("elasticBeamColumn", 1, 1, 3, 0.04, 2.0e8, 5.33e-4, 1)
ops.element("elasticBeamColumn", 2, 2, 4, 0.04, 2.0e8, 5.33e-4, 1)
ops.element("elasticBeamColumn", 3, 3, 4, 0.04, 2.0e8, 5.33e-4, 1)
evs_arpack = ops.eigen(3)
evs_lapack = ops.eigen("-fullGenLapack", 3)
assert len(evs_arpack) == 3 and all(ev > 0.0 for ev in evs_arpack), f"Invalid ARPACK eigenvalues: {evs_arpack}"
rel_modal = max(abs(a - b) / b for a, b in zip(evs_arpack, evs_lapack))
assert rel_modal < 1e-10, f"ARPACK vs LAPACK mismatch: {evs_arpack} vs {evs_lapack}"
T1 = 2.0 * math.pi / math.sqrt(evs_arpack[0])
print(f"PY  MODAL ARPACK==LAPACK: evs={[round(x, 6) for x in evs_arpack]} rel_diff={rel_modal:.3e} T1={T1:.6f} s")

# C. Verificar NumPy (OpenBLAS) + Gmsh 5.0.0 OCCT en el mismo proceso Python
A = np.array([[4.0, 1.0], [1.0, 3.0]])
b = np.array([1.0, 2.0])
x = np.linalg.solve(A, b)
assert np.allclose(A @ x, b, rtol=1e-14)
print(f"PY  NUMPY {np.__version__}: solve={x.tolist()}")

import gmsh
gmsh.initialize()
gmsh.option.setNumber("General.Terminal", 0)
gmsh.model.add("beam")
gmsh.model.occ.addBox(0, 0, 0, 1.0, 0.2, 0.2)
gmsh.model.occ.synchronize()
gmsh.model.mesh.generate(3)
ntags, _, _ = gmsh.model.mesh.getNodes()
assert len(ntags) > 8, "Gmsh OCCT mesh too small"
gmsh.finalize()
print(f"PY  GMSH OCCT: nodes={len(ntags)}")
print("PY_VERIFY_OK")
PY

py_env=(
  PYTHONHOME="$prefix"
  PYTHONPATH="$prefix/lib/python3.11:$prefix/lib/python3.11/lib-dynload:$prefix/lib/python3.11/site-packages:$prefix/lib"
  OPENBLAS_NUM_THREADS=1
)

echo "=== [$abi] OpenSeesPy (OMP_NUM_THREADS=1) ==="
env "${py_env[@]}" OMP_NUM_THREADS=1 \
  bash "$tools_dir/run-android.sh" "$abi" "$prefix/bin/python3.11" "$tmp/verify_py.py" 2>&1 | tee "$tmp/py1.out"
grep -F "PY_VERIFY_OK" "$tmp/py1.out" >/dev/null

echo "=== [$abi] OpenSeesPy (OMP_NUM_THREADS=4) ==="
env "${py_env[@]}" OMP_NUM_THREADS=4 \
  bash "$tools_dir/run-android.sh" "$abi" "$prefix/bin/python3.11" "$tmp/verify_py.py" 2>&1 | tee "$tmp/py4.out"
grep -F "PY_VERIFY_OK" "$tmp/py4.out" >/dev/null

echo "=== [$abi] VERIFICACIÓN OPENSEES COMPLETADA ==="
