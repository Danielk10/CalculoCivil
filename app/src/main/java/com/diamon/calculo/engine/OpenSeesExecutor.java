package com.diamon.calculo.engine;

import android.content.Context;
import android.util.Log;

import com.diamon.calculo.AssetHelper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Ejecuta OpenSees (Tcl), Python 3.11 (OpenSeesPy + NumPy + Gmsh + MED),
 * Gmsh 5.0.0 y Open CASCADE DRAWEXE -b directamente desde nativeLibraryDir (W^X).
 */
public class OpenSeesExecutor {
    private static final String TAG = "OpenSeesExecutor";
    private final Context appContext;
    private final File workDir;
    private final File nativeLibDir;
    private final int numCores;

    public interface OnExecutionListener {
        void onOutput(String line);
        void onComplete(int exitCode, String fullOutput);
        void onError(String error);
    }

    public OpenSeesExecutor(Context context) {
        this.appContext = context.getApplicationContext();
        this.workDir = appContext.getFilesDir();
        this.nativeLibDir = new File(appContext.getApplicationInfo().nativeLibraryDir);
        this.numCores = Math.max(1, Runtime.getRuntime().availableProcessors());
    }

    /** Ejecuta un comando Tcl interactivo por stdin en OpenSees. */
    public String executeTclCommand(String tclCommand) {
        File openSeesBin = findNativeBinary("libOpenSees_bin.so");
        if (openSeesBin == null) {
            return "Error: OpenSees binary (libOpenSees_bin.so) not found";
        }
        return runProcess(
                Arrays.asList(openSeesBin.getAbsolutePath()),
                workDir,
                tclCommand + "\nexit\n",
                "> " + tclCommand + "\n"
        );
    }

    /** Ejecuta un archivo de script Tcl con OpenSees. */
    public String executeTclScript(String scriptPath) {
        File openSeesBin = findNativeBinary("libOpenSees_bin.so");
        if (openSeesBin == null) {
            return "Error: OpenSees binary (libOpenSees_bin.so) not found";
        }
        File scriptFile = resolveScript(scriptPath);
        if (!scriptFile.exists()) {
            return "Error: Script not found: " + scriptFile.getAbsolutePath();
        }
        return runProcess(
                Arrays.asList(openSeesBin.getAbsolutePath(), scriptFile.getAbsolutePath()),
                scriptFile.getParentFile(),
                null,
                ""
        );
    }

    /** Ejecuta un script Python (OpenSeesPy / NumPy / Gmsh / MED) con Python 3.11. */
    public String executePythonScript(String scriptPath) {
        File pythonBin = findNativeBinary("libpython_bin.so");
        if (pythonBin == null) {
            return "Error: Python 3.11 binary (libpython_bin.so) not found";
        }
        File scriptFile = resolveScript(scriptPath);
        if (!scriptFile.exists()) {
            return "Error: Script not found: " + scriptFile.getAbsolutePath();
        }
        return runProcess(
                Arrays.asList(pythonBin.getAbsolutePath(), "-u", scriptFile.getAbsolutePath()),
                scriptFile.getParentFile(),
                null,
                ""
        );
    }

    /** Ejecuta comandos arbitrarios en Python 3.11 (ej. -c "...", script.py). */
    public String executePythonArgs(List<String> args, File cwd) {
        File pythonBin = findNativeBinary("libpython_bin.so");
        if (pythonBin == null) {
            return "Error: Python 3.11 binary (libpython_bin.so) not found";
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(pythonBin.getAbsolutePath());
        cmd.add("-u");
        cmd.addAll(args);
        return runProcess(cmd, cwd != null ? cwd : workDir, null, "");
    }

    /** Ejecuta Gmsh 5.0.0 CLI con los argumentos indicados. */
    public String executeGmsh(List<String> args, File cwd) {
        File gmshBin = findNativeBinary("libgmsh_bin.so");
        if (gmshBin == null) {
            return "Error: Gmsh binary (libgmsh_bin.so) not found";
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(gmshBin.getAbsolutePath());
        cmd.addAll(args);
        return runProcess(cmd, cwd != null ? cwd : workDir, null, "");
    }

    /** Ejecuta Open CASCADE DRAWEXE -b en modo headless (Tcl sin Tk/X11). */
    public String executeDrawScriptContent(String drawScript, File cwd) {
        File drawBin = findNativeBinary("libDRAWEXE_bin.so");
        if (drawBin == null) {
            return "Error: DRAWEXE binary (libDRAWEXE_bin.so) not found";
        }
        File dir = cwd != null ? cwd : workDir;
        try {
            File tmpTcl = new File(dir, "temp_draw.tcl");
            try (FileWriter writer = new FileWriter(tmpTcl)) {
                writer.write(drawScript);
            }
            return runProcess(
                    Arrays.asList(drawBin.getAbsolutePath(), "-b", "-f", tmpTcl.getAbsolutePath()),
                    dir,
                    null,
                    ""
            );
        } catch (Exception e) {
            return "Error running DRAWEXE: " + e.getMessage();
        }
    }

    public String executeDrawArgs(List<String> args, File cwd) {
        File drawBin = findNativeBinary("libDRAWEXE_bin.so");
        if (drawBin == null) {
            return "Error: DRAWEXE binary (libDRAWEXE_bin.so) not found";
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(drawBin.getAbsolutePath());
        if (args.isEmpty() || !"-b".equals(args.get(0))) {
            cmd.add("-b");
        }
        cmd.addAll(args);
        return runProcess(cmd, cwd != null ? cwd : workDir, null, "");
    }

    /** Ejecuta comando Tcl de forma asíncrona con callbacks. */
    public void executeTclCommandAsync(final String tclCommand, final OnExecutionListener listener) {
        new Thread(() -> {
            File openSeesBin = findNativeBinary("libOpenSees_bin.so");
            if (openSeesBin == null) {
                if (listener != null) listener.onError("OpenSees binary not found");
                return;
            }
            try {
                ProcessBuilder pb = new ProcessBuilder(openSeesBin.getAbsolutePath());
                pb.directory(workDir);
                pb.redirectErrorStream(true);
                setupEnvironment(pb.environment());

                Process process = pb.start();
                try (OutputStream out = process.getOutputStream()) {
                    out.write((tclCommand + "\nexit\n").getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }

                StringBuilder fullOutput = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        fullOutput.append(line).append("\n");
                        if (listener != null) listener.onOutput(line);
                    }
                }
                int exitCode = process.waitFor();
                if (listener != null) listener.onComplete(exitCode, fullOutput.toString());
            } catch (Exception e) {
                Log.e(TAG, "Async error: " + e.getMessage(), e);
                if (listener != null) listener.onError(e.getMessage());
            }
        }).start();
    }

    /** Escribe contenido de script Tcl temporal y lo ejecuta. */
    public String executeTclScriptContent(String scriptContent) {
        try {
            File tempScript = new File(workDir, "temp_analysis.tcl");
            try (FileWriter writer = new FileWriter(tempScript)) {
                writer.write(scriptContent);
            }
            return executeTclScript(tempScript.getAbsolutePath());
        } catch (Exception e) {
            return "Error writing temp script: " + e.getMessage();
        }
    }

    /** Escribe contenido de script Python temporal y lo ejecuta. */
    public String executePyScriptContent(String scriptContent) {
        try {
            File tempScript = new File(workDir, "temp_analysis.py");
            try (FileWriter writer = new FileWriter(tempScript)) {
                writer.write(scriptContent);
            }
            return executePythonScript(tempScript.getAbsolutePath());
        } catch (Exception e) {
            return "Error writing temp script: " + e.getMessage();
        }
    }

    private String runProcess(List<String> command, File dir, String stdinData, String prefix) {
        AssetHelper.ensureRuntimeReady(appContext);
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(dir != null ? dir : workDir);
            pb.redirectErrorStream(true);
            setupEnvironment(pb.environment());

            Process process = pb.start();
            if (stdinData != null) {
                try (OutputStream out = process.getOutputStream()) {
                    out.write(stdinData.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
            }

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            int exitCode = process.waitFor();
            String result = output.toString().trim();
            StringBuilder full = new StringBuilder();
            if (prefix != null && !prefix.isEmpty()) {
                full.append(prefix);
            }
            if (!result.isEmpty()) {
                full.append(result).append("\n");
            }
            full.append("Exit code: ").append(exitCode);
            return full.toString().trim();
        } catch (Exception e) {
            Log.e(TAG, "Error executing " + command.get(0) + ": " + e.getMessage(), e);
            return "Error: " + e.getMessage();
        }
    }

    private File resolveScript(String scriptPath) {
        File scriptFile = new File(scriptPath);
        if (!scriptFile.isAbsolute()) {
            scriptFile = new File(workDir, scriptPath);
        }
        return scriptFile;
    }

    private File findNativeBinary(String name) {
        File bin = new File(nativeLibDir, name);
        if (bin.isFile()) {
            return bin;
        }
        Log.e(TAG, "Native binary not found: " + bin.getAbsolutePath());
        return null;
    }

    private void setupEnvironment(Map<String, String> env) {
        String cores = String.valueOf(Math.min(numCores, 4));
        env.put("OMP_NUM_THREADS", cores);
        env.put("OPENBLAS_NUM_THREADS", "1");
        env.put("OMP_STACKSIZE", "4M");

        File runtimeDir = AssetHelper.getRuntimeDir(appContext);
        File tclLib = AssetHelper.getTclLibDir(appContext);
        File pyZip = AssetHelper.getPythonZip(appContext);
        File sysZip = AssetHelper.getSysconfigZip(appContext);
        File sitePackages = AssetHelper.getSitePackagesDir(appContext);
        File drawRes = AssetHelper.getDrawResourcesDir(appContext);
        File casRoot = AssetHelper.getCasRootDir(appContext);

        // Bibliotecas nativas Android (W^X en nativeLibraryDir)
        String libDir = nativeLibDir.getAbsolutePath();
        String existingLd = env.get("LD_LIBRARY_PATH");
        env.put("LD_LIBRARY_PATH",
                existingLd != null && !existingLd.isEmpty() ? libDir + ":" + existingLd : libDir);
        env.put("ANDROID_NATIVE_LIB_DIR", libDir);

        // Tcl 8.6.19
        env.put("TCL_LIBRARY", tclLib.getAbsolutePath());

        // Open CASCADE DRAWEXE -b headless + VTK 9.7.2 (libproj proj.db)
        env.put("CASROOT", casRoot.getAbsolutePath());
        env.put("CSF_OCCTResourcePath", new File(casRoot, "resources").getAbsolutePath());
        env.put("DRAWHOME", drawRes.getAbsolutePath());
        env.put("DRAWDEFAULT", new File(drawRes, "DrawDefault").getAbsolutePath());
        env.put("CSF_DrawPluginDefaults", drawRes.getAbsolutePath());
        env.put("CSF_DrawDefaults", drawRes.getAbsolutePath());
        File vtkProj = AssetHelper.getVtkProjDir(appContext);
        if (vtkProj.isDirectory()) {
            env.put("PROJ_DATA", vtkProj.getAbsolutePath());
            env.put("PROJ_LIB", vtkProj.getAbsolutePath());
        }

        // Python 3.11 + OpenSeesPy + NumPy + Gmsh + MED
        env.put("PYTHONHOME", runtimeDir.getAbsolutePath());
        env.put("PYTHONDONTWRITEBYTECODE", "1");
        env.put("PYTHONUTF8", "1");
        StringBuilder pyPath = new StringBuilder();
        pyPath.append(pyZip.getAbsolutePath());
        if (sysZip.isFile()) {
            pyPath.append(":").append(sysZip.getAbsolutePath());
        }
        pyPath.append(":").append(sitePackages.getAbsolutePath());
        env.put("PYTHONPATH", pyPath.toString());

        env.put("HOME", workDir.getAbsolutePath());
        env.put("TMPDIR", appContext.getCacheDir().getAbsolutePath());
        String path = env.get("PATH");
        env.put("PATH", libDir + (path != null && !path.isEmpty() ? ":" + path : ""));
    }

    public File getWorkDir() {
        return workDir;
    }

    public int getNumCores() {
        return numCores;
    }
}
