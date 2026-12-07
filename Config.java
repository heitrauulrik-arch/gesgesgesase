package dev.obsidian.client;

import dev.obsidian.client.module.Module;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.ColorToggleSetting;
import dev.obsidian.client.setting.HintSetting;
import dev.obsidian.client.setting.IntSetting;
import dev.obsidian.client.setting.ModeSetting;
import dev.obsidian.client.setting.NameListSetting;
import dev.obsidian.client.setting.PickerSetting;
import dev.obsidian.client.setting.Section;
import dev.obsidian.client.setting.Setting;
import dev.obsidian.client.setting.StringSetting;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Properties;

/**
 * Speichert alle Einstellungen in config/obsidianclient.properties.
 * Die Schluessel sind "Modul.Abschnitt.Einstellung" – alte Dateien bleiben lesbar,
 * neue Einstellungen bekommen einfach ihren Standardwert.
 */
public final class Config {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("obsidianclient.properties");
    private static final Path TMP = FabricLoader.getInstance().getConfigDir().resolve("obsidianclient.properties.tmp");

    private Config() {}

    private static String key(Module m, Section s, Setting st) {
        return m.name + "." + s.title() + "." + st.name;
    }

    public static void load(List<Module> modules) {
        if (!Files.exists(FILE)) return;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (Exception e) {
            return;
        }
        apply(p, modules, true);
    }

    /** Werte aus p uebernehmen. withEnabled = auch An/Aus der Module (beim Teilen per Code nicht). */
    private static void apply(Properties p, List<Module> modules, boolean withEnabled) {
        for (Module m : modules) {
            String en = p.getProperty(m.name + ".enabled");
            if (withEnabled && en != null && m.persistEnabled()) m.loadEnabled(Boolean.parseBoolean(en));
            for (Section s : m.sections()) {
                for (Setting st : s.settings()) {
                    if (st.noSave) continue;
                    String v = p.getProperty(key(m, s, st));
                    if (v == null) continue;
                    try {
                        if (st instanceof BoolSetting b) b.set(Boolean.parseBoolean(v.trim()));
                        else if (st instanceof IntSetting i) i.set(Integer.parseInt(v.trim()));
                        else if (st instanceof ModeSetting md) md.select(Integer.parseInt(v.trim()));
                        else if (st instanceof ColorToggleSetting c) c.set(Boolean.parseBoolean(v.trim()));
                        else if (st instanceof StringSetting t) t.set(v);
                        else if (st instanceof PickerSetting pk) pk.load(v);
                        else if (st instanceof NameListSetting nl) nl.load(v);
                        else if (st instanceof HintSetting h) {
                            String[] parts = v.split(",");
                            h.set(Boolean.parseBoolean(parts[0].trim()), Integer.parseInt(parts[1].trim()));
                        }
                    } catch (Exception ignored) {
                        // Kaputter Eintrag: Standardwert behalten
                    }
                }
            }
        }
    }

    public static void save(List<Module> modules) {
        Properties p = collect(modules);
        try {
            Files.createDirectories(FILE.getParent());
            // Erst in eine Hilfsdatei schreiben, dann ersetzen: so geht die Datei bei einem Absturz nie kaputt
            try (Writer w = Files.newBufferedWriter(TMP, StandardCharsets.UTF_8)) {
                p.store(w, "Obsidian Client");
            }
            try {
                Files.move(TMP, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicNotSupported) {
                Files.move(TMP, FILE, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception ignored) {
            // Speichern ist nicht kritisch
        }
    }

    // ---------------- Teilen per Code ----------------

    private static final String CODE_PREFIX = "OBS-";

    /**
     * Alle Einstellungen als kurzer Text-Code (gzip + Base64), z. B. zum Schicken an einen Freund.
     * Namenslisten (Freunde, Ignorierte) bleiben privat und kommen nicht in den Code.
     */
    public static String exportCode(List<Module> modules) {
        Properties p = collect(modules);
        p.keySet().removeIf(k -> String.valueOf(k).endsWith(".enabled"));
        for (Module m : modules) {
            for (Section s : m.sections()) {
                for (Setting st : s.settings()) {
                    if (st instanceof NameListSetting) p.remove(key(m, s, st));
                }
            }
        }
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            p.store(sw, null);
            String text = sw.toString().replaceAll("(?m)^#.*\\R", "");
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            try (java.util.zip.GZIPOutputStream gz = new java.util.zip.GZIPOutputStream(bytes)) {
                gz.write(text.getBytes(StandardCharsets.UTF_8));
            }
            return CODE_PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    /** Uebernimmt einen Code von {@link #exportCode}. Gibt false zurueck, wenn der Code kaputt ist. */
    public static boolean importCode(String code, List<Module> modules) {
        if (code == null) return false;
        code = code.trim().replaceAll("\\s", "");
        if (!code.startsWith(CODE_PREFIX)) return false;
        try {
            byte[] raw = java.util.Base64.getUrlDecoder().decode(code.substring(CODE_PREFIX.length()));
            byte[] text;
            try (java.util.zip.GZIPInputStream gz = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(raw))) {
                text = gz.readNBytes(1 << 20);
            }
            Properties p = new Properties();
            p.load(new java.io.StringReader(new String(text, StandardCharsets.UTF_8)));
            if (p.isEmpty()) return false;
            apply(p, modules, false);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static Properties collect(List<Module> modules) {
        Properties p = new Properties();
        for (Module m : modules) {
            if (m.persistEnabled()) p.setProperty(m.name + ".enabled", String.valueOf(m.isEnabled()));
            for (Section s : m.sections()) {
                for (Setting st : s.settings()) {
                    if (st.noSave) continue;
                    String v = null;
                    if (st instanceof BoolSetting b) v = String.valueOf(b.get());
                    else if (st instanceof IntSetting i) v = String.valueOf(i.get());
                    else if (st instanceof ModeSetting md) v = String.valueOf(md.index());
                    else if (st instanceof ColorToggleSetting c) v = String.valueOf(c.enabled());
                    else if (st instanceof HintSetting h) v = h.enabled() + "," + h.weight();
                    else if (st instanceof StringSetting t) v = t.get();
                    else if (st instanceof PickerSetting pk) v = pk.save();
                    else if (st instanceof NameListSetting nl) v = nl.save();
                    if (v != null) p.setProperty(key(m, s, st), v);
                }
            }
        }
        return p;
    }
}
