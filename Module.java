package dev.obsidian.client.module;

import dev.obsidian.client.setting.Section;
import dev.obsidian.client.setting.Setting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/** Ein Addon/Kaestchen im GUI. */
public abstract class Module {
    public final String name;
    public final String description;
    public final Icon icon;
    protected final List<Section> sections = new ArrayList<>();
    private final boolean enabledByDefault;
    private boolean enabled;
    /** Taste zum Umschalten (in Optionen → Steuerung belegbar), kann null sein. */
    private KeyMapping key;

    public enum Icon { EYE, ESP, CHUNK, CAMERA, BLOCK, TAG, RTP, HUD, FRIEND, TRAIL, CIRCLE, ARROW, SUN, CLOUD }

    /** Kategorien in der Seitenleiste des GUI (Reihenfolge = Reihenfolge der Seitenleiste). */
    public enum Category {
        COMBAT("Combat"),
        BASE_FINDING("Base Finding"),
        RENDER("Render"),
        VISUALS("Visuals"),
        WORLD("World"),
        MISC("Misc"),
        CLIENT("Client");

        public final String label;

        Category(String label) {
            this.label = label;
        }
    }

    protected Module(String name, String description, Icon icon, boolean enabledByDefault) {
        this.name = name;
        this.description = description;
        this.icon = icon;
        this.enabledByDefault = enabledByDefault;
        this.enabled = enabledByDefault;
    }

    /** Kategorie in der Seitenleiste. Standard nach Icon, Module koennen das ueberschreiben. */
    public Category category() {
        return switch (icon) {
            case EYE, CHUNK -> Category.BASE_FINDING;
            case ESP, BLOCK, TAG, ARROW -> Category.RENDER;
            case TRAIL, CIRCLE -> Category.VISUALS;
            case SUN, CLOUD -> Category.WORLD;
            case CAMERA, RTP -> Category.MISC;
            case HUD, FRIEND -> Category.CLIENT;
        };
    }

    /** Anzahl sichtbarer Einstellungen (fuer "Kategorie · X Einstellungen"). */
    public int settingCount() {
        int n = 0;
        for (Section s : sections) {
            for (Setting st : s.settings()) if (!st.hidden) n++;
        }
        return n;
    }

    public List<Section> sections() {
        return sections;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean value) {
        if (value == enabled) return;
        enabled = value;
        if (value) onEnable(Minecraft.getInstance());
        else onDisable(Minecraft.getInstance());
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    /** Beim Laden der Einstellungen, ohne onEnable/onDisable auszuloesen. */
    public void loadEnabled(boolean value) {
        enabled = value;
    }

    /** Soll der An/Aus-Zustand gespeichert werden? (Freecam z. B. nicht.) */
    public boolean persistEnabled() {
        return true;
    }

    /** Alle Einstellungen auf Standard (der An/Aus-Zustand bleibt). */
    public void resetSettings() {
        for (Section s : sections) {
            for (Setting st : s.settings()) st.reset();
        }
        onSettingsReset();
    }

    public boolean enabledByDefault() {
        return enabledByDefault;
    }

    public KeyMapping key() {
        return key;
    }

    public void setKey(KeyMapping key) {
        this.key = key;
    }

    /** Kurzer Live-Text fuer die Kachel im GUI (z. B. "3 Spieler"), oder null. */
    public String status() {
        return null;
    }

    protected void onSettingsReset() {}

    protected void onEnable(Minecraft mc) {}

    protected void onDisable(Minecraft mc) {}

    /** Jeder Client-Tick, nur wenn aktiv. */
    public void onTick(Minecraft mc) {}

    /** Jeder Frame beim Welt-Rendern, nur wenn aktiv. */
    public void onFrame(Minecraft mc) {}

    /** Markierungen in der Welt (Boxen, Linien, Schilder) – liegen unter Chat und Panels. Nur wenn aktiv. */
    public void renderWorld(Minecraft mc, GuiGraphics g, DeltaTracker delta) {}

    /** Panels/Listen ueber dem Spiel. Nur wenn aktiv. */
    public void renderOverlay(Minecraft mc, GuiGraphics g, DeltaTracker delta) {}
}
