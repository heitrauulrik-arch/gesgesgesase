package dev.obsidian.client.module;

import dev.obsidian.client.ObsidianClient;
import dev.obsidian.client.render.Draw;
import dev.obsidian.client.render.Theme;
import dev.obsidian.client.render.Ui;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.InfoSetting;
import dev.obsidian.client.setting.IntSetting;
import dev.obsidian.client.setting.Section;
import dev.obsidian.client.setting.Setting;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.DeltaTracker;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Bauen & Abbauen in der Freecam.
 *
 * Die Kamera zielt mit einem langen Strahl (Ziel-Weite) – du kannst also von weit weg
 * auf Blöcke zielen. Ob der Server die Aktion annimmt, entscheidet aber immer der Abstand
 * zu deinem echten Spieler (Attribut block_interaction_range). Diesen Abstand prüft das
 * Modul vorher, damit keine Geisterblöcke entstehen.
 */
public final class FreecamBuild {
    private FreecamBuild() {}

    static final BoolSetting BUILD = new BoolSetting("Bauen & Abbauen", true);
    static final IntSetting AIM = new IntSetting("Ziel-Weite", 64, 8, 256, 8, "Block", "Blöcke");
    static final BoolSetting ONLY_REACH = new BoolSetting("Nur was der Server annimmt", true);
    static final BoolSetting HINT = new BoolSetting("Reichweiten-Anzeige am Fadenkreuz", true);

    private static final int NONE = 0, OK = 1, FAR = 2, FAR_SENT = 3;
    private static volatile int state = NONE;
    private static volatile double lastDist;
    private static volatile double lastReach = 4.5;

    private static boolean broken;          // Mapping-Fehler -> Feature still deaktivieren
    private static boolean rangeBroken;
    private static ClipContext.Block outline;

    // ---------------------------------------------------------------- Einstellungen

    public static void install(Freecam freecam) {
        List<Section> sections = freecam.sections;
        for (int i = 0; i < sections.size(); i++) {
            Section s = sections.get(i);
            boolean changed = false;
            for (Setting st : s.settings()) {
                if (st instanceof BoolSetting && st.name.contains("blockieren")) {
                    st.hidden = true;   // ersetzt durch "Bauen & Abbauen"
                    st.noSave = true;
                    changed = true;
                }
            }
            if (changed) {
                sections.set(i, new Section(s.title(), s.settings(),
                        "Bauen & Abbauen findest du jetzt unten in einem eigenen Abschnitt.", s.wide()));
            }
        }
        Section build = new Section("Bauen & Abbauen",
                BUILD, AIM, ONLY_REACH,
                new InfoSetting("Deine Server-Reichweite", FreecamBuild::reachText, Theme.SKY),
                HINT)
                .withNote("Links abbauen, rechts bauen – gezielt wird von der Kamera aus, so weit wie die Ziel-Weite. "
                        + "Der Server misst aber immer den Abstand zu deinem echten Spieler. Auf deinem eigenen Server "
                        + "kannst du die Reichweite erhöhen: /attribute @s minecraft:block_interaction_range base set 32 "
                        + "– der Client übernimmt den Wert automatisch.");
        int at = Math.min(2, sections.size());
        sections.add(at, build);
    }

    private static String reachText() {
        return String.format(Locale.ROOT, "%.1f Blöcke", lastReach);
    }

    // ---------------------------------------------------------------- Klicks

    /** Ersetzt in Freecam.blockWorldInput die alte Abfrage "Klicks & Abbauen blockieren". */
    public static boolean blockClicks() {
        if (!BUILD.get()) return true;
        try {
            Minecraft mc = Minecraft.getInstance();
            HitResult hit = mc.hitResult;
            boolean miss = hit == null || hit.getType().ordinal() == 0;
            if (miss && mc.screen == null && mc.options != null) {
                // Ins Leere rechtsklicken würde Items an deinem Spieler benutzen (Perle, Essen ...)
                while (mc.options.keyUse.consumeClick()) { }
                while (mc.options.keyPickItem.consumeClick()) { }
                mc.options.keyUse.setDown(false);
            }
        } catch (Throwable ignored) { }
        return false;
    }

    // ---------------------------------------------------------------- Zielen

    /** Wird nach GameRenderer.pick und vor der Tastenverarbeitung aufgerufen. */
    public static void retarget() {
        if (broken) return;
        try {
            Freecam fc = ObsidianClient.freecam();
            Minecraft mc = Minecraft.getInstance();
            if (fc == null || !fc.isActive() || !BUILD.get() || mc == null) { state = NONE; return; }
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            Entity cam = mc.getCameraEntity();
            if (player == null || level == null || cam == null || cam == player) { state = NONE; return; }

            lastReach = reach(player);

            HitResult current = mc.hitResult;
            if (current != null && current.getType().ordinal() == 2) { state = NONE; return; } // Entity behalten

            double ex = cam.getX(), ey = cam.getY() + cam.getEyeHeight(), ez = cam.getZ();
            float pitch = cam.getXRot() * 0.017453292F;
            float yaw = -cam.getYRot() * 0.017453292F;
            double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
            double dx = sy * cp, dy = -sp, dz = cy * cp;
            double len = AIM.get();

            Vec3 from = new Vec3(ex, ey, ez);
            Vec3 to = new Vec3(ex + dx * len, ey + dy * len, ez + dz * len);
            BlockHitResult hit = level.clip(new ClipContext(from, to, outlineMode(), ClipContext.Fluid.NONE, cam));
            if (hit == null || hit.getType().ordinal() != 1) {
                mc.hitResult = hit;
                state = NONE;
                return;
            }

            BlockPos pos = hit.getBlockPos();
            Vec3 eye = player.getEyePosition();
            double dist = boxDistance(eye, pos.getX(), pos.getY(), pos.getZ());
            lastDist = dist;

            if (dist <= lastReach) {
                mc.hitResult = hit;
                state = OK;
            } else if (ONLY_REACH.get()) {
                // Nullstrahl -> sauberes "Miss", damit nichts gesendet wird
                mc.hitResult = level.clip(new ClipContext(to, to, outlineMode(), ClipContext.Fluid.NONE, cam));
                state = FAR;
            } else {
                mc.hitResult = hit;
                state = FAR_SENT;
            }
        } catch (Throwable t) {
            broken = true;
            state = NONE;
            System.err.println("[Obsidian] Freecam-Bauen deaktiviert: " + t);
        }
    }

    private static ClipContext.Block outlineMode() {
        if (outline == null) {
            ClipContext.Block pick = ClipContext.Block.OUTLINE;
            try {
                Object[] all = ClipContext.Block.class.getEnumConstants();
                if (all != null && all.length > 1) pick = (ClipContext.Block) all[1]; // OUTLINE
            } catch (Throwable ignored) { }
            outline = pick;
        }
        return outline;
    }

    private static double reach(LocalPlayer player) {
        if (!rangeBroken) {
            try {
                double r = player.blockInteractionRange();
                if (r > 0 && r < 1024) return r;
            } catch (Throwable t) {
                rangeBroken = true;
            }
        }
        return 4.5;
    }

    private static double boxDistance(Vec3 p, int bx, int by, int bz) {
        double x = clamp(p.x, bx, bx + 1) - p.x;
        double y = clamp(p.y, by, by + 1) - p.y;
        double z = clamp(p.z, bz, bz + 1) - p.z;
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ---------------------------------------------------------------- Anzeige

    public static void renderOverlay(Minecraft mc, GuiGraphics g, DeltaTracker delta) {
        try {
            int s = state;
            if (!HINT.get() || s == NONE || broken) return;
            Freecam fc = ObsidianClient.freecam();
            if (fc == null || !fc.isActive() || mc.screen != null) return;

            String text;
            int color;
            if (s == OK) {
                text = String.format(Locale.ROOT, "%.1f / %.1f", lastDist, lastReach);
                color = Theme.GOOD;
            } else if (s == FAR) {
                text = String.format(Locale.ROOT, "Zu weit  %.1f / %.1f", lastDist, lastReach);
                color = Theme.BAD;
            } else {
                text = String.format(Locale.ROOT, "Riskant  %.1f / %.1f", lastDist, lastReach);
                color = Theme.WARN;
            }
            int w = Ui.width(text) + 20;
            int h = 14;
            int x = (g.guiWidth() - w) / 2;
            int y = g.guiHeight() / 2 + 12;
            Draw.card(g, (float) x, (float) y, (float) w, (float) h, 7f,
                    Theme.withAlpha(0xFF0E0E14, 0.82f), Theme.withAlpha(color, 0.55f));
            Draw.circle(g, x + 8f, y + 7f, 2.5f, color);
            Ui.draw(g, text, x + 14, y + 3, Theme.withAlpha(0xFFFFFFFF, 0.92f), false);
        } catch (Throwable ignored) { }
    }

}
