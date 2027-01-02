#!/usr/bin/env python3
"""Empaqueta OpenSees v3.8.0 (Tcl + OpenSeesPy) + Python 3.11 + NumPy + MED +
MUMPS 5.7.3 (METIS/SCOTCH/PORD) + OpenBLAS + HDF5 + Tcl 8.6.19 + Gmsh 5.0.0 +
Open CASCADE 8.0.2 (DRAWEXE -b headless sin Tk ni X11) para Android (5 ABI).

Cumple estrictamente:
- Cero ejecutables o .so en assets/ (todo en jniLibs/<abi>/lib*.so para W^X Android 10-16+).
- Extensiones C de Python (opensees, numpy, med) aplanadas como libpyext_<mod>.so en
  jniLibs/<abi>/ y cargadas vía sitecustomize.py desde ANDROID_NATIVE_LIB_DIR.
- Auditoría ELF completa por ABI (e_machine exacto, 16 KiB en todos los ELF compilados,
  SONAME/NEEDED sin versión, sin RPATH/RUNPATH/TEXTREL, sin libomp/_ZGV/libtk/libX11,
  grafo de dependencias 100 % cerrado dentro de jniLibs/<abi>/ + bibliotecas del sistema).
"""
import ast
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile
from pathlib import Path

MACHINES = {
    "arm64-v8a": (2, 183),
    "armeabi-v7a": (1, 40),
    "x86_64": (2, 62),
    "x86": (1, 3),
    "riscv64": (2, 243),
}
ROOT = Path(os.environ.get("CAE_BUILD_ROOT", "/tmp/cae-android"))
SDK = Path(os.environ.get("ANDROID_SDK_ROOT", "/tmp/android-sdk"))
NDK = Path(os.environ.get("ANDROID_NDK_HOME", SDK / "ndk/30.0.16248370"))
BIN = NDK / "toolchains/llvm/prebuilt/linux-x86_64/bin"
SYSTEM_LIBS = {
    "libc.so", "libm.so", "libz.so", "liblog.so", "libdl.so", "libandroid.so",
    "libEGL.so", "libGLESv2.so", "libGLESv3.so",
}

SITECUSTOMIZE_PY = r'''"""Bootstrap de extensiones nativas Android desde nativeLibraryDir (W^X)."""
import importlib.abc
import importlib.machinery
import importlib.util
import os
import sys


class _AndroidNativeExtFinder(importlib.abc.MetaPathFinder):
    def __init__(self, lib_dir):
        self.lib_dir = lib_dir

    def find_spec(self, fullname, path=None, target=None):
        flat = "libpyext_" + fullname.replace(".", "__") + ".so"
        so = os.path.join(self.lib_dir, flat)
        if os.path.isfile(so):
            loader = importlib.machinery.ExtensionFileLoader(fullname, so)
            return importlib.util.spec_from_loader(fullname, loader, origin=so)
        return None


_lib_dir = os.environ.get("ANDROID_NATIVE_LIB_DIR")
if _lib_dir and os.path.isdir(_lib_dir):
    sys.meta_path.insert(0, _AndroidNativeExtFinder(_lib_dir))
'''


def is_elf(path: Path) -> bool:
    try:
        with path.open("rb") as f:
            return f.read(4) == b"\x7fELF"
    except OSError:
        return False


def strip_copy(src: Path, dst: Path, executable: bool = False, strip: bool = True):
    if strip:
        subprocess.run(
            [str(BIN / "llvm-strip"), "--strip-unneeded", "-o", str(dst), str(src)],
            check=True,
        )
    else:
        shutil.copy2(src, dst)
    dst.chmod(0o755 if executable else 0o644)


def check_elf(file: Path, abi: str, available_libs: set, executable: bool = False):
    with file.open("rb") as f:
        header = f.read(20)
    if (
        header[:4] != b"\x7fELF"
        or header[5] != 1
        or (header[4], struct.unpack_from("<H", header, 18)[0]) != MACHINES[abi]
        or struct.unpack_from("<H", header, 16)[0] != 3
    ):
        raise ValueError(f"{file} no es un ELF PIE/DSO válido de {abi}")

    report = subprocess.check_output([str(BIN / "llvm-readelf"), "-ldW", str(file)], text=True)
    loads = [
        int(line.split()[-1], 16)
        for line in report.splitlines()
        if line.strip().startswith("LOAD ")
    ]
    if not loads:
        raise ValueError(f"Sin segmentos LOAD en {file}")
    allow_4k = file.name == "libc++_shared.so" and abi in {"armeabi-v7a", "x86", "riscv64"}
    if not allow_4k and min(loads) < 16384:
        raise ValueError(f"Falta alineación 16 KiB ({hex(min(loads))}) en {file}")

    if re.search(r"\((?:RPATH|RUNPATH|TEXTREL)\)", report):
        raise ValueError(f"{file} contiene RPATH, RUNPATH o TEXTREL")
    if executable != ("INTERP" in report):
        raise ValueError(f"Tipo ejecutable/librería inesperado en {file}")

    soname_m = re.search(r"Library soname:\s*\[(.*?)\]", report)
    if soname_m and re.search(r"\.so\.[0-9]", soname_m.group(1)):
        raise ValueError(f"SONAME versionado ({soname_m.group(1)}) en {file}")

    needs = set(re.findall(r"\(NEEDED\).*?\[(.*?)\]", report))
    for dep in needs:
        if re.search(r"\.so\.[0-9]", dep) or dep in {
            "libomp.so",
            "libstdc++.so",
            "libgcc_s.so",
            "libc.so.6",
            "libtk8.6.so",
            "libX11.so",
            "libxcb.so",
            "libXft.so",
            "libfontconfig.so",
        }:
            raise ValueError(f"Dependencia prohibida {dep} en {file}")
    missing = needs - SYSTEM_LIBS - available_libs
    if missing:
        raise ValueError(f"{file} requiere bibliotecas ausentes en jniLibs/{abi}: {sorted(missing)}")

    nm_out = subprocess.check_output(
        [str(BIN / "llvm-nm"), "-D", "--undefined-only", str(file)],
        text=True,
        stderr=subprocess.DEVNULL,
    )
    if re.search(r"\bU _ZGV", nm_out):
        raise ValueError(f"{file} referencia símbolos glibc libmvec (_ZGV*)")


def sanitize_text(text: str) -> str:
    return text.replace(str(ROOT), "/usr").replace(str(NDK), "/ndk")


def add_stdlib(dest_assets: Path, ref_abi: str):
    lib = ROOT / "src/python/Lib"
    if not (lib / "encodings/utf_8.py").is_file():
        lib = ROOT / "prefix" / ref_abi / "lib/python3.11"
    if not (lib / "encodings/utf_8.py").is_file():
        raise FileNotFoundError(f"Falta la biblioteca estándar de CPython 3.11 en {lib}")
    skip = {"test", "tests", "idlelib", "turtledemo", "ensurepip", "tkinter", "__pycache__", "site-packages", "lib-dynload"}
    with zipfile.ZipFile(dest_assets / "python311.zip", "w", zipfile.ZIP_DEFLATED, compresslevel=6) as out:
        for path in sorted(lib.rglob("*.py")):
            rel = path.relative_to(lib)
            if skip.intersection(rel.parts):
                continue
            out.writestr(zipfile.ZipInfo(rel.as_posix()), path.read_bytes(), zipfile.ZIP_DEFLATED)
        out.writestr(zipfile.ZipInfo("sitecustomize.py"), SITECUSTOMIZE_PY.encode("utf-8"), zipfile.ZIP_DEFLATED)


def find_draw_resources(prefix: Path) -> Path | None:
    for cand in (
        prefix / "share/opencascade/resources/DrawResources",
        prefix / "share/opencascade/src/DrawResources",
        prefix / "src/DrawResources",
    ):
        if (cand / "DrawPlugin").is_file():
            return cand
    return None


def add_runtime_data(dest_assets: Path, ref_abi: str):
    """Empaqueta scripts Tcl 8.6 (init.tcl), recursos DrawResources de OCCT (DrawPlugin)
    y los .py puros de site-packages (numpy, med, openseespy, gmsh.py) en runtime_data.zip."""
    prefix = ROOT / "prefix" / ref_abi
    sp = prefix / "lib/python3.11/site-packages"
    tcl_dir = prefix / "lib/tcl8.6"
    if not (tcl_dir / "init.tcl").is_file():
        raise FileNotFoundError(f"Falta {tcl_dir / 'init.tcl'}")
    draw_res = find_draw_resources(prefix)
    if draw_res is None:
        raise FileNotFoundError(f"Falta DrawPlugin de OCCT en {prefix}")

    skip_dirs = {"__pycache__", "tests", "testing", "doc", "docs", "f2py", "distutils", "benchmarks"}
    with zipfile.ZipFile(dest_assets / "runtime_data.zip", "w", zipfile.ZIP_DEFLATED, compresslevel=6) as out:
        # 1. Tcl 8.6 scripts (sin ELF ni tzdata)
        for path in sorted(tcl_dir.rglob("*")):
            if path.is_symlink() or not path.is_file() or is_elf(path):
                continue
            rel = path.relative_to(tcl_dir)
            if "tzdata" in rel.parts or "msgs" in rel.parts:
                continue
            out.write(path, arcname=f"lib/tcl8.6/{rel.as_posix()}")

        # 2. OCCT DrawResources (DrawPlugin, Standard.tcl, etc.)
        for path in sorted(draw_res.rglob("*")):
            if path.is_symlink() or not path.is_file() or is_elf(path):
                continue
            rel = path.relative_to(draw_res)
            out.write(path, arcname=f"share/opencascade/resources/DrawResources/{rel.as_posix()}")

        # 2b. Datos VTK libproj (proj.db portable) si están presentes en el prefijo
        vtk_proj = prefix / "share/vtk-9.7/proj"
        if vtk_proj.is_dir():
            for path in sorted(vtk_proj.rglob("*")):
                if path.is_symlink() or not path.is_file() or is_elf(path):
                    continue
                rel = path.relative_to(vtk_proj)
                out.write(path, arcname=f"share/vtk-9.7/proj/{rel.as_posix()}")

        # 3. Paquetes Python puros: numpy, med, openseespy y gmsh.py
        for pkg in ("numpy", "med", "openseespy"):
            pkg_dir = sp / pkg
            if not pkg_dir.is_dir():
                raise FileNotFoundError(f"Falta paquete Python {pkg_dir}")
            for path in sorted(pkg_dir.rglob("*.py")):
                rel = path.relative_to(sp)
                if skip_dirs.intersection(rel.parts):
                    continue
                data = path.read_bytes()
                if path.name == "__config__.py":
                    data = sanitize_text(data.decode("utf-8", errors="ignore")).encode("utf-8")
                out.writestr(zipfile.ZipInfo(f"site-packages/{rel.as_posix()}"), data, zipfile.ZIP_DEFLATED)

        gmsh_py = sp / "gmsh.py"
        if not gmsh_py.is_file():
            gmsh_py = prefix / "lib/gmsh.py"
        if not gmsh_py.is_file():
            raise FileNotFoundError(f"Falta gmsh.py en {prefix}")
        out.writestr(
            zipfile.ZipInfo("site-packages/gmsh.py"),
            gmsh_py.read_bytes(),
            zipfile.ZIP_DEFLATED,
        )


def stage_abi(dest: Path, abi: str):
    prefix = ROOT / "prefix" / abi
    native = dest / "jniLibs" / abi
    native.mkdir(parents=True)

    # 1. Ejecutables -> lib*_bin.so
    exec_map = [
        (prefix / "bin/OpenSees", "libOpenSees_bin.so"),
        (prefix / "bin/python3.11", "libpython_bin.so"),
        (prefix / "bin/gmsh", "libgmsh_bin.so"),
        (prefix / "bin/DRAWEXE", "libDRAWEXE_bin.so"),
        (prefix / "bin/tclsh8.6", "libtclsh_bin.so"),
    ]
    executables = set()
    for src, name in exec_map:
        if not src.is_file():
            raise FileNotFoundError(f"Falta ejecutable {src} en {abi}")
        strip_copy(src, native / name, executable=True, strip=True)
        executables.add(name)

    # 2. Bibliotecas compartidas de $prefix/lib/ (sin libtk/libX11/symlinks ni overlays Aster/CalculiX)
    for path in sorted((prefix / "lib").iterdir()):
        if path.is_symlink() or not path.is_file() or path.suffix != ".so":
            continue
        low = path.name.lower()
        if low.startswith(("libtfel", "libmfront", "libmtest", "libmfm", "libmgis", "libaster", "libbib", "libspooles", "libarpack")):
            continue
        if not is_elf(path):
            continue
        dst = native / path.name
        if dst.exists():
            continue
        strip_copy(path, dst, executable=False, strip=(path.name != "libc++_shared.so"))

    # 3. Extensiones C de Python: opensees.so, numpy y med -> libpyext_<mod>.so
    sp = prefix / "lib/python3.11/site-packages"
    pyext_count = 0

    ops_so = sp / "opensees.so"
    if not ops_so.is_file():
        raise FileNotFoundError(f"Falta {ops_so} en {abi}")
    strip_copy(ops_so, native / "libpyext_opensees.so", executable=False, strip=True)
    pyext_count += 1

    for pkg in ("numpy", "med"):
        pkg_dir = sp / pkg
        for path in sorted(pkg_dir.rglob("*.so")):
            if path.is_symlink() or not path.is_file():
                continue
            rel = path.relative_to(sp).as_posix()
            mod_path = re.sub(r"(\.cpython-[0-9]+)?\.so$", "", rel)
            fullname = mod_path.replace("/", ".")
            flat_name = "libpyext_" + fullname.replace(".", "__") + ".so"
            strip_copy(path, native / flat_name, executable=False, strip=True)
            pyext_count += 1

    # 4. Auditoría ELF completa con grafo cerrado de dependencias
    all_files = sorted(native.iterdir())
    available = {f.name for f in all_files}
    for f in all_files:
        check_elf(f, abi, available, executable=(f.name in executables))

    # 5. _sysconfigdata por ABI sanitizado
    assets = dest / "assets/opensees"
    configs = list((prefix / "lib").glob("_sysconfigdata_*.py"))
    if not configs:
        configs = list((prefix / "lib/python3.11").glob("_sysconfigdata_*.py"))
    if not configs:
        raise FileNotFoundError(f"Falta _sysconfigdata_*.py en {prefix}")
    config = configs[0]
    data = ast.literal_eval(ast.parse(config.read_text()).body[0].value)
    for key, value in data.items():
        if isinstance(value, str):
            data[key] = sanitize_text(value)
    with zipfile.ZipFile(assets / f"sysconfig_{abi}.zip", "w", zipfile.ZIP_DEFLATED) as out:
        out.writestr(
            zipfile.ZipInfo(config.name),
            "build_time_vars = " + repr(data),
            zipfile.ZIP_DEFLATED,
        )

    total_mb = sum(f.stat().st_size for f in all_files) / (1024 * 1024)
    print(f"{abi}: {len(all_files)} ELF verificados ({pyext_count} pyext, {total_mb:.1f} MiB sin comprimir) OK")


def stage(dest: Path, abis: list[str]):
    assets = dest / "assets/opensees"
    assets.mkdir(parents=True)
    add_stdlib(assets, abis[0])
    add_runtime_data(assets, abis[0])
    for abi in abis:
        stage_abi(dest, abi)
    # Comprobar 0 ELF en assets/
    for p in assets.rglob("*"):
        if p.is_file() and is_elf(p):
            raise ValueError(f"ELF prohibido en assets/: {p}")
    assets_mb = sum(f.stat().st_size for f in assets.iterdir()) / (1024 * 1024)
    print(f"assets/opensees: {assets_mb:.1f} MiB (0 ELF) OK")


def main():
    if len(sys.argv) < 3:
        sys.exit("Uso: package-opensees.py <dir-salida> <abi> [<abi> ...]")
    out_dir = Path(sys.argv[1]).resolve()
    abis = sys.argv[2:]
    for abi in abis:
        if abi not in MACHINES:
            sys.exit(f"ABI desconocida: {abi}")
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True)
    stage(out_dir, abis)


if __name__ == "__main__":
    main()
