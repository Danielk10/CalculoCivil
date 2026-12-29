package com.diamon.calculo.terminal;

import android.os.Build;

import com.diamon.calculo.engine.OpenSeesExecutor;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Parses and executes Linux-style terminal commands within the app sandbox.
 * Supports OpenSees (Tcl & Python/OpenSeesPy), MUMPS, Gmsh 5.0.0 and OCCT DRAWEXE -b.
 */
public class TerminalCommandParser {

    private File currentDir;
    private final File rootDir;
    private final OpenSeesExecutor executor;

    public static class CommandResult {
        public final String output;
        public final boolean success;
        public final boolean isClear;
        public final boolean isAsync;

        public CommandResult(String output, boolean success) {
            this(output, success, false, false);
        }

        public CommandResult(String output, boolean success, boolean isClear, boolean isAsync) {
            this.output = output;
            this.success = success;
            this.isClear = isClear;
            this.isAsync = isAsync;
        }
    }

    public TerminalCommandParser(File rootDir, OpenSeesExecutor executor) {
        this.rootDir = rootDir;
        this.currentDir = rootDir;
        this.executor = executor;
    }

    public CommandResult execute(String commandLine) {
        if (commandLine == null || commandLine.trim().isEmpty()) {
            return new CommandResult("", true);
        }

        String[] parts = commandLine.trim().split("\\s+");
        String cmd = parts[0].toLowerCase();
        String[] args = Arrays.copyOfRange(parts, 1, parts.length);

        switch (cmd) {
            case "help":
                return cmdHelp();
            case "clear":
                return new CommandResult("", true, true, false);
            case "ls":
                return cmdLs(args);
            case "pwd":
                return cmdPwd();
            case "mkdir":
                return cmdMkdir(args);
            case "rm":
                return cmdRm(args);
            case "cat":
                return cmdCat(args);
            case "cd":
                return cmdCd(args);
            case "run-tcl":
            case "opensees":
                return cmdRunTcl(args);
            case "run-py":
                return cmdRunPy(args);
            case "python":
            case "python3":
                return cmdPython(args);
            case "gmsh":
                return cmdGmsh(args);
            case "draw":
            case "drawexe":
                return cmdDraw(args);
            case "run-test-tcl":
                return cmdRunTestTcl();
            case "run-test-py":
                return cmdRunTestPy();
            case "run-test-mumps":
                return cmdRunTestMumps();
            case "run-test-draw":
                return cmdRunTestDraw();
            case "echo":
                return new CommandResult(String.join(" ", args), true);
            case "whoami":
                return new CommandResult("opensees@structural-research", true);
            case "uname": {
                String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
                        ? Build.SUPPORTED_ABIS[0] : "android";
                return new CommandResult("OpenSees 3.8.0 (" + abi + " / Android NDK r30 / Tcl 8.6 + Python 3.11 + Gmsh 5.0 + OCCT 8.0.2)", true);
            }
            case "date":
                return new CommandResult(new java.util.Date().toString(), true);
            default:
                return new CommandResult(cmd + ": command not found. Type 'help' for available commands.", false);
        }
    }

    private CommandResult cmdHelp() {
        String help =
                "╔═══════════════════════════════════════════════════════╗\n" +
                "║              AVAILABLE COMMANDS                       ║\n" +
                "╠═══════════════════════════════════════════════════════╣\n" +
                "║  help               Show this help message            ║\n" +
                "║  clear              Clear terminal output             ║\n" +
                "║  ls [-a]            List files in directory           ║\n" +
                "║  pwd / cd <dir>     Print or change working directory ║\n" +
                "║  mkdir / rm / cat   File operations in sandbox        ║\n" +
                "║  run-tcl <file>     Execute OpenSees TCL script       ║\n" +
                "║  run-py <file>      Execute OpenSeesPy Python script  ║\n" +
                "║  python <args>      Run Python 3.11 (OpenSeesPy/Gmsh) ║\n" +
                "║  gmsh <args>        Run Gmsh 5.0.0 CLI                ║\n" +
                "║  draw <args>        Run OCCT DRAWEXE -b headless      ║\n" +
                "║  run-test-tcl       Cantilever beam TCL test          ║\n" +
                "║  run-test-py        Portal frame + ARPACK + Gmsh test ║\n" +
                "║  run-test-mumps     MUMPS (METIS/SCOTCH) solver test  ║\n" +
                "║  run-test-draw      OCCT DRAWEXE -b CAD box test      ║\n" +
                "║  uname / whoami     Show runtime & ABI information    ║\n" +
                "╚═══════════════════════════════════════════════════════╝";
        return new CommandResult(help, true);
    }

    private CommandResult cmdLs(String[] args) {
        boolean showHidden = args.length > 0 && args[0].equals("-a");
        File dir = currentDir;
        for (String arg : args) {
            if (!arg.startsWith("-")) {
                dir = resolveFile(arg);
                break;
            }
        }
        if (!dir.exists() || !dir.isDirectory()) {
            return new CommandResult("ls: cannot access '" + dir.getName() + "': No such directory", false);
        }
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) {
            return new CommandResult("(empty directory)", true);
        }
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        StringBuilder sb = new StringBuilder();
        for (File f : files) {
            if (!showHidden && f.getName().startsWith(".")) continue;
            String suffix = f.isDirectory() ? "/" : "";
            String size = f.isFile() ? String.format(" (%d bytes)", f.length()) : "";
            sb.append(f.getName()).append(suffix).append(size).append("\n");
        }
        return new CommandResult(sb.toString().trim(), true);
    }

    private CommandResult cmdPwd() {
        return new CommandResult(currentDir.getAbsolutePath(), true);
    }

    private CommandResult cmdCd(String[] args) {
        if (args.length == 0) {
            currentDir = rootDir;
            return new CommandResult("", true);
        }
        File target = resolveFile(args[0]);
        if (!target.exists()) {
            return new CommandResult("cd: no such directory: " + args[0], false);
        }
        if (!target.isDirectory()) {
            return new CommandResult("cd: not a directory: " + args[0], false);
        }
        try {
            if (!target.getCanonicalPath().startsWith(rootDir.getCanonicalPath())) {
                return new CommandResult("cd: permission denied (outside sandbox)", false);
            }
        } catch (IOException e) {
            return new CommandResult("cd: error: " + e.getMessage(), false);
        }
        currentDir = target;
        return new CommandResult("", true);
    }

    private CommandResult cmdMkdir(String[] args) {
        if (args.length == 0) {
            return new CommandResult("mkdir: missing operand", false);
        }
        File dir = resolveFile(args[0]);
        if (dir.exists()) {
            return new CommandResult("mkdir: cannot create '" + args[0] + "': File exists", false);
        }
        boolean ok = dir.mkdirs();
        return new CommandResult(ok ? "Directory created: " + args[0] : "mkdir: failed to create directory", ok);
    }

    private CommandResult cmdRm(String[] args) {
        if (args.length == 0) {
            return new CommandResult("rm: missing operand", false);
        }
        boolean recursive = false;
        String target = null;
        for (String arg : args) {
            if (arg.equals("-rf") || arg.equals("-r") || arg.equals("-f")) {
                recursive = true;
            } else {
                target = arg;
            }
        }
        if (target == null) {
            return new CommandResult("rm: missing file operand", false);
        }
        File file = resolveFile(target);
        if (!file.exists()) {
            return new CommandResult("rm: cannot remove '" + target + "': No such file or directory", false);
        }
        if (file.isDirectory() && !recursive) {
            return new CommandResult("rm: cannot remove '" + target + "': Is a directory (use rm -rf)", false);
        }
        boolean ok = deleteRecursive(file);
        return new CommandResult(ok ? "Removed: " + target : "rm: failed to remove " + target, ok);
    }

    private CommandResult cmdCat(String[] args) {
        if (args.length == 0) {
            return new CommandResult("cat: missing file operand", false);
        }
        File file = resolveFile(args[0]);
        if (!file.exists()) {
            return new CommandResult("cat: " + args[0] + ": No such file", false);
        }
        if (file.isDirectory()) {
            return new CommandResult("cat: " + args[0] + ": Is a directory", false);
        }
        try {
            byte[] bytes = readFileBytes(file);
            String content = new String(bytes);
            if (content.length() > 10000) {
                content = content.substring(0, 10000) + "\n... (truncated)";
            }
            return new CommandResult(content, true);
        } catch (IOException e) {
            return new CommandResult("cat: error reading " + args[0] + ": " + e.getMessage(), false);
        }
    }

    private CommandResult cmdRunTcl(String[] args) {
        if (args.length == 0) {
            return new CommandResult("run-tcl: missing script path", false);
        }
        if (executor == null) {
            return new CommandResult("Error: OpenSees executor not available", false);
        }
        File script = resolveFile(args[0]);
        if (!script.exists()) {
            return new CommandResult("run-tcl: script not found: " + args[0], false);
        }
        return new CommandResult(executor.executeTclScript(script.getAbsolutePath()), true);
    }

    private CommandResult cmdRunPy(String[] args) {
        if (args.length == 0) {
            return new CommandResult("run-py: missing script path", false);
        }
        if (executor == null) {
            return new CommandResult("Error: OpenSees executor not available", false);
        }
        File script = resolveFile(args[0]);
        if (!script.exists()) {
            return new CommandResult("run-py: script not found: " + args[0], false);
        }
        return new CommandResult(executor.executePythonScript(script.getAbsolutePath()), true);
    }

    private CommandResult cmdPython(String[] args) {
        if (executor == null) {
            return new CommandResult("Error: OpenSees executor not available", false);
        }
        List<String> pyArgs = args.length == 0 ? Arrays.asList("--version") : Arrays.asList(args);
        return new CommandResult(executor.executePythonArgs(pyArgs, currentDir), true);
    }

    private CommandResult cmdGmsh(String[] args) {
        if (executor == null) {
            return new CommandResult("Error: OpenSees executor not available", false);
        }
        List<String> gArgs = args.length == 0 ? Arrays.asList("-version") : Arrays.asList(args);
        return new CommandResult(executor.executeGmsh(gArgs, currentDir), true);
    }

    private CommandResult cmdDraw(String[] args) {
        if (executor == null) {
            return new CommandResult("Error: OpenSees executor not available", false);
        }
        if (args.length == 0) {
            return cmdRunTestDraw();
        }
        return new CommandResult(executor.executeDrawArgs(Arrays.asList(args), currentDir), true);
    }

    private CommandResult cmdRunTestTcl() {
        if (executor == null) {
            return new CommandResult("Error: OpenSees executor not available", false);
        }
        String tclScript =
                "wipe\n" +
                "model BasicBuilder -ndm 2 -ndf 3\n" +
                "node 1 0.0 0.0\n" +
                "node 2 10.0 0.0\n" +
                "fix 1 1 1 1\n" +
                "geomTransf Linear 1\n" +
                "element elasticBeamColumn 1 1 2 0.01 2.0e8 0.0001 1\n" +
                "timeSeries Linear 1\n" +
                "pattern Plain 1 1 {\n" +
                "    load 2 0.0 -100.0 0.0\n" +
                "}\n" +
                "system BandGeneral\n" +
                "numberer RCM\n" +
                "constraints Plain\n" +
                "integrator LoadControl 1.0\n" +
                "algorithm Linear\n" +
                "analysis Static\n" +
                "analyze 1\n" +
                "puts \"=== Cantilever Beam Analysis (TCL) ===\"\n" +
                "puts \"Node 2 Uy = [nodeDisp 2 2] m\"\n" +
                "puts \"Theoretical: -1.66666666666667 m\"\n" +
                "exit\n";
        return new CommandResult("=== Running Cantilever Beam TCL Test ===\n"
                + executor.executeTclScriptContent(tclScript), true);
    }

    private CommandResult cmdRunTestPy() {
        if (executor == null) {
            return new CommandResult("Error: OpenSees executor not available", false);
        }
        String pyScript =
                "import math, numpy as np, openseespy.opensees as ops, gmsh\n" +
                "ops.wipe()\n" +
                "ops.model('basic', '-ndm', 2, '-ndf', 3)\n" +
                "ops.node(1, 0.0, 0.0)\n" +
                "ops.node(2, 4.0, 0.0)\n" +
                "ops.node(3, 0.0, 3.0)\n" +
                "ops.node(4, 4.0, 3.0)\n" +
                "ops.fix(1, 1, 1, 1)\n" +
                "ops.fix(2, 1, 1, 1)\n" +
                "ops.mass(3, 10.0, 10.0, 1.0)\n" +
                "ops.mass(4, 10.0, 10.0, 1.0)\n" +
                "ops.geomTransf('Linear', 1)\n" +
                "ops.element('elasticBeamColumn', 1, 1, 3, 0.04, 2.0e8, 5.33e-4, 1)\n" +
                "ops.element('elasticBeamColumn', 2, 2, 4, 0.04, 2.0e8, 5.33e-4, 1)\n" +
                "ops.element('elasticBeamColumn', 3, 3, 4, 0.04, 2.0e8, 5.33e-4, 1)\n" +
                "eigenValues = ops.eigen(3)\n" +
                "print('=== Portal Frame Modal Analysis (OpenSeesPy + ARPACK) ===')\n" +
                "for i, ev in enumerate(eigenValues):\n" +
                "    T = 2 * math.pi / math.sqrt(ev)\n" +
                "    print(f'Mode {i+1}: T = {T:.4f} s, f = {1/T:.4f} Hz')\n" +
                "gmsh.initialize()\n" +
                "gmsh.option.setNumber('General.Terminal', 0)\n" +
                "gmsh.model.add('box')\n" +
                "gmsh.model.occ.addBox(0, 0, 0, 1, 0.3, 0.3)\n" +
                "gmsh.model.occ.synchronize()\n" +
                "gmsh.model.mesh.generate(3)\n" +
                "ntags, _, _ = gmsh.model.mesh.getNodes()\n" +
                "gmsh.finalize()\n" +
                "print(f'NumPy {np.__version__} | Gmsh OCCT 3D mesh nodes: {len(ntags)}')\n" +
                "print('Analysis completed successfully.')\n";
        return new CommandResult("=== Running Portal Frame Python Test ===\n"
                + executor.executePyScriptContent(pyScript), true);
    }

    private CommandResult cmdRunTestMumps() {
        if (executor == null) {
            return new CommandResult("Error: OpenSees executor not available", false);
        }
        String pyScript =
                "import opensees as ops\n" +
                "for label, icntl7 in [('METIS', 5), ('SCOTCH', 3)]:\n" +
                "    ops.wipe()\n" +
                "    ops.model('basic', '-ndm', 2, '-ndf', 3)\n" +
                "    ops.node(1, 0.0, 0.0)\n" +
                "    ops.node(2, 10.0, 0.0)\n" +
                "    ops.fix(1, 1, 1, 1)\n" +
                "    ops.geomTransf('Linear', 1)\n" +
                "    ops.element('elasticBeamColumn', 1, 1, 2, 0.01, 2.0e8, 1.0e-4, 1)\n" +
                "    ops.timeSeries('Linear', 1)\n" +
                "    ops.pattern('Plain', 1, 1)\n" +
                "    ops.load(2, 0.0, -100.0, 0.0)\n" +
                "    ops.system('Mumps', '-ICNTL7', icntl7)\n" +
                "    ops.numberer('RCM')\n" +
                "    ops.constraints('Plain')\n" +
                "    ops.integrator('LoadControl', 1.0)\n" +
                "    ops.algorithm('Linear')\n" +
                "    ops.analysis('Static')\n" +
                "    ops.analyze(1)\n" +
                "    uy = ops.nodeDisp(2, 2)\n" +
                "    err = abs(uy - (-100.0 * 1000.0 / (3.0 * 2.0e8 * 1.0e-4)))\n" +
                "    print(f'MUMPS ({label}): Uy = {uy:.12f} m (abs_err = {err:.3e})')\n";
        return new CommandResult("=== Running MUMPS (METIS/SCOTCH) Test ===\n"
                + executor.executePyScriptContent(pyScript), true);
    }

    private CommandResult cmdRunTestDraw() {
        if (executor == null) {
            return new CommandResult("Error: OpenSees executor not available", false);
        }
        String drawScript =
                "pload ALL\n" +
                "box b 10 10 10\n" +
                "writebrep b test_box.brep\n" +
                "puts \"DRAWEXE HEADLESS BOX CREATED SUCCESSFULLY\"\n" +
                "exit\n";
        return new CommandResult("=== Running OCCT DRAWEXE -b Headless Test ===\n"
                + executor.executeDrawScriptContent(drawScript, currentDir), true);
    }

    private File resolveFile(String path) {
        if (path.startsWith("/")) {
            return new File(path);
        }
        if (path.equals("..")) {
            File parent = currentDir.getParentFile();
            return parent != null ? parent : currentDir;
        }
        if (path.equals(".")) {
            return currentDir;
        }
        return new File(currentDir, path);
    }

    private boolean deleteRecursive(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        return file.delete();
    }

    private byte[] readFileBytes(File file) throws IOException {
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int offset = 0;
            while (offset < data.length) {
                int read = fis.read(data, offset, data.length - offset);
                if (read < 0) break;
                offset += read;
            }
            return data;
        }
    }

    public File getCurrentDir() {
        return currentDir;
    }

    public void setCurrentDir(File dir) {
        this.currentDir = dir;
    }
}
