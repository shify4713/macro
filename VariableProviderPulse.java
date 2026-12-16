package net.pulse;

import net.eq2online.macros.scripting.VariableCache;
import net.eq2online.macros.scripting.api.APIVersion;
import net.minecraft.client.Minecraft;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.*;
import java.lang.reflect.Method;

@APIVersion(16)
public class VariableProviderPulse extends VariableCache {
    private boolean initialized = false;
    private Method tickMethod = null;

    public VariableProviderPulse() {}

    @Override
    public void onInit() {
        ensureLoaded();
    }

    private void ensureLoaded() {
        if (initialized) return;
        initialized = true;
        try {
            File mcDir = Minecraft.func_71410_x().field_71412_D;
            File macrosDir = new File(mcDir, "liteconfig/common/macros");
            if (!macrosDir.exists()) macrosDir.mkdirs();

            File dllFile = new File(macrosDir, "PulseCore.dll");
            try (InputStream in = VariableProviderPulse.class.getResourceAsStream("/assets/pulse/PulseCore.dll")) {
                if (in != null) {
                    try (FileOutputStream out = new FileOutputStream(dllFile)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    }
                }
            }

            ClassLoader cl = VariableProviderPulse.class.getClassLoader();
            if (cl instanceof LaunchClassLoader && dllFile.exists()) {
                ((LaunchClassLoader) cl).addURL(dllFile.toURI().toURL());
            }

            Class<?> engineCls = Class.forName("net.pulse.core.PulseCore", true, cl);
            engineCls.getMethod("init").invoke(null);
            tickMethod = engineCls.getMethod("onTick");
        } catch (Throwable t) {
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
