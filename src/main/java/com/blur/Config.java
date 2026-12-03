package com.blur;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

public class Config {
    public static class Module {
        public final String name;
        public boolean enabled;
        public int key = -1;
        Module(String n) { name = n; }
    }

    public static final Module TRIGGER = new Module("Trigger");
    public static final Module AIM = new Module("Aim Assist");
    public static final Module ESP = new Module("Player ESP");
    public static final Module PREHIT = new Module("PreHit");
    public static final Module[] MODULES = {TRIGGER, AIM, ESP, PREHIT};

    public static int aimSpeed = 50;   // 1-100
    public static int swapSpeed = 50;  // 1-100

    static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("blurmod.properties"); }

    static int clamp(int v) { return Math.max(1, Math.min(100, v)); }

    public static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(f)) { p.load(in); }
            for (Module m : MODULES) {
                m.enabled = Boolean.parseBoolean(p.getProperty(m.name + ".on", "false"));
                m.key = Integer.parseInt(p.getProperty(m.name + ".key", "-1"));
            }
            aimSpeed = clamp(Integer.parseInt(p.getProperty("aimSpeed", "50")));
            swapSpeed = clamp(Integer.parseInt(p.getProperty("swapSpeed", "50")));
        } catch (Exception ignored) {}
    }

    public static void save() {
        try {
            Properties p = new Properties();
            for (Module m : MODULES) {
                p.setProperty(m.name + ".on", String.valueOf(m.enabled));
                p.setProperty(m.name + ".key", String.valueOf(m.key));
            }
            p.setProperty("aimSpeed", String.valueOf(aimSpeed));
            p.setProperty("swapSpeed", String.valueOf(swapSpeed));
            try (OutputStream out = Files.newOutputStream(file())) { p.store(out, "blurmod"); }
        } catch (Exception ignored) {}
    }
}
