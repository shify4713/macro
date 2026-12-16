package net.pulse.core;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import org.lwjgl.input.Keyboard;

import java.io.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class PulseCore {
    private static PulseConfig config;
    private static boolean greeted = false;
    private static boolean autoSentThisSession = false;
    private static boolean wasKeyDown = false;
    private static long lastAdTime = 0L;
    private static int adIndex = 0;
    private static long timerEndMs = 0L;

    public static void init() {
        config = PulseConfig.load(McBridge.getMcDir());
        lastAdTime = System.currentTimeMillis();
    }

    public static void onTick() {
        if (config == null) init();

        if (!McBridge.isInWorld()) {
            greeted = false;
            autoSentThisSession = false;
            wasKeyDown = false;
            return;
        }

        if (!greeted) {
            greeted = true;
            String keyName = Keyboard.getKeyName(config.menuKey);
            McBridge.printChat("§8[§bPULSE§8] §fМодуль §bPulse Core §fзагружен! Нажми §a" + keyName + " §fдля открытия меню.");
        }

        if (config.autoSendEnabled && !autoSentThisSession) {
            autoSentThisSession = true;
            runAutoSend(config);
        }

        long now = System.currentTimeMillis();
        if (config.autoAdEnabled && now - lastAdTime >= config.autoAdIntervalSec * 1000L) {
            lastAdTime = now;
            sendNextAd(config);
        }

        if (config.timerEnabled && timerEndMs > 0 && now >= timerEndMs) {
            config.timerEnabled = false;
            timerEndMs = 0L;
            McBridge.printChat("§8[§bPULSE§8] §eТаймер §f\"" + config.timerLabel + "\" §eзавершён!");
        }

        boolean down = false;
        try {
            down = Keyboard.isKeyDown(config.menuKey);
        } catch (Throwable ignored) {}

        if (down && !wasKeyDown && McBridge.getCurrentScreen() == null) {
            McBridge.displayScreen(new PulseGuiScreen(config));
        }
        wasKeyDown = down;
    }

    static void sendNextAd(PulseConfig cfg) {
        if (cfg.autoAdMessages == null || cfg.autoAdMessages.trim().isEmpty()) return;
        String[] parts = cfg.autoAdMessages.split(";");
        if (parts.length == 0) return;
        String msg = parts[adIndex % parts.length].trim();
        adIndex++;
        if (!msg.isEmpty()) McBridge.sendChat(msg);
    }

    static void runAutoSend(PulseConfig cfg) {
        if (cfg.autoSendCommands == null || cfg.autoSendCommands.trim().isEmpty()) return;
        for (String cmd : cfg.autoSendCommands.split(";")) {
            if (!cmd.trim().isEmpty()) McBridge.sendChat(cmd.trim());
        }
    }

    static void resetTimer(PulseConfig cfg) {
        timerEndMs = System.currentTimeMillis() + cfg.timerMinutes * 60_000L;
        McBridge.printChat("§8[§bPULSE§8] §fТаймер §e" + cfg.timerLabel + " §fзапущен на §b" + cfg.timerMinutes + " мин.");
    }
}

class PulseConfig {
    int menuKey = 199; // KEY_HOME
    boolean autoAdEnabled = false;
    int autoAdIntervalSec = 180;
    String autoAdMessages = "!Продам ресурсы на /warp shop;!Куплю материю";
    boolean autoSendEnabled = false;
    String autoSendCommands = "/fly;/home";
    boolean radarHudEnabled = true;
    int radarRadius = 64;
    boolean timerEnabled = false;
    int timerMinutes = 15;
    String timerLabel = "Босс";

    private static File getConfigFile(File mcDir) {
        File dir = new File(mcDir, "liteconfig/common/macros");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "pulse_config.cfg");
    }

    static PulseConfig load(File mcDir) {
        PulseConfig cfg = new PulseConfig();
        File f = getConfigFile(mcDir);
        if (!f.exists()) {
            cfg.save(mcDir);
            return cfg;
        }
        Properties p = new Properties();
        try (InputStreamReader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            p.load(r);
            cfg.menuKey = parseInt(p.getProperty("menuKey"), 199);
            cfg.autoAdEnabled = Boolean.parseBoolean(p.getProperty("autoAdEnabled", "false"));
            cfg.autoAdIntervalSec = parseInt(p.getProperty("autoAdIntervalSec"), 180);
            cfg.autoAdMessages = p.getProperty("autoAdMessages", cfg.autoAdMessages);
            cfg.autoSendEnabled = Boolean.parseBoolean(p.getProperty("autoSendEnabled", "false"));
            cfg.autoSendCommands = p.getProperty("autoSendCommands", cfg.autoSendCommands);
            cfg.radarHudEnabled = Boolean.parseBoolean(p.getProperty("radarHudEnabled", "true"));
            cfg.radarRadius = parseInt(p.getProperty("radarRadius"), 64);
            cfg.timerEnabled = Boolean.parseBoolean(p.getProperty("timerEnabled", "false"));
            cfg.timerMinutes = parseInt(p.getProperty("timerMinutes"), 15);
            cfg.timerLabel = p.getProperty("timerLabel", cfg.timerLabel);
        } catch (Throwable ignored) {}
        return cfg;
    }

    void save(File mcDir) {
        File f = getConfigFile(mcDir);
        Properties p = new Properties();
        p.setProperty("menuKey", String.valueOf(menuKey));
        p.setProperty("autoAdEnabled", String.valueOf(autoAdEnabled));
        p.setProperty("autoAdIntervalSec", String.valueOf(autoAdIntervalSec));
        p.setProperty("autoAdMessages", autoAdMessages);
        p.setProperty("autoSendEnabled", String.valueOf(autoSendEnabled));
        p.setProperty("autoSendCommands", autoSendCommands);
        p.setProperty("radarHudEnabled", String.valueOf(radarHudEnabled));
        p.setProperty("radarRadius", String.valueOf(radarRadius));
        p.setProperty("timerEnabled", String.valueOf(timerEnabled));
        p.setProperty("timerMinutes", String.valueOf(timerMinutes));
        p.setProperty("timerLabel", timerLabel);
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            p.store(w, "Pulse Core Config");
        } catch (Throwable ignored) {}
    }

    private static int parseInt(String s, int def) {
        if (s == null) return def;
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }
}

class McBridge {
    static Minecraft mc() {
        try { return Minecraft.func_71410_x(); } catch (Throwable t) { return null; }
    }

    static File getMcDir() {
        Minecraft m = mc();
        return (m != null && m.field_71412_D != null) ? m.field_71412_D : new File(".");
    }

    static boolean isInWorld() {
        Minecraft m = mc();
        return m != null && m.field_71439_g != null && m.field_71441_e != null;
    }

    static GuiScreen getCurrentScreen() {
        Minecraft m = mc();
        return m != null ? m.field_71462_r : null;
    }

    static void displayScreen(GuiScreen screen) {
        Minecraft m = mc();
        if (m != null) {
            try { m.func_147108_a(screen); } catch (Throwable ignored) {}
        }
    }

    static void printChat(String text) {
        Minecraft m = mc();
        if (m == null || m.field_71439_g == null) return;
        try {
            IChatComponent comp = new ChatComponentText(text);
            Method addMsg = findMethod(m.field_71439_g.getClass(), "func_145747_a", "addChatMessage", IChatComponent.class);
            if (addMsg != null) addMsg.invoke(m.field_71439_g, comp);
        } catch (Throwable ignored) {}
    }

    static void sendChat(String text) {
        Minecraft m = mc();
        if (m == null || m.field_71439_g == null || text == null || text.trim().isEmpty()) return;
        try {
            Method sendMsg = findMethod(m.field_71439_g.getClass(), "func_71165_d", "sendChatMessage", String.class);
            if (sendMsg != null) sendMsg.invoke(m.field_71439_g, text.trim());
        } catch (Throwable ignored) {}
    }

    static List<String> getNearbyPlayers(int maxRadius) {
        List<String> res = new ArrayList<>();
        Minecraft m = mc();
        if (m == null || m.field_71441_e == null || m.field_71439_g == null) return res;
        try {
            Field playersField = findField(m.field_71441_e.getClass(), "field_73010_i", "playerEntities");
            if (playersField == null) return res;
            List<?> players = (List<?>) playersField.get(m.field_71441_e);
            if (players == null) return res;

            double px = getDoubleField(m.field_71439_g, "field_70165_t", "posX");
            double py = getDoubleField(m.field_71439_g, "field_70163_u", "posY");
            double pz = getDoubleField(m.field_71439_g, "field_70161_v", "posZ");

            for (Object obj : players) {
                if (obj == null || obj == m.field_71439_g) continue;
                Method nameM = findMethod(obj.getClass(), "func_70005_c_", "getCommandSenderName");
                if (nameM == null) continue;
                String name = String.valueOf(nameM.invoke(obj));
                if (name.startsWith("§") || name.trim().isEmpty()) continue;

                double ex = getDoubleField(obj, "field_70165_t", "posX");
                double ey = getDoubleField(obj, "field_70163_u", "posY");
                double ez = getDoubleField(obj, "field_70161_v", "posZ");
                int dist = (int) Math.round(Math.sqrt((ex - px)*(ex - px) + (ey - py)*(ey - py) + (ez - pz)*(ez - pz)));
                if (dist <= maxRadius) res.add(name + " (" + dist + "m)");
            }
        } catch (Throwable ignored) {}
        return res;
    }

    private static double getDoubleField(Object obj, String srg, String mcp) {
        try {
            Field f = findField(obj.getClass(), srg, mcp);
            return f != null ? f.getDouble(obj) : 0.0;
        } catch (Throwable t) { return 0.0; }
    }

    private static Field findField(Class<?> cls, String srg, String mcp) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try { Field f = cur.getDeclaredField(srg); f.setAccessible(true); return f; } catch (NoSuchFieldException ignored) {}
            try { Field f = cur.getDeclaredField(mcp); f.setAccessible(true); return f; } catch (NoSuchFieldException ignored) {}
            cur = cur.getSuperclass();
        }
        return null;
    }

    private static Method findMethod(Class<?> cls, String srg, String mcp, Class<?>... params) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try { Method m = cur.getDeclaredMethod(srg, params); m.setAccessible(true); return m; } catch (NoSuchMethodException ignored) {}
            try { Method m = cur.getDeclaredMethod(mcp, params); m.setAccessible(true); return m; } catch (NoSuchMethodException ignored) {}
            cur = cur.getSuperclass();
        }
        return null;
    }
}

class PulseGuiScreen extends GuiScreen {
    private final PulseConfig cfg;
    private int activeTab = 0;
    private int editingField = -1;
    private String inputBuffer = "";
    private boolean waitingKeyBind = false;
    private static final String[] TABS = { "Главная", "Авто-реклама", "Авто-вход", "Радар и Таймер" };

    PulseGuiScreen(PulseConfig cfg) { this.cfg = cfg; }

    @Override public boolean func_73868_f() { return false; }

    @Override
    public void func_73866_w_() {
        this.editingField = -1;
        this.waitingKeyBind = false;
    }

    @Override
    public void func_73863_a(int mouseX, int mouseY, float partialTicks) {
        Gui.func_73734_a(0, 0, field_146294_l, field_146295_m, 0xAA0A0E17);
        int w = 420, h = 260;
        int x = (field_146294_l - w) / 2, y = (field_146295_m - h) / 2;

        Gui.func_73734_a(x, y, x + w, y + h, 0xEE131926);
        Gui.func_73734_a(x, y, x + w, y + 3, 0xFF00D2FF);
        drawTxt("§b§lPULSE §fCORE §7v1.0  |  §aJava 25 Safe", x + 12, y + 10, 0xFFFFFF);
        drawTxt("§7[ESC] Закрыть", x + w - 78, y + 10, 0xAAAAAA);

        int tabX = x + 12, tabY = y + 28;
        for (int i = 0; i < TABS.length; i++) {
            boolean sel = (i == activeTab);
            Gui.func_73734_a(tabX, tabY, tabX + 96, tabY + 20, sel ? 0xFF00D2FF : 0xFF1E2738);
            drawTxt((sel ? "§0§l" : "§7") + TABS[i], tabX + 8, tabY + 6, 0xFFFFFF);
            tabX += 100;
        }

        int cx = x + 12, cy = y + 58;
        Gui.func_73734_a(cx, cy, x + w - 12, y + h - 12, 0xFF182030);

        if (activeTab == 0) {
            drawTxt("§fСтатус: §aАктивен (PulseCore.dll загружен)", cx + 12, cy + 12, 0xFFFFFF);
            String keyName = waitingKeyBind ? "§eНажмите клавишу..." : "§b" + Keyboard.getKeyName(cfg.menuKey) + " (" + cfg.menuKey + ")";
            drawButton(cx + 12, cy + 34, 240, 22, "Клавиша меню: " + keyName, 0xFF232F46);
            drawTxt("§7Игроков рядом (радиус " + cfg.radarRadius + "м):", cx + 12, cy + 68, 0xCCCCCC);
            List<String> nearby = McBridge.getNearbyPlayers(cfg.radarRadius);
            if (nearby.isEmpty()) {
                drawTxt("§8Никого нет рядом", cx + 16, cy + 82, 0x888888);
            } else {
                int py = cy + 82;
                for (int i = 0; i < Math.min(nearby.size(), 6); i++) {
                    drawTxt("§a• §f" + nearby.get(i), cx + 16, py, 0xFFFFFF);
                    py += 12;
                }
            }
        } else if (activeTab == 1) {
            drawToggle(cx + 12, cy + 12, 180, 22, "Авто-реклама", cfg.autoAdEnabled);
            drawInputBox(cx + 12, cy + 44, 372, 22, "Сообщения (через ;):", cfg.autoAdMessages, editingField == 0);
            drawInputBox(cx + 12, cy + 86, 160, 22, "Интервал (сек):", String.valueOf(cfg.autoAdIntervalSec), editingField == 1);
            drawButton(cx + 184, cy + 86, 140, 22, "§aОтправить сейчас", 0xFF1F4E3D);
        } else if (activeTab == 2) {
            drawToggle(cx + 12, cy + 12, 180, 22, "Авто-вход (команды)", cfg.autoSendEnabled);
            drawInputBox(cx + 12, cy + 44, 372, 22, "Команды при входе (через ;):", cfg.autoSendCommands, editingField == 2);
            drawButton(cx + 12, cy + 92, 180, 22, "§eВыполнить команды сейчас", 0xFF3A3420);
        } else if (activeTab == 3) {
            drawToggle(cx + 12, cy + 12, 180, 22, "Радар игроков", cfg.radarHudEnabled);
            drawToggle(cx + 12, cy + 42, 180, 22, "Таймер босса / КД", cfg.timerEnabled);
            drawInputBox(cx + 12, cy + 74, 160, 22, "Минут:", String.valueOf(cfg.timerMinutes), editingField == 3);
            drawInputBox(cx + 184, cy + 74, 200, 22, "Название:", cfg.timerLabel, editingField == 4);
        }
        super.func_73863_a(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void func_73864_a(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton != 0) return;
        int w = 420, h = 260;
        int x = (field_146294_l - w) / 2, y = (field_146295_m - h) / 2;

        int tabX = x + 12, tabY = y + 28;
        for (int i = 0; i < TABS.length; i++) {
            if (inBox(mouseX, mouseY, tabX, tabY, 96, 20)) { commitEdit(); activeTab = i; return; }
            tabX += 100;
        }

        int cx = x + 12, cy = y + 58;
        if (activeTab == 0) {
            if (inBox(mouseX, mouseY, cx + 12, cy + 34, 240, 22)) waitingKeyBind = true;
        } else if (activeTab == 1) {
            if (inBox(mouseX, mouseY, cx + 12, cy + 12, 180, 22)) { cfg.autoAdEnabled = !cfg.autoAdEnabled; cfg.save(McBridge.getMcDir()); }
            else if (inBox(mouseX, mouseY, cx + 12, cy + 56, 372, 22)) startEdit(0, cfg.autoAdMessages);
            else if (inBox(mouseX, mouseY, cx + 12, cy + 98, 160, 22)) startEdit(1, String.valueOf(cfg.autoAdIntervalSec));
            else if (inBox(mouseX, mouseY, cx + 184, cy + 86, 140, 22)) PulseCore.sendNextAd(cfg);
        } else if (activeTab == 2) {
            if (inBox(mouseX, mouseY, cx + 12, cy + 12, 180, 22)) { cfg.autoSendEnabled = !cfg.autoSendEnabled; cfg.save(McBridge.getMcDir()); }
            else if (inBox(mouseX, mouseY, cx + 12, cy + 56, 372, 22)) startEdit(2, cfg.autoSendCommands);
            else if (inBox(mouseX, mouseY, cx + 12, cy + 92, 180, 22)) PulseCore.runAutoSend(cfg);
        } else if (activeTab == 3) {
            if (inBox(mouseX, mouseY, cx + 12, cy + 12, 180, 22)) { cfg.radarHudEnabled = !cfg.radarHudEnabled; cfg.save(McBridge.getMcDir()); }
            else if (inBox(mouseX, mouseY, cx + 12, cy + 42, 180, 22)) {
                cfg.timerEnabled = !cfg.timerEnabled;
                if (cfg.timerEnabled) PulseCore.resetTimer(cfg);
                cfg.save(McBridge.getMcDir());
            }
            else if (inBox(mouseX, mouseY, cx + 12, cy + 86, 160, 22)) startEdit(3, String.valueOf(cfg.timerMinutes));
            else if (inBox(mouseX, mouseY, cx + 184, cy + 86, 200, 22)) startEdit(4, cfg.timerLabel);
        }
    }

    @Override
    protected void func_73869_a(char typedChar, int keyCode) {
        if (waitingKeyBind) {
            if (keyCode != Keyboard.KEY_ESCAPE && keyCode > 0) { cfg.menuKey = keyCode; cfg.save(McBridge.getMcDir()); }
            waitingKeyBind = false;
            return;
        }
        if (editingField != -1) {
            if (keyCode == Keyboard.KEY_RETURN) { commitEdit(); return; }
            if (keyCode == Keyboard.KEY_ESCAPE) { editingField = -1; return; }
            if (keyCode == Keyboard.KEY_BACK) {
                if (!inputBuffer.isEmpty()) inputBuffer = inputBuffer.substring(0, inputBuffer.length() - 1);
                return;
            }
            if (typedChar >= 32 && typedChar != 127) { inputBuffer += typedChar; return; }
        }
        if (keyCode == Keyboard.KEY_ESCAPE || keyCode == cfg.menuKey) {
            commitEdit();
            McBridge.displayScreen(null);
        }
    }

    private void startEdit(int fieldId, String currentVal) {
        commitEdit();
        editingField = fieldId;
        inputBuffer = currentVal != null ? currentVal : "";
    }

    private void commitEdit() {
        if (editingField == -1) return;
        if (editingField == 0) cfg.autoAdMessages = inputBuffer;
        else if (editingField == 1) { try { cfg.autoAdIntervalSec = Math.max(10, Integer.parseInt(inputBuffer.trim())); } catch (Exception ignored) {} }
        else if (editingField == 2) cfg.autoSendCommands = inputBuffer;
        else if (editingField == 3) { try { cfg.timerMinutes = Math.max(1, Integer.parseInt(inputBuffer.trim())); } catch (Exception ignored) {} }
        else if (editingField == 4) cfg.timerLabel = inputBuffer;
        editingField = -1;
        cfg.save(McBridge.getMcDir());
    }

    private void drawToggle(int x, int y, int w, int h, String label, boolean state) {
        Gui.func_73734_a(x, y, x + w, y + h, state ? 0xFF164A3B : 0xFF2A2229);
        drawTxt((state ? "§a[ВКЛ] §f" : "§c[ВЫКЛ] §7") + label, x + 8, y + 7, 0xFFFFFF);
    }

    private void drawButton(int x, int y, int w, int h, String label, int bg) {
        Gui.func_73734_a(x, y, x + w, y + h, bg);
        drawTxt(label, x + 8, y + 7, 0xFFFFFF);
    }

    private void drawInputBox(int x, int y, int w, int h, String title, String value, boolean active) {
        drawTxt("§7" + title, x, y, 0xCCCCCC);
        int by = y + 12;
        Gui.func_73734_a(x, by, x + w, by + h, active ? 0xFF00D2FF : 0xFF2D384D);
        Gui.func_73734_a(x + 1, by + 1, x + w - 1, by + h - 1, 0xFF0F141F);
        String shown = active ? (inputBuffer + "§b_") : value;
        if (shown.length() > 54) shown = shown.substring(0, 54) + "...";
        drawTxt("§f" + shown, x + 6, by + 7, 0xFFFFFF);
    }

    private void drawTxt(String s, int x, int y, int color) {
        if (field_146289_q != null) field_146289_q.func_78261_a(s, x, y, color);
    }

    private boolean inBox(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
