package com.diamon.calculo;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.os.Build;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Extrae los activos puros (scripts Tcl 8.6, recursos DrawResources de OCCT,
 * stdlib Python 3.11 y site-packages puros) a filesDir/runtime/.
 * Todos los binarios ejecutables y bibliotecas .so viven en nativeLibraryDir (W^X).
 */
public class AssetHelper {
    private static final String TAG = "AssetHelper";
    private static final String PREFS_NAME = "OpenSeesRuntimePrefs";
    private static final String KEY_RUNTIME_VERSION = "runtime_version";
    private static final String RUNTIME_VERSION = "opensees-3.8.0-ndk30-v2";
    private static final int BUFFER_SIZE = 16384;

    public static File getRuntimeDir(Context context) {
        return new File(context.getFilesDir(), "runtime");
    }

    public static File getPythonZip(Context context) {
        return new File(getRuntimeDir(context), "python311.zip");
    }

    public static File getSysconfigZip(Context context) {
        return new File(getRuntimeDir(context), "sysconfig.zip");
    }

    public static File getTclLibDir(Context context) {
        return new File(getRuntimeDir(context), "lib/tcl8.6");
    }

    public static File getSitePackagesDir(Context context) {
        return new File(getRuntimeDir(context), "site-packages");
    }

    public static File getDrawResourcesDir(Context context) {
        return new File(getRuntimeDir(context), "share/opencascade/resources/DrawResources");
    }

    public static File getCasRootDir(Context context) {
        return new File(getRuntimeDir(context), "share/opencascade");
    }

    public static File getVtkProjDir(Context context) {
        return new File(getRuntimeDir(context), "share/vtk-9.7/proj");
    }

    public static boolean areAssetsExtracted(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String ver = prefs.getString(KEY_RUNTIME_VERSION, "");
        if (!RUNTIME_VERSION.equals(ver)) {
            return false;
        }
        return new File(getTclLibDir(context), "init.tcl").isFile()
                && getPythonZip(context).isFile()
                && new File(getSitePackagesDir(context), "gmsh.py").isFile()
                && new File(getDrawResourcesDir(context), "DrawPlugin").isFile();
    }

    public static synchronized boolean ensureRuntimeReady(Context context) {
        if (areAssetsExtracted(context) && hasNativeExecutables(context)) {
            return true;
        }
        File runtimeDir = getRuntimeDir(context);
        if (!runtimeDir.exists() && !runtimeDir.mkdirs()) {
            Log.e(TAG, "No se pudo crear " + runtimeDir.getAbsolutePath());
            return false;
        }

        AssetManager am = context.getAssets();
        try {
            copyAsset(am, "opensees/python311.zip", getPythonZip(context));
            String sysAsset = findSysconfigAsset(am);
            if (sysAsset != null) {
                copyAsset(am, "opensees/" + sysAsset, getSysconfigZip(context));
            }
            unzipAsset(am, "opensees/runtime_data.zip", runtimeDir);

            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putString(KEY_RUNTIME_VERSION, RUNTIME_VERSION).apply();
            return hasNativeExecutables(context);
        } catch (IOException e) {
            Log.e(TAG, "Error preparando runtime OpenSees: " + e.getMessage(), e);
            return false;
        }
    }

    private static boolean hasNativeExecutables(Context context) {
        File nativeDir = new File(context.getApplicationInfo().nativeLibraryDir);
        File opsBin = new File(nativeDir, "libOpenSees_bin.so");
        File pyBin = new File(nativeDir, "libpython_bin.so");
        return opsBin.isFile() && pyBin.isFile();
    }

    private static String findSysconfigAsset(AssetManager am) throws IOException {
        String[] entries = am.list("opensees");
        if (entries == null) {
            return null;
        }
        for (String abi : Build.SUPPORTED_ABIS) {
            String target = "sysconfig_" + abi + ".zip";
            for (String e : entries) {
                if (target.equals(e)) {
                    return e;
                }
            }
        }
        for (String e : entries) {
            if (e.startsWith("sysconfig_") && e.endsWith(".zip")) {
                return e;
            }
        }
        return null;
    }

    private static void copyAsset(AssetManager am, String assetPath, File dest) throws IOException {
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("No se pudo crear directorio " + parent);
        }
        File tmp = new File(dest.getAbsolutePath() + ".tmp");
        try (InputStream in = am.open(assetPath);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[BUFFER_SIZE];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
        }
        if (dest.exists() && !dest.delete()) {
            throw new IOException("No se pudo reemplazar " + dest);
        }
        if (!tmp.renameTo(dest)) {
            throw new IOException("No se pudo mover " + tmp + " a " + dest);
        }
    }

    private static void unzipAsset(AssetManager am, String assetPath, File destDir) throws IOException {
        String canonicalDest = destDir.getCanonicalPath() + File.separator;
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(am.open(assetPath)))) {
            byte[] buf = new byte[BUFFER_SIZE];
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                File outFile = new File(destDir, entry.getName());
                String canonicalOut = outFile.getCanonicalPath();
                if (!canonicalOut.startsWith(canonicalDest)) {
                    throw new IOException("Entrada zip fuera de destino: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    if (!outFile.exists() && !outFile.mkdirs()) {
                        throw new IOException("No se pudo crear " + outFile);
                    }
                } else {
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("No se pudo crear " + parent);
                    }
                    try (OutputStream out = new FileOutputStream(outFile)) {
                        int n;
                        while ((n = zis.read(buf)) != -1) {
                            out.write(buf, 0, n);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }
}
