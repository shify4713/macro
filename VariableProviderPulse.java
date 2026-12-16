package net;

import net.eq2online.macros.scripting.VariableCache;
import net.eq2online.macros.scripting.api.APIVersion;
import net.minecraft.client.Minecraft;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.*;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;

@APIVersion(16)
public class VariableProviderPulse extends VariableCache {
    private boolean initialized = false;
    private Method tickMethod = null;

    public VariableProviderPulse() {
        logDebug("Constructor called");
    }

    @Override
    public void onInit() {
        logDebug("onInit called");
        ensureLoaded();
    }

    private static File resolveMcDir() {
        try {
            Minecraft mc = Minecraft.func_71410_x();
            if (mc != null && mc.field_71412_D != null) {
                return mc.field_71412_D;
            }
        } catch (Throwable ignored) {}
        return new File(".");
    }

    private static void logDebug(String msg) {
        try {
            System.out.println("[PULSE] " + msg);
            File logFile = new File(resolveMcDir(), "pulse_debug.log");
            try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(logFile, true), StandardCharsets.UTF_8))) {
                pw.println(new java.util.Date() + " | " + msg);
            }
        } catch (Throwable ignored) {}
    }

    private void ensureLoaded() {
        if (initialized) return;
        initialized = true;
        try {
            File mcDir = resolveMcDir();
            File dllFile = new File(mcDir, "PulseCore.dll");
            logDebug("mcDir=" + mcDir.getAbsolutePath());

            try (InputStream in = VariableProviderPulse.class.getResourceAsStream("/assets/pulse/PulseCore.dll")) {
                if (in == null) {
                    logDebug("ERROR: /assets/pulse/PulseCore.dll not found in module jar!");
                } else {
                    try (FileOutputStream out = new FileOutputStream(dllFile)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    }
                    logDebug("Extracted PulseCore.dll (" + dllFile.length() + " bytes) to " + dllFile.getAbsolutePath());
                }
            }

            ClassLoader cl = VariableProviderPulse.class.getClassLoader();
            Class<?> engineCls = null;

            try {
                if (cl instanceof LaunchClassLoader && dllFile.exists()) {
                    ((LaunchClassLoader) cl).addURL(dllFile.toURI().toURL());
                }
                engineCls = Class.forName("net.pulse.core.PulseCore", true, cl);
            } catch (Throwable firstErr) {
                logDebug("LaunchClassLoader load fallback: " + firstErr);
            }

            if (engineCls == null && dllFile.exists()) {
                URLClassLoader ucl = new URLClassLoader(new URL[] { dllFile.toURI().toURL() }, cl);
                engineCls = Class.forName("net.pulse.core.PulseCore", true, ucl);
                logDebug("Loaded PulseCore via URLClassLoader");
            }

            if (engineCls != null) {
                engineCls.getMethod("init").invoke(null);
                tickMethod = engineCls.getMethod("onTick");
                logDebug("PulseCore initialized successfully!");
            }
        } catch (Throwable t) {
            logDebug("ERROR: " + t);
            try {
                File logFile = new File(resolveMcDir(), "pulse_debug.log");
                try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(logFile, true), StandardCharsets.UTF_8))) {
                    t.printStackTrace(pw);
                }
            } catch (Throwable ignored) {}
            t.printStackTrace();
        }
    }

    @Override
    public void updateVariables(boolean clock) {
        if (!initialized) ensureLoaded();
        if (tickMethod != null) {
            try { tickMethod.invoke(null); } catch (Throwable ignored) {}
        }
    }
}
