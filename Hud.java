package dev.obsidian.client.module;

import dev.obsidian.client.ObsidianClient;
import dev.obsidian.client.render.Draw;
import dev.obsidian.client.render.Logo;
import dev.obsidian.client.render.Notifications;
import dev.obsidian.client.render.Theme;
import dev.obsidian.client.render.Ui;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.IntSetting;
import dev.obsidian.client.setting.Section;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2fStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * HUD im Schwarz-Weiss-Stil: Watermark, FPS, Koordinaten, Keystrokes mit CPS,
 * Hotkeys, Inventar-Vorschau und optional die Liste aktiver Module.
 * Alles als halbtransparente schwarze Pillen.
 */
public class Hud extends Module {
    private final BoolSetting watermark = new BoolSetting("Watermark", true);
    private final BoolSetting fps = new BoolSetting("FPS", true);
    private final BoolSetting coords = new BoolSetting("Koordinaten", true);
    private final BoolSetting keystrokes = new BoolSetting("Keystrokes", true);
    private final BoolSetting hotkeys = new BoolSetting("Hotkeys", true);
    private final BoolSetting inventory = new BoolSetting("Inventar", true);
    private final BoolSetting moduleList = new BoolSetting("Aktive Module", false);
    private final IntSetting opacity = new IntSetting("Deckkraft", 70, 20, 100, 5, "%", "%");

    /** Zeitpunkte der Klicks der letzten Sekunde (fuer CPS). */
    private final ArrayDeque<Long> leftClicks = new ArrayDeque<>();
    private final ArrayDeque<Long> rightClicks = new ArrayDeque<>();
    private boolean leftWasDown = false;
    private boolean rightWasDown = false;

    private static final float LABEL = 0.62f;

    public Hud() {
        super("HUD", "FPS, Koordinaten, Keystrokes, Hotkeys und Inventar am Bildschirmrand.", Icon.HUD, true);
        sections.add(new Section("Elemente", watermark, fps, coords, keystrokes, hotkeys, inventory, moduleList)
                .withNote("Watermark oben rechts, FPS oben links, Koordinaten oben in der Mitte, Keystrokes links, "
                        + "Hotkeys rechts, Inventar unten links."));
        sections.add(new Section("Aussehen", opacity));
    }

    @Override
    protected void onDisable(Minecraft mc) {
        Notifications.top = 8;
    }

    private int bg() {
        return Theme.withAlpha(0xFF000000, opacity.get() / 100f);
    }

    @Override
    public void renderOverlay(Minecraft mc, GuiGraphics g, DeltaTracker delta) {
        if (mc.player == null) return;
        int w = g.guiWidth();
        int h = g.guiHeight();
        trackClicks(mc);

        if (fps.get()) {
            String s = mc.getFps() + " FPS";
            pill(g, 4, 4, s);
        }
        if (coords.get()) {
            String s = String.format(Locale.ROOT, "%d  |  %d  |  %d",
                    mc.player.blockPosition().getX(), mc.player.blockPosition().getY(), mc.player.blockPosition().getZ());
            int pw = Ui.width(s) + 12;
            pill(g, (w - pw) / 2f, 4, s);
        }
        float rightY = 4;
        Notifications.top = watermark.get() ? 30 : 8;
        if (watermark.get()) {
            float bw = 74, bh = 20;
            float bx = w - bw - 4;
            Draw.rrect(g, bx, 4, bw, bh, 6f, bg());
            Logo.wordmark(g, bx + 7, 7.5f, 13, Theme.TEXT, Theme.MUTED);
            rightY = 4 + bh + 4;
        }
        if (moduleList.get()) {
            for (Module m : ObsidianClient.MODULES) {
                if (!m.isEnabled() || m == this) continue;
                String s = m.name;
                int pw = Ui.width(s) + 12;
                pill(g, w - pw - 4, rightY, s);
                rightY += 15;
            }
        }
        if (keystrokes.get()) drawKeystrokes(mc, g, 6, h / 2 - 34);
        if (hotkeys.get()) drawHotkeys(g, w - 6, h / 2 - 20);
        if (inventory.get()) drawInventory(mc, g, 6, h - 62);
    }

    /** Text in einer schwarzen Pille, Hoehe 13. */
    private void pill(GuiGraphics g, float x, float y, String s) {
        int pw = Ui.width(s) + 12;
        Draw.rrect(g, x, y, pw, 13, 5f, bg());
        Ui.draw(g, s, Math.round(x + 6), Math.round(y + 3), Theme.TEXT, false);
    }

    /** Kopf einer Box: Icon-Punkt + kleines Grossbuchstaben-Label in einer Pille. Gibt die Breite zurueck. */
    private float header(GuiGraphics g, float x, float y, String label, boolean alignRight) {
        float tw = Logo.smallWidth(label, LABEL);
        float pw = tw + 16;
        float px = alignRight ? x - pw : x;
        Draw.rrect(g, px, y, pw, 11, 5f, bg());
        Draw.outline(g, px + 4.5f, y + 3.5f, 4, 4, 1.2f, Theme.MUTED);
        Logo.small(g, label, px + 11, y + 3.2f, Theme.TEXT, LABEL);
        return pw;
    }

    // ---------------- Keystrokes ----------------

    private void trackClicks(Minecraft mc) {
        long now = System.currentTimeMillis();
        boolean l = mc.options.keyAttack.isDown();
        boolean r = mc.options.keyUse.isDown();
        if (l && !leftWasDown) leftClicks.addLast(now);
        if (r && !rightWasDown) rightClicks.addLast(now);
        leftWasDown = l;
        rightWasDown = r;
        while (!leftClicks.isEmpty() && now - leftClicks.peekFirst() > 1000) leftClicks.removeFirst();
        while (!rightClicks.isEmpty() && now - rightClicks.peekFirst() > 1000) rightClicks.removeFirst();
    }

    private void drawKeystrokes(Minecraft mc, GuiGraphics g, float x, float y) {
        float k = 15, gap = 2;
        key(g, x + k + gap, y, k, k, "W", mc.options.keyUp.isDown());
        float ry = y + k + gap;
        key(g, x, ry, k, k, "A", mc.options.keyLeft.isDown());
        key(g, x + k + gap, ry, k, k, "S", mc.options.keyDown.isDown());
        key(g, x + (k + gap) * 2, ry, k, k, "D", mc.options.keyRight.isDown());
        float my = ry + k + gap;
        float mw = (k * 3 + gap * 2 - gap) / 2f;
        int lc = leftClicks.size(), rc = rightClicks.size();
        key(g, x, my, mw, k, lc > 0 ? lc + " CPS" : "LMB", mc.options.keyAttack.isDown());
        key(g, x + mw + gap, my, mw, k, rc > 0 ? rc + " CPS" : "RMB", mc.options.keyUse.isDown());
        float sy = my + k + gap;
        boolean jump = mc.options.keyJump.isDown();
        float sw = k * 3 + gap * 2;
        Draw.rrect(g, x, sy, sw, 7, 3.5f, jump ? Theme.withAlpha(0xFF8A8A8A, 0.85f) : bg());
        Draw.pill(g, x + sw / 2f - 12, sy + 2.75f, 24, 1.5f, Theme.TEXT);
    }

    private void key(GuiGraphics g, float x, float y, float w, float h, String label, boolean down) {
        int fill = down ? Theme.withAlpha(0xFF8A8A8A, 0.85f) : bg();
        Draw.rrect(g, x, y, w, h, 4f, fill);
        if (down) Draw.outline(g, x, y, w, h, 4f, Theme.withAlpha(0xFFFFFFFF, 0.35f));
        float scale = label.length() > 3 ? 0.72f : 0.85f;
        float tw = Logo.smallWidth(label, scale);
        Logo.small(g, label, x + (w - tw) / 2f, y + (h - 8 * scale) / 2f, Theme.TEXT, scale);
    }

    // ---------------- Hotkeys ----------------

    private void drawHotkeys(GuiGraphics g, float right, float y) {
        List<String[]> rows = new ArrayList<>();
        KeyMapping open = ObsidianClient.openKey();
        if (open != null && !open.isUnbound()) rows.add(new String[] { "ClickGUI", keyName(open) });
        for (Module m : ObsidianClient.MODULES) {
            KeyMapping k = m.key();
            if (k == null || k.isUnbound()) continue;
            rows.add(new String[] { m.name, keyName(k) });
        }
        if (rows.isEmpty()) return;
        header(g, right, y, "HOTKEYS", true);
        float ry = y + 14;
        for (String[] r : rows) {
            String name = r[0].toUpperCase(Locale.ROOT);
            String key = r[1].toUpperCase(Locale.ROOT);
            float sc = 0.68f;
            float nw = Logo.smallWidth(name, sc), kw = Logo.smallWidth(key, sc), sep = Logo.smallWidth("|", sc);
            float pw = nw + kw + sep + 20;
            float px = right - pw;
            Draw.rrect(g, px, ry, pw, 11, 5f, bg());
            Logo.small(g, name, px + 6, ry + 3, Theme.TEXT, sc);
            Logo.small(g, "|", px + 6 + nw + 4, ry + 3, Theme.FAINT, sc);
            Logo.small(g, key, px + 6 + nw + sep + 8, ry + 3, Theme.MUTED, sc);
            ry += 13;
        }
    }

    private static String keyName(KeyMapping k) {
        return Ui.cut(k.getTranslatedKeyMessage().getString(), 80);
    }

    // ---------------- Inventar ----------------

    private void drawInventory(Minecraft mc, GuiGraphics g, float x, float y) {
        header(g, x, y, "INVENTAR", false);
        float cell = 13f, sc = 0.75f;
        float bx = x, by = y + 14;
        float bw = 9 * cell + 6, bh = 3 * cell + 6;
        Draw.rrect(g, bx, by, bw, bh, 6f, bg());
        Matrix3x2fStack pose = g.pose();
        for (int i = 0; i < 27; i++) {
            ItemStack stack = mc.player.getInventory().getItem(9 + i);
            float cx = bx + 3 + (i % 9) * cell;
            float cy = by + 3 + (i / 9) * cell;
            Draw.rrect(g, cx + 0.5f, cy + 0.5f, cell - 1, cell - 1, 2.5f, Theme.withAlpha(0xFFFFFFFF, 0.04f));
            if (stack.isEmpty()) continue;
            pose.pushMatrix();
            pose.translate(cx + 0.5f, cy + 0.5f);
            pose.scale(sc, sc);
            g.renderItem(stack, 0, 0);
            g.renderItemDecorations(mc.font, stack, 0, 0);
            pose.popMatrix();
        }
    }
}
