# Structural and Seismic Research (OpenSees Android)

[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--37)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![ABIs](https://img.shields.io/badge/ABIs-5%20(arm64%20|%20armv7%20|%20x86%20|%20x86__64%20|%20riscv64)-blue?logo=arm&logoColor=white)](https://developer.android.com/ndk)
[![16 KiB Pages](https://img.shields.io/badge/ELF%20Page%20Size-16%20KiB-success)](https://developer.android.com/guide/practices/page-sizes)
[![OpenSees](https://img.shields.io/badge/OpenSees-v3.8.0%20(Tcl%20%2B%20OpenSeesPy)-darkred)](https://opensees.berkeley.edu)
[![Python](https://img.shields.io/badge/Python-3.11.18%20%2B%20NumPy%201.26.4-3776AB?logo=python&logoColor=white)](https://www.python.org)
[![OpenCASCADE](https://img.shields.io/badge/OpenCASCADE-v8.0.2%20(VTK%2BglTF)-orange)](https://www.opencascade.com)
[![VTK](https://img.shields.io/badge/VTK-v9.7.2%20(GLES%2FEGL)-teal)](https://vtk.org)
[![Gmsh](https://img.shields.io/badge/Gmsh-v5.0.0-red)](https://gmsh.info)
[![MUMPS](https://img.shields.io/badge/MUMPS-v5.7.3%20(METIS%2BSCOTCH)-purple)](https://mumps-solver.org)
[![Gradle](https://img.shields.io/badge/Gradle-9.9.1-02303A?logo=gradle&logoColor=white)](https://gradle.org)
[![AGP](https://img.shields.io/badge/AGP-9.5.1-green)](https://developer.android.com/build)
[![Uso](https://img.shields.io/badge/Distribuci%C3%B3n-Uso%20Personal%20Exclusivo-critical)](#%EF%B8%8F-declaraci%C3%B3n-de-cumplimiento-con-la-licencia-de-opensees)

**Structural and Seismic Research** (`com.diamon.calculo`) es una plataforma de investigación sísmica y cálculo estructural no lineal para Android basada en **OpenSees v3.8.0** (modo **Tcl** y **OpenSeesPy**), **OpenCASCADE 8.0.2 completo**, **VTK 9.7.2 completo (GLES/EGL)** y **Gmsh 5.0.0**. Toda la cadena nativa se compila de forma 100 % reproducible desde código fuente con **Android NDK r30 (`30.0.16248370`)**, páginas ELF de **16 KiB** y cumplimiento estricto de **Android W^X** (**sin Termux, sin `fake_root`, sin X11 y sin Tk**).

---

## 🏛️ Declaración de Licencia y Uso Personal Exclusivo (OpenSees)

Este repositorio contiene mi **código Android independiente** (licenciado bajo **Apache 2.0**) y recetas reproducibles (`tools/ndk/`) que utilizan el núcleo de **OpenSees** como motor de simulación estructural. Este proyecto está desarrollado **exclusivamente para investigación personal y uso interno**.

### ⚠️ Declaración de Cumplimiento con la Licencia de OpenSees

Declaro explícitamente que:

1. **No soy una institución educativa, de investigación o sin fines de lucro** reconocida.
2. Este proyecto es **para investigación personal y uso interno exclusivo**.
3. **NO publico ni distribuyo APKs, AABs ni binarios compilados de OpenSees** en GitHub, Google Play, cachés privadas ni en ningún otro medio.
4. **Solo licencio mi código Android independiente** (Apache 2.0). OpenSees **se mantiene bajo su licencia original** de UC Berkeley.
5. Este proyecto **no es comercial** y **no genera ingresos** (sin anuncios, sin venta, sin monetización).

Esto cumple estrictamente con la **parte (b)** de la licencia oficial de OpenSees:

> *"use, reproduction and modification of this software by other entities for internal purposes only"*

---

## 📄 Pila Científica Nativa (NDK r30, 5 ABI, 16 KiB, cero Termux)

Todos los componentes se compilan con **SONAME plano sin versión** (`lib*.so`), cero `RPATH`/`RUNPATH`/`TEXTREL`, un único runtime OpenMP (**GNU `libgomp.so`**, cero `libomp.so`) y un único runtime Fortran (**`libgfortran.so`** de GCC `16.2.0`):

| Componente | Versión | Propósito | Licencia | Fuente Oficial |
| :--- | :--- | :--- | :--- | :--- |
| **OpenSees** | **3.8.0** | Motor sísmico y estructural FEA (`libOpenSees_bin.so` Tcl + `libpyext_opensees.so` OpenSeesPy) | **UC Berkeley License** | [OpenSees](https://github.com/OpenSees/OpenSees) |
| **Python / NumPy** | **3.11.18 / 1.26.4** | Intérprete y álgebra numérica para OpenSeesPy (`libpython_bin.so`) | **PSF / BSD-3** | [Python](https://www.python.org) |
| **OpenBLAS / LAPACK** | **0.3.34** | Álgebra lineal optimizada multihilo (`MAX_THREADS=8`) | **BSD 3-Clause** | [OpenBLAS](https://www.openblas.net) |
| **MUMPS** | **5.7.3** (secuencial) | Solucionador directo disperso (METIS `5.1.0`, SCOTCH `7.0.4`, PORD) | **CeCILL-C** | [MUMPS](https://mumps-solver.org) |
| **SuperLU / UMFPACK / ARPACK** | integrados en OpenSees | Solucionadores dispersos y problemas modales | **BSD / GPL** | [OpenSees](https://github.com/OpenSees/OpenSees) |
| **Eigen3** | **3.4.1** | Álgebra matricial en C++ | **MPL2** | [Eigen](https://eigen.tuxfamily.org) |
| **HDF5 / MEDfile** | **1.14.6 / 6.0.1** | Persistencia científica (`_H5DRM`) y formato MED | **BSD / LGPL-3.0** | [HDF5](https://www.hdfgroup.org) |
| **OpenCASCADE (OCCT)** | **8.0.2 completo** | Núcleo CAD B-Rep, STEP/IGES/BREP/glTF (`TKDEGLTF`/`TKXSDRAWGLTF`), puente VTK (`TKIVtk`/`TKIVtkDraw`) y `DRAWEXE -b` headless sin Tk/X11 | **GNU LGPL v2.1** | [OCCT](https://www.opencascade.com) |
| **VTK** | **9.7.2 completo** (`154` `.so` + `proj.db`) | Visualización científica y filtros de mallas con renderizado nativo GLES/EGL (`-DVTK_USE_X=OFF`) | **BSD 3-Clause** | [VTK](https://vtk.org) |
| **Gmsh** | **5.0.0** | Generador de mallas 1D/2D/3D con OCCT/MED/HDF5 (`libgmsh_bin.so`) | **GNU GPL v2.0+** | [Gmsh](https://gmsh.info) |
| **oneTBB / Draco / RapidJSON** | **2023.2.0 / 1.5.9 / 1.1.0** | Concurrencia, compresión 3D y soporte glTF para OCCT | **Apache 2.0 / MIT** | [oneTBB](https://github.com/uxlfoundation/oneTBB) |
| **FreeType / FreeImage** | **2.13.3 / 3.18.0** | Fuentes e imágenes para OCCT y VTK | **FTL / FIPL** | [FreeType](https://freetype.org) |
| **Tcl** | **8.6.19** (headless, sin Tk) | Scripting nativo para OpenSees y `DRAWEXE -b` (`libtcl8.6.so`) | **BSD-like** | [Tcl](https://www.tcl-lang.org) |
| **Código Android** | **v1.1.0** (`com.diamon.calculo`) | Interfaz Android, gestor W^X y puente de ejecución | **Apache 2.0** | [Este Repositorio](https://github.com/Danielk10/CalculoCivil) |

---

## 🔒 Licencia de OpenSees (UC Berkeley)

> **Copyright © The Regents of the University of California.** All rights reserved.
>
> The Regents grants permission, without fee and without a written license agreement, for:
>
> **(a)** use, reproduction, modification, and distribution of this software and its documentation by **educational, research, and non-profit entities for noncommercial purposes only**; and
>
> **(b)** use, reproduction and modification of this software by **other entities for internal purposes only**.
>
> Permission to incorporate this software into products for commercial distribution may be obtained by contacting the **University of California Office of Technology Licensing**, 2150 Shattuck Avenue #510, Berkeley, CA 94720-1620 — [otl.berkeley.edu](https://otl.berkeley.edu).

### 🚫 Lo que NO hace este proyecto / ✅ Lo que SÍ hace
- ❌ **No** publica APKs/AABs en GitHub ni Google Play; **no** sube binarios de OpenSees a cachés; **no** monetiza ni añade anuncios.
- ✅ Mantiene el uso **interno y personal exclusivo** (APK `arm64-v8a` compilado localmente fuera del repositorio), conservando intactos el aviso de copyright y el texto completo de la licencia de UC Berkeley.

---

## 🛠️ Especificaciones Técnicas

| Parámetro | Configuración / Versión |
| :--- | :--- |
| **ID de Paquete** | `com.diamon.calculo` |
| **SDK** | `compileSdk 37` · `targetSdk 37` · `minSdk 24` (`build-tools 37.0.0`) |
| **NDK / CMake** | **NDK r30 (`30.0.16248370`)** · **CMake `4.1.2`** |
| **Gradle / AGP / JDK** | **Gradle `9.9.1`** · **AGP `9.5.1`** · **JDK 21** (Java 11 fuente) |
| **ABIs soportadas** | **5 ABI** (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, `riscv64`) — `16 KiB`, W^X |
| **Empaquetado local (`arm64-v8a`)** | `~140.5 MiB` (`296` ELF con `154` VTK + OCCT completo + OpenSees Tcl/Py, `5.7 MiB` assets con `0` ELF, `zipalign -c -P 16 4`) |

> **Repositorio limpio:** se purgaron definitivamente de `main` todos los restos legacy de Termux (`fake_root/`, `libs_externas/`, `app/src/main/jniLibs/`, `app/src/main/assets/data/`). Los binarios se generan exclusivamente en `/tmp` y nunca se versionan en Git.

---

## 🧱 Compilación Local Reproducible (`tools/ndk/`)

### 1. Instalar SDK/NDK r30 y restaurar base open-source (`ndk30-base-v2`, sin OpenSees)
```bash
bash setup-sdk.sh
export CAE_BUILD_ROOT=/tmp/cae-android
export ANDROID_SDK_ROOT=/tmp/android-sdk
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/30.0.16248370"
export GRADLE_USER_HOME=/tmp/.gradle

# Restaurar base científica común v2 (VTK 9.7.2 + OCCT 8.0.2 completo + Gmsh + Python + MUMPS; excluye OpenSees)
CAE_CACHE_TAG=ndk30-base-v2 bash tools/ndk/cache.sh restore-all

# Compilar localmente Eigen + OpenSees v3.8.0 (solo uso personal, nunca se sube a caché)
CAE_SOURCES="eigen opensees" bash tools/ndk/prepare.sh
bash tools/ndk/build-native.sh arm64-v8a eigen opensees
```

### 2. Verificación QEMU y construcción del APK privado local
```bash
bash tools/ndk/verify-opensees.sh arm64-v8a
bash tools/ndk/verify-draw.sh arm64-v8a
./gradlew --no-daemon -Pabis=arm64-v8a :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
El APK local se genera fuera del árbol de trabajo en `/tmp/cae-android-build/calculocivil/app/outputs/apk/debug/app-debug.apk` (nunca se sube ni se redistribuye).

---

## 📚 Documentación

- **[AGENTS.md](AGENTS.md)**: arquitectura NDK r30 de 5 ABI, parches y verificación ELF/QEMU.
- **[tools/ndk/sources.lock](tools/ndk/sources.lock)**: versiones y sumas SHA-256 de toda la pila científica.

---

## 👤 Autor

**Daniel Diamon**  
Tinaquillo, Cojedes, Venezuela  
Desarrollador independiente
