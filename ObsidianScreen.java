package dev.obsidian.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.obsidian.client.Config;
import dev.obsidian.client.ObsidianClient;
import dev.obsidian.client.module.Module;
import dev.obsidian.client.module.PlayerMemory;
import dev.obsidian.client.render.Draw;
import dev.obsidian.client.render.Logo;
import dev.obsidian.client.render.Ui;
import dev.obsidian.client.render.Theme;
import dev.obsidian.client.setting.ActionSetting;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.ColorToggleSetting;
import dev.obsidian.client.setting.HintSetting;
import dev.obsidian.client.setting.InfoSetting;
import dev.obsidian.client.setting.IntSetting;
import dev.obsidian.client.setting.ModeSetting;
import dev.obsidian.client.setting.NameListSetting;
import dev.obsidian.client.setting.PickerSetting;
import dev.obsidian.client.setting.Section;
import dev.obsidian.client.setting.Setting;
import dev.obsidian.client.setting.StringSetting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Das Obsidian-GUI im Schwarz-Weiss-Glas-Stil: grosses Fenster in der Mitte, links eine Seitenleiste
 * mit Suche und Kategorien, rechts die Module als Karten in zwei Spalten. Klick auf eine Karte (oder das +)
 * oeffnet die Einstellungen, der Schalter bzw. Rechtsklick schaltet das Modul direkt an/aus.
 * Alles weich gerundet und kantengeglaettet; Schalter, Regler, Hover und Seitenwechsel sind animiert.
 */
public class ObsidianScreen extends Screen {
    // ---------------- Masse ----------------
    private static final int SIDE_W = 118;
    private static final int HEAD_H = 40;
    private static final int PAD = 12;
    private static final int GAP = 6;
    private static final int CARD_H = 30;
    private static final int NAV_H = 16;
    private static final int KEYCARD_H = 30;

    private static final int ROW_H = 16;
    private static final int SLIDER_ROW_H = 27;
    private static final int MODE_ROW_H = 32;
    /** Auswahlliste (alle Bloecke/Items/Entities): Kopfzeile + Suchfeld + so viele Zeilen. */
    private static final int PICK_ROWS = 9;
    private static final int PICK_H = ROW_H + 18 + PICK_ROWS * ROW_H + 18;

    private static final float R_WIN = 12f;
    private static final float R_CARD = 7f;
    private static final float R_SMALL = 5f;

    private static final float TOGGLE_W = 20f, TOGGLE_H = 11f;

    /** Klickflaeche. slider != null: Schieberegler zwischen sx und sx+sw. */
    private record Hit(int x, int y, int w, int h, Runnable action, Runnable rightAction, boolean clipped,
                       IntSetting slider, float sx, float sw) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** Schluessel fuer Animationswerte: Objekt + Art. */
    private record Key(Object o, int kind) {}

    private static final int K_ON = 0, K_HOVER = 1, K_SLIDE = 2, K_DRAG = 3, K_PAGE = 4, K_PLUS = 5;
    private static final Object BACK = new Object();
    private static final Object PANEL = new Object();
    private static final Object RESET = new Object();
    private static final Object SCROLL = new Object();
    private static final Object SEARCH = new Object();
    private static final Object CLEAR = new Object();
    private static final Object NAV_BAR = new Object();
    private static final Object BIND = new Object();
    private static final Object FRIENDS_NAV = new Object();

    /** Seiten der Seitenleiste ausser den Kategorien. */
    private enum Page { CONFIGS }

    private final List<Hit> hits = new ArrayList<>();

    private record PickArea(int x, int y, int w, int h, PickerSetting p) {}
    private final List<PickArea> pickAreas = new ArrayList<>();
    private final Map<Key, Float> anims = new HashMap<>();

    /** Zuletzt offene Kategorie – beim naechsten Oeffnen wieder dort. */
    private static Module.Category lastCategory = null;
    private Module.Category category;
    private Page page = null;
    private Module detail = null;
    /** Suchfeld der Seitenleiste. */
    private final StringSetting search = new StringSetting("Suche", "", 24, "MODULE SUCHEN").allowAnyLetter().allowSpaces();

    private double scroll = 0;
    private double scrollTarget = 0;
    private int maxScroll = 0;
    private int clipTop = 0, clipBottom = 0;
    private boolean clipping = false;
    /** Gerade gezogener Schieberegler. */
    private IntSetting dragging = null;
    /** Textfeld, in das gerade getippt wird. */
    private StringSetting editing = null;
    /** Welches Feld vor dem aktuellen Klick aktiv war (Klick aufs aktive Feld = fertig). */
    private StringSetting editingBeforeClick = null;
    private float dragX = 0, dragW = 1;
    private long resetArmedUntil = 0;
    private long resetAllArmedUntil = 0;
    /** "Alle entfernen" einer Namensliste: erst nach zweitem Klick. */
    private NameListSetting clearArmedFor = null;
    private long clearArmedUntil = 0;
    /** Modul, dessen Taste gerade neu belegt wird (naechster Tastendruck). */
    private Module binding = null;
    /** Lage des Tastenknopfs (fuer Klicks waehrend des Belegens). */
    private int bindX, bindY, bindW, bindH;
    private String configMessage = null;
    private long configMessageUntil = 0;

    private long lastNanos = 0;
    private float dt = 0f;
    private float openT = 0f;
    private float pageT = 1f;

    public ObsidianScreen() {
        super(Component.literal("Obsidian Client"));
        category = lastCategory != null ? lastCategory : firstFilledCategory();
    }

    private static Module.Category firstFilledCategory() {
        for (Module.Category c : Module.Category.values()) {
            for (Module m : ObsidianClient.MODULES) if (m.category() == c) return c;
        }
        return Module.Category.values()[0];
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (binding != null) {
            binding = null;
        } else if (editing != null) {
            editing = null;
        } else if (detail != null) {
            openPage(null);
        } else if (!search.get().isEmpty()) {
            search.set("");
            resetScroll();
        } else {
            super.onClose();
        }
    }

    @Override
    public void removed() {
        lastCategory = category;
        ObsidianClient.saveConfig();
        super.removed();
    }

    private void resetScroll() {
        scroll = 0;
        scrollTarget = 0;
        pageT = 0f;
    }

    private void openPage(Module m) {
        detail = m;
        resetScroll();
        dragging = null;
        editing = null;
        binding = null;
        resetArmedUntil = 0;
    }

    private void openCategory(Module.Category c) {
        category = c;
        page = null;
        search.set("");
        openPage(null);
    }

    private void openOther(Page p) {
        page = p;
        search.set("");
        openPage(null);
    }

    // ---------------- Animation ----------------

    private void tickTime() {
        long now = System.nanoTime();
        dt = lastNanos == 0 ? 0f : Math.min(0.1f, (now - lastNanos) / 1_000_000_000f);
        lastNanos = now;
        openT = Math.min(1f, openT + dt / 0.18f);
        pageT = Math.min(1f, pageT + dt / 0.2f);
        scroll += (scrollTarget - scroll) * Math.min(1f, dt * 18f);
        if (Math.abs(scrollTarget - scroll) < 0.25) scroll = scrollTarget;
    }

    /** Laeuft linear mit "speed" pro Sekunde auf das Ziel zu; beim ersten Mal sofort am Ziel. */
    private float approach(Object o, int kind, float target, float speed) {
        Key k = new Key(o, kind);
        Float cur = anims.get(k);
        float c = cur == null ? target : cur;
        float step = dt * speed;
        c += Math.max(-step, Math.min(step, target - c));
        anims.put(k, c);
        return c;
    }

    /** Weiches Nachziehen (exponentiell), z. B. fuer Positionen. */
    private float smooth(Object o, int kind, float target, float rate) {
        Key k = new Key(o, kind);
        Float cur = anims.get(k);
        float c = cur == null ? target : cur;
        c += (target - c) * Math.min(1f, dt * rate);
        if (Math.abs(target - c) < 0.01f) c = target;
        anims.put(k, c);
        return c;
    }

    private static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    private static float easeOut(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    private float onAnim(Object o, boolean on) {
        return ease(approach(o, K_ON, on ? 1f : 0f, 11f));
    }

    private float hoverAnim(Object o, boolean hover) {
        return ease(approach(o, K_HOVER, hover ? 1f : 0f, 16f));
    }

    private static boolean inside(int mx, int my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ---------------- Rahmen ----------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        // Vanilla-Hintergrund (in der Welt: Unschaerfe laut "Menü-Hintergrundunschärfe"), darueber abdunkeln
        super.renderBackground(g, mouseX, mouseY, delta);
        float e = easeOut(openT);
        g.fill(0, 0, width, height, Theme.mulAlpha(Theme.OVERLAY, e));
    }

    private void addHit(int x, int y, int w, int h, Runnable action) {
        addHit(x, y, w, h, action, null);
    }

    private void addHit(int x, int y, int w, int h, Runnable action, Runnable right) {
        if (clipping && (y + h < clipTop || y > clipBottom)) return;
        hits.add(new Hit(x, y, w, h, action, right, clipping, null, 0, 0));
    }

    private void addSlider(int x, int y, int w, int h, IntSetting s, float sx, float sw) {
        if (clipping && (y + h < clipTop || y > clipBottom)) return;
        hits.add(new Hit(x, y, w, h, null, null, clipping, s, sx, sw));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        tickTime();
        super.render(g, mouseX, mouseY, delta);
        hits.clear();
        pickAreas.clear();

        if (dragging != null) dragging.setFraction((mouseX - dragX) / dragW);

        int pw = Math.max(Math.min(400, width - 12), Math.min(Math.round(width * 0.66f), Math.min(620, width - 16)));
        int ph = Math.max(Math.min(240, height - 12), Math.min(Math.round(pw * 0.64f), height - 16));
        int px = (width - pw) / 2;
        int py = (height - ph) / 2;

        // Oeffnen: leicht reinzoomen
        float e = easeOut(openT);
        float k = 0.96f + 0.04f * e;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        float cx = px + pw / 2f, cy = py + ph / 2f;
        pose.translate(cx, cy);
        pose.scale(k, k);
        pose.translate(-cx, -cy - (1f - e) * 5f);

        // Fenster: schwarzes Glas, feiner Rand, Glanzlinie oben
        Draw.shadow(g, px, py + 4, pw, ph, R_WIN, 22f, 0xFF000000, 0.75f);
        Draw.card(g, px, py, pw, ph, R_WIN, Theme.PANEL, Theme.withAlpha(0xFFFFFFFF, 0.09f));
        Draw.accentLine(g, px + R_WIN, py + 0.5f, pw - R_WIN * 2, Theme.withAlpha(0xFFFFFFFF, 0.05f), Theme.withAlpha(0xFFFFFFFF, 0.38f));
        // Seitenleiste etwas heller, Trennlinie
        g.fill(px + SIDE_W, py + 10, px + SIDE_W + 1, py + ph - 10, Theme.withAlpha(0xFFFFFFFF, 0.06f));

        drawSidebar(g, px, py, ph, mouseX, mouseY);

        int ax = px + SIDE_W + 1;
        int aw = pw - SIDE_W - 1;
        // Wasserzeichen: grosser Splitter hinten im Inhaltsbereich
        float wm = Math.min(aw * 0.5f, ph * 0.62f);
        Logo.shard(g, ax + aw / 2f, py + HEAD_H + (ph - HEAD_H - wm) / 2f, wm, Theme.withAlpha(0xFFFFFFFF, 0.035f));

        drawContentHeader(g, ax + PAD, py + 10, aw - PAD * 2, mouseX, mouseY);

        int inner = aw - PAD * 2;
        int top = py + HEAD_H + 6;
        int visible = py + ph - PAD - top;
        int contentH = contentHeight(inner);
        maxScroll = Math.max(0, contentH - visible);
        scrollTarget = Math.max(0, Math.min(scrollTarget, maxScroll));
        scroll = Math.max(0, Math.min(scroll, maxScroll));

        clipTop = top - 2;
        clipBottom = top + visible + 2;
        clipping = true;
        g.enableScissor(ax, clipTop, px + pw - 2, Math.min(py + ph - 4, clipBottom));
        float pe = easeOut(pageT);
        int slideY = Math.round((1f - pe) * 8f);
        int bodyY = top - (int) Math.round(scroll) + slideY;
        drawBody(g, ax + PAD, bodyY, inner, top, visible, mouseX, mouseY, pe);
        g.disableScissor();
        clipping = false;

        if (maxScroll > 0) {
            int barH = Math.max(18, visible * visible / Math.max(1, contentH));
            int barY = top + (int) ((visible - barH) * (scroll / maxScroll));
            float hb = hoverAnim(SCROLL, inside(mouseX, mouseY, px + pw - 10, top, 10, visible));
            Draw.pill(g, px + pw - 6f, barY, 2.5f, barH, Theme.withAlpha(0xFFFFFFFF, 0.18f + 0.3f * hb));
        }
        pose.popMatrix();
    }

    // ---------------- Seitenleiste ----------------

    private void drawSidebar(GuiGraphics g, int px, int py, int ph, int mx, int my) {
        int x = px + 12;
        int w = SIDE_W - 22;
        Logo.wordmark(g, x + 2, py + 13, 16, Theme.TEXT, Theme.MUTED);

        // Suchfeld als Pille
        int sy = py + 38;
        boolean active = editing == search;
        float hS = hoverAnim(SEARCH, inside(mx, my, x, sy, w, 16));
        float aS = approach(SEARCH, K_ON, active ? 1f : 0f, 12f);
        Draw.card(g, x, sy, w, 16, 8f, Theme.lerp(Theme.withAlpha(0xFFFFFFFF, 0.05f), Theme.withAlpha(0xFFFFFFFF, 0.09f), hS),
                Theme.lerp(Theme.withAlpha(0xFFFFFFFF, 0.06f), Theme.withAlpha(0xFFFFFFFF, 0.45f), aS));
        iconSearch(g, x + 9, sy + 8, Theme.MUTED);
        String q = search.get();
        if (q.isEmpty() && !active) {
            Logo.small(g, search.placeholder, x + 17, sy + 5.2f, Theme.FAINT, 0.66f);
        } else {
            String shown = q;
            int maxW = w - 30;
            while (Ui.width(shown) * 0.8f > maxW && shown.length() > 1) shown = shown.substring(1);
            Logo.small(g, shown, x + 17, sy + 4.6f, Theme.TEXT, 0.8f);
            if (active && (System.currentTimeMillis() / 500) % 2 == 0) {
                float cxp = x + 17 + Ui.width(shown) * 0.8f + 1;
                g.fill(Math.round(cxp), sy + 4, Math.round(cxp) + 1, sy + 12, Theme.TEXT);
            }
        }
        addHit(x, sy, w - (q.isEmpty() ? 0 : 14), 16, () -> editing = editingBeforeClick == search ? null : search);
        if (!q.isEmpty()) {
            float hC = hoverAnim(CLEAR, inside(mx, my, x + w - 14, sy, 14, 16));
            int c = Theme.lerp(Theme.MUTED, Theme.TEXT, hC);
            float ccx = x + w - 8, ccy = sy + 8;
            Draw.stroke(g, ccx - 2.5f, ccy - 2.5f, ccx + 2.5f, ccy + 2.5f, 1f, c);
            Draw.stroke(g, ccx - 2.5f, ccy + 2.5f, ccx + 2.5f, ccy - 2.5f, 1f, c);
            addHit(x + w - 14, sy, 14, 16, () -> {
                search.set("");
                resetScroll();
            });
        }

        // Kategorien
        int ny = sy + 26;
        Logo.small(g, "FEATURES", x + 2, ny, Theme.FAINT, 0.6f);
        ny += 9;
        boolean searching = !q.isEmpty();
        float barTarget = -1;
        for (Module.Category c : Module.Category.values()) {
            boolean sel = !searching && page == null && category == c && detail != ObsidianClient.friends();
            if (sel) barTarget = ny;
            navRow(g, c, catLabel(c), x, ny, w, sel, activeIn(c), mx, my, () -> openCategory(c));
            ny += NAV_H;
        }
        ny += 5;
        Logo.small(g, "ANDERES", x + 2, ny, Theme.FAINT, 0.6f);
        ny += 9;
        dev.obsidian.client.module.Friends friends = ObsidianClient.friends();
        boolean selFr = !searching && detail == friends;
        if (selFr) barTarget = ny;
        navRow(g, FRIENDS_NAV, "FREUNDE", x, ny, w, selFr, friends.list.size(), mx, my, () -> {
            openCategory(friends.category());
            openPage(friends);
        });
        ny += NAV_H;
        boolean selCfg = !searching && page == Page.CONFIGS && detail == null;
        if (selCfg) barTarget = ny;
        navRow(g, Page.CONFIGS, "CONFIGS", x, ny, w, selCfg, 0, mx, my, () -> openOther(Page.CONFIGS));

        // Leuchtender weisser Balken links, gleitet zur aktiven Zeile
        if (barTarget >= 0) {
            float by = smooth(NAV_BAR, K_SLIDE, barTarget, 22f);
            Draw.shadow(g, px + 5, by + 3, 2.5f, NAV_H - 6, 1.25f, 5f, 0xFFFFFFFF, 0.35f);
            Draw.pill(g, px + 5, by + 3, 2.5f, NAV_H - 6, Theme.TEXT);
        }

        // Unten: Anzahl aktiver Module
        int on = 0;
        for (Module m : ObsidianClient.MODULES) if (m.isEnabled()) on++;
        float fy = py + ph - 16;
        if (fy < ny + NAV_H + 4) return; // sehr kleines Fenster: kein Platz fuer die Fusszeile
        Draw.shadow(g, x + 3, fy + 1, 2, 7, 1f, 4f, 0xFFFFFFFF, 0.3f);
        Draw.stroke(g, x + 5, fy, x + 3, fy + 8, 1.6f, Theme.TEXT);
        Logo.small(g, on + (on == 1 ? " Modul an" : " Module an"), x + 9, fy + 1.4f, Theme.MUTED, 0.68f);
    }

    private static String catLabel(Module.Category c) {
        return c.label.toUpperCase(Locale.ROOT);
    }

    private static int activeIn(Module.Category c) {
        int n = 0;
        for (Module m : ObsidianClient.MODULES) if (m.category() == c && m.isEnabled()) n++;
        return n;
    }

    /** Eine Zeile der Seitenleiste: Icon, Label, optional Zahl aktiver Module. */
    private void navRow(GuiGraphics g, Object key, String label, int x, int y, int w, boolean sel, int badge,
                        int mx, int my, Runnable action) {
        float hT = hoverAnim(key, inside(mx, my, x, y, w, NAV_H));
        float sT = approach(key, K_ON, sel ? 1f : 0f, 9f);
        float bgA = 0.035f * hT + 0.07f * ease(sT);
        if (bgA > 0.002f) Draw.rrect(g, x, y + 1, w, NAV_H - 2, 5f, Theme.withAlpha(0xFFFFFFFF, bgA));
        int col = Theme.lerp(Theme.lerp(Theme.MUTED, Theme.TEXT, hT * 0.6f), Theme.TEXT, sT);
        float shift = 1.5f * ease(sT);
        drawNavIcon(g, key, x + 9 + shift, y + NAV_H / 2f, col);
        Logo.small(g, label, x + 20 + shift, y + 5.3f, col, 0.68f);
        if (badge > 0) {
            String b = String.valueOf(badge);
            float bw = Math.max(9, Logo.smallWidth(b, 0.6f) + 5);
            Draw.pill(g, x + w - bw - 3, y + 3.5f, bw, 9, Theme.withAlpha(0xFFFFFFFF, 0.12f));
            Logo.small(g, b, x + w - bw - 3 + (bw - Logo.smallWidth(b, 0.6f)) / 2f, y + 5.8f, Theme.TEXT, 0.6f);
        }
        addHit(x, y, w, NAV_H, action);
    }

    // ---------------- Icons (Linien, ~8 px) ----------------

    private void drawNavIcon(GuiGraphics g, Object key, float cx, float cy, int c) {
        if (key instanceof Module.Category cat) {
            switch (cat) {
                case COMBAT -> iconSword(g, cx, cy, c);
                case BASE_FINDING -> iconPin(g, cx, cy, c);
                case RENDER -> iconEye(g, cx, cy, c);
                case VISUALS -> iconSparkle(g, cx, cy, c);
                case WORLD -> iconGlobe(g, cx, cy, c);
                case MISC -> iconDots(g, cx, cy, c);
                case CLIENT -> iconGear(g, cx, cy, c);
            }
        } else if (key == Page.CONFIGS) {
            iconFolder(g, cx, cy, c);
        } else if (key == FRIENDS_NAV) {
            iconUsers(g, cx, cy, c);
        }
    }

    private static void iconSearch(GuiGraphics g, float cx, float cy, int c) {
        Draw.outline(g, cx - 3.5f, cy - 3.5f, 6, 6, 3f, c);
        Draw.stroke(g, cx + 1.8f, cy + 1.8f, cx + 3.8f, cy + 3.8f, 1f, c);
    }

    private static void iconSword(GuiGraphics g, float cx, float cy, int c) {
        Draw.stroke(g, cx - 3.5f, cy + 3.5f, cx + 3.5f, cy - 3.5f, 1f, c);
        Draw.stroke(g, cx - 3.8f, cy + 0.8f, cx - 0.8f, cy + 3.8f, 1f, c);
        Draw.stroke(g, cx - 4f, cy + 4f, cx - 2.6f, cy + 2.6f, 1.4f, c);
    }

    private static void iconPin(GuiGraphics g, float cx, float cy, int c) {
        Draw.outline(g, cx - 3.2f, cy - 4.2f, 6.4f, 6.4f, 3.2f, c);
        Draw.circle(g, cx, cy - 1f, 1.8f, c);
        Draw.stroke(g, cx - 2.2f, cy + 1f, cx, cy + 4.2f, 1f, c);
        Draw.stroke(g, cx + 2.2f, cy + 1f, cx, cy + 4.2f, 1f, c);
    }

    private static void iconEye(GuiGraphics g, float cx, float cy, int c) {
        Draw.outline(g, cx - 4.5f, cy - 2.6f, 9, 5.2f, 2.6f, c);
        Draw.circle(g, cx, cy, 2.6f, c);
    }

    private static void iconSparkle(GuiGraphics g, float cx, float cy, int c) {
        Draw.stroke(g, cx - 1, cy - 4, cx - 1, cy + 3, 1f, c);
        Draw.stroke(g, cx - 4.5f, cy - 0.5f, cx + 2.5f, cy - 0.5f, 1f, c);
        Draw.stroke(g, cx - 2.6f, cy - 2.4f, cx + 0.6f, cy + 1.4f, 0.8f, c);
        Draw.stroke(g, cx - 2.6f, cy + 1.4f, cx + 0.6f, cy - 2.4f, 0.8f, c);
        Draw.circle(g, cx + 3.2f, cy + 3f, 1.6f, c);
    }

    private static void iconGlobe(GuiGraphics g, float cx, float cy, int c) {
        Draw.outline(g, cx - 4, cy - 4, 8, 8, 4f, c);
        Draw.outline(g, cx - 1.6f, cy - 4, 3.2f, 8, 1.6f, c);
        Draw.stroke(g, cx - 4, cy, cx + 4, cy, 0.9f, c);
    }

    private static void iconDots(GuiGraphics g, float cx, float cy, int c) {
        Draw.circle(g, cx - 3, cy, 1.7f, c);
        Draw.circle(g, cx, cy, 1.7f, c);
        Draw.circle(g, cx + 3, cy, 1.7f, c);
    }

    private static void iconGear(GuiGraphics g, float cx, float cy, int c) {
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 3 * i;
            float ox = (float) Math.cos(a), oy = (float) Math.sin(a);
            Draw.stroke(g, cx + ox * 2.8f, cy + oy * 2.8f, cx + ox * 4.3f, cy + oy * 4.3f, 1.4f, c);
        }
        Draw.outline(g, cx - 3, cy - 3, 6, 6, 3f, c);
        Draw.circle(g, cx, cy, 1.6f, c);
    }

    private static void iconFolder(GuiGraphics g, float cx, float cy, int c) {
        Draw.outline(g, cx - 4.5f, cy - 2.5f, 9, 6.5f, 1.5f, c);
        Draw.stroke(g, cx - 4f, cy - 3.5f, cx - 1f, cy - 3.5f, 1f, c);
        Draw.stroke(g, cx - 1f, cy - 3.5f, cx, cy - 2.5f, 1f, c);
    }

    private static void iconUsers(GuiGraphics g, float cx, float cy, int c) {
        Draw.outline(g, cx - 3.6f, cy - 4f, 4.4f, 4.4f, 2.2f, c);
        Draw.outline(g, cx - 5f, cy + 1f, 7.2f, 4.4f, 2.2f, c);
        Draw.stroke(g, cx + 2.2f, cy - 3.6f, cx + 3.2f, cy - 0.6f, 0.9f, c);
        Draw.stroke(g, cx + 3.4f, cy + 1.4f, cx + 4.6f, cy + 4.6f, 0.9f, c);
    }

    private static void iconPlus(GuiGraphics g, float cx, float cy, int c) {
        Draw.stroke(g, cx - 2.5f, cy, cx + 2.5f, cy, 1f, c);
        Draw.stroke(g, cx, cy - 2.5f, cx, cy + 2.5f, 1f, c);
    }

    // ---------------- Kopfzeile des Inhalts ----------------

    /** Schraeger Strich + dunkles Kaestchen (mit Icon oder Zurueck-Pfeil). Gibt die Breite zurueck. */
    private int titleBadge(GuiGraphics g, int x, int y, Object iconKey, boolean back, int mx, int my) {
        Draw.stroke(g, x + 3.5f, y + 2, x + 0.5f, y + 18, 1.8f, Theme.TEXT);
        int bx = x + 6;
        float hB = back ? hoverAnim(BACK, inside(mx, my, bx, y, 22, 20)) : 0f;
        Draw.card(g, bx, y, 22, 20, 5f, Theme.lerp(Theme.withAlpha(0xFFFFFFFF, 0.08f), Theme.withAlpha(0xFFFFFFFF, 0.16f), hB),
                Theme.withAlpha(0xFFFFFFFF, 0.08f + 0.12f * hB));
        if (back) {
            float ox = -hB * 0.8f;
            Draw.stroke(g, bx + 13 + ox, y + 6, bx + 9 + ox, y + 10, 1.1f, Theme.TEXT);
            Draw.stroke(g, bx + 9 + ox, y + 10, bx + 13 + ox, y + 14, 1.1f, Theme.TEXT);
            addHit(x, y, 28, 20, () -> openPage(null));
        } else {
            drawNavIcon(g, iconKey, bx + 11, y + 10, Theme.TEXT);
            if (iconKey == SEARCH) iconSearch(g, bx + 11, y + 10, Theme.TEXT);
        }
        return 34;
    }

    private void drawContentHeader(GuiGraphics g, int x, int y, int w, int mx, int my) {
        String title, sub;
        Object icon;
        boolean back = detail != null;
        int right = x + w;
        if (detail != null) {
            Module m = detail;
            title = m.name;
            int n = m.settingCount();
            sub = m.category().label + "  ·  " + n + (n == 1 ? " Einstellung" : " Einstellungen");
            icon = m.category();
            // Rechts: An/Aus + Schalter, Zuruecksetzen
            float bw = 26f, bh = 14f;
            float tx = right - bw, ty = y + 3;
            float onT = onAnim(m, m.isEnabled());
            Draw.toggle(g, tx, ty, bw, bh, onT);
            addHit((int) tx - 3, (int) ty - 3, (int) bw + 6, (int) bh + 6, () -> toggleModule(m));
            String st = m.isEnabled() ? "An" : "Aus";
            Ui.draw(g, st, (int) tx - 6 - Ui.width(st), y + 6, Theme.lerp(Theme.FAINT, Theme.TEXT, onT), false);

            boolean armed = System.currentTimeMillis() < resetArmedUntil;
            String rl = armed ? "WIRKLICH?" : "ZURÜCKSETZEN";
            float rlw = Logo.smallWidth(rl, 0.62f);
            int rw = Math.round(rlw) + 14;
            int rx = (int) tx - 14 - Ui.width(st) - rw;
            float hr = hoverAnim(RESET, inside(mx, my, rx, y + 3, rw, 14));
            int rc = armed ? Theme.BAD : Theme.MUTED;
            Draw.card(g, rx, y + 3, rw, 14, 7f, Theme.withAlpha(0xFFFFFFFF, 0.04f + 0.05f * hr),
                    Theme.lerp(Theme.withAlpha(0xFFFFFFFF, 0.08f), rc, armed ? 0.8f : hr * 0.5f));
            Logo.small(g, rl, rx + 7, y + 7.6f, Theme.lerp(rc, Theme.TEXT, hr * 0.5f), 0.62f);
            addHit(rx, y + 3, rw, 14, () -> {
                if (System.currentTimeMillis() < resetArmedUntil) {
                    m.resetSettings();
                    resetArmedUntil = 0;
                } else {
                    resetArmedUntil = System.currentTimeMillis() + 3000;
                }
            });
            right = rx - 6;
        } else if (!search.get().isEmpty()) {
            List<Module> found = searchResults();
            title = "Suche";
            sub = found.size() + (found.size() == 1 ? " Treffer" : " Treffer") + " für \"" + search.get() + "\"";
            icon = SEARCH;
        } else if (page == Page.CONFIGS) {
            title = "Configs";
            sub = "Speichern, teilen, laden oder zurücksetzen";
            icon = Page.CONFIGS;
        } else {
            List<Module> list = modulesIn(category);
            int on = 0;
            for (Module m : list) if (m.isEnabled()) on++;
            title = category.label;
            sub = list.size() + (list.size() == 1 ? " Modul" : " Module") + "  ·  " + on + " an";
            icon = category;
            String hint = "RECHTSKLICK: AN/AUS";
            Logo.small(g, hint, right - Logo.smallWidth(hint, 0.58f), y + 7, Theme.FAINT, 0.58f);
            right -= Math.round(Logo.smallWidth(hint, 0.58f)) + 8;
        }
        int tb = titleBadge(g, x, y, icon, back, mx, my);
        int textW = Math.max(40, right - (x + tb) - 4);
        Ui.draw(g, fit(title, textW), x + tb, y + 1, Theme.TEXT, false);
        Logo.small(g, fit(sub, (int) (textW / 0.68f)), x + tb, y + 12, Theme.MUTED, 0.68f);
        if (detail != null) {
            Draw.hairline(g, x, y + 26, w, Theme.withAlpha(0xFFFFFFFF, 0.1f));
        }
    }

    // ---------------- Inhalt ----------------

    private static List<Module> modulesIn(Module.Category c) {
        List<Module> out = new ArrayList<>();
        for (Module m : ObsidianClient.MODULES) if (m.category() == c) out.add(m);
        return out;
    }

    private List<Module> searchResults() {
        String q = search.get().trim().toLowerCase(Locale.ROOT);
        List<Module> out = new ArrayList<>();
        if (q.isEmpty()) return out;
        for (Module m : ObsidianClient.MODULES) {
            if (m.name.toLowerCase(Locale.ROOT).contains(q) || m.description.toLowerCase(Locale.ROOT).contains(q)
                    || m.category().label.toLowerCase(Locale.ROOT).contains(q)) out.add(m);
        }
        return out;
    }

    /** Module der aktuellen Uebersicht (Kategorie oder Suche). */
    private List<Module> listed() {
        return search.get().isEmpty() ? modulesIn(category) : searchResults();
    }

    private int contentHeight(int inner) {
        if (detail != null) return detailHeight(inner);
        if (page == Page.CONFIGS && search.get().isEmpty()) return configsHeight();
        int n = listed().size();
        if (n == 0) return 60;
        int rows = (n + 1) / 2;
        return rows * CARD_H + (rows - 1) * GAP + 4;
    }

    private void drawBody(GuiGraphics g, int x, int y, int w, int top, int visible, int mx, int my, float pe) {
        if (detail != null) {
            drawDetail(g, x, y, w, mx, my);
            return;
        }
        if (page == Page.CONFIGS && search.get().isEmpty()) {
            drawConfigs(g, x, y, w, mx, my);
            return;
        }
        List<Module> list = listed();
        if (list.isEmpty()) {
            float cy = top + visible / 2f - 12;
            if (!search.get().isEmpty()) {
                iconSearch(g, x + w / 2f, cy, Theme.FAINT);
                String t = "Keine Module für \"" + search.get() + "\"";
                Ui.draw(g, t, x + (w - Ui.width(t)) / 2, (int) cy + 10, Theme.MUTED, false);
            } else {
                drawNavIcon(g, category, x + w / 2f, cy, Theme.FAINT);
                String t = "Hier ist noch nichts";
                String t2 = "Die " + category.label + "-Module kommen mit einem der nächsten Updates.";
                Ui.draw(g, t, x + (w - Ui.width(t)) / 2, (int) cy + 10, Theme.MUTED, false);
                float t2w = Logo.smallWidth(t2, 0.66f);
                Logo.small(g, t2, x + (w - t2w) / 2f, cy + 22, Theme.FAINT, 0.66f);
            }
            return;
        }
        int cw = (w - GAP) / 2;
        for (int i = 0; i < list.size(); i++) {
            int cx = x + (i % 2) * (cw + GAP);
            int cy = y + (i / 2) * (CARD_H + GAP);
            // Karten erscheinen gestaffelt
            float st = Math.max(0f, Math.min(1f, pe * 1.6f - i * 0.08f));
            drawCard(g, list.get(i), cx, cy + Math.round((1f - easeOut(st)) * 6f), cw, mx, my, st);
        }
    }

    /** Modulkarte: Name, Beschreibung, + (Einstellungen) und Schalter. */
    private void drawCard(GuiGraphics g, Module m, int x, int y, int w, int mx, int my, float alpha) {
        if (y > clipBottom || y + CARD_H < clipTop) return;
        boolean hov = inside(mx, my, x, y, w, CARD_H);
        float hT = hoverAnim(m, hov);
        float onT = onAnim(m, m.isEnabled());
        float a = 0.25f + 0.75f * alpha;
        int fill = Theme.lerp(Theme.withAlpha(0xFFFFFFFF, 0.045f), Theme.withAlpha(0xFFFFFFFF, 0.08f), hT);
        int border = Theme.withAlpha(0xFFFFFFFF, 0.05f + 0.07f * hT + 0.12f * onT);
        Draw.card(g, x, y, w, CARD_H, R_CARD, Theme.mulAlpha(fill, a), Theme.mulAlpha(border, a));

        float tx = x + w - 9 - TOGGLE_W;
        float ty = y + (CARD_H - TOGGLE_H) / 2f;
        Draw.toggle(g, tx, ty, TOGGLE_W, TOGGLE_H, onT);
        addHit((int) tx - 3, (int) ty - 3, (int) TOGGLE_W + 6, (int) TOGGLE_H + 6, () -> toggleModule(m), () -> toggleModule(m));

        // Plus-Knopf
        float bx = tx - 17, by = y + (CARD_H - 12) / 2f;
        float hP = ease(approach(m, K_PLUS, inside(mx, my, bx, by, 12, 12) ? 1f : 0f, 16f));
        Draw.card(g, bx, by, 12, 12, 3.5f, Theme.withAlpha(0xFFFFFFFF, 0.05f + 0.1f * hP), Theme.withAlpha(0xFFFFFFFF, 0.14f + 0.2f * hP));
        iconPlus(g, bx + 6, by + 6, Theme.lerp(Theme.MUTED, Theme.TEXT, hP));
        addHit((int) bx, (int) by, 12, 12, () -> openPage(m), () -> toggleModule(m));

        int textW = (int) (bx - 6 - (x + 9));
        String name = m.name.toUpperCase(Locale.ROOT);
        Logo.small(g, fit(name, (int) (textW / 0.76f)), x + 9, y + 7, Theme.lerp(Theme.TEXT, 0xFFFFFFFF, onT), 0.76f);
        String status = m.isEnabled() ? safeStatus(m) : null;
        String desc = status != null && !status.isEmpty() ? status : m.description;
        Logo.small(g, fit(desc, (int) (textW / 0.6f)), x + 9, y + 17, Theme.MUTED, 0.6f);
        addHit(x, y, w, CARD_H, () -> openPage(m), () -> toggleModule(m));
    }

    // ---------------- Configs ----------------

    private int configsHeight() {
        return 5 * (KEYCARD_H + GAP) + 30;
    }

    private void drawConfigs(GuiGraphics g, int x, int y, int w, int mx, int my) {
        int cy = y;
        cy = actionCard(g, "cfg.save", x, cy, w, "Speichern", "Speichert alle Einstellungen jetzt in config/obsidianclient.properties.",
                "SPEICHERN", false, mx, my, () -> {
                    ObsidianClient.saveConfig();
                    configMessage = "Gespeichert.";
                    configMessageUntil = System.currentTimeMillis() + 2500;
                });
        cy = actionCard(g, "cfg.load", x, cy, w, "Neu laden", "Lädt die gespeicherte Datei wieder (z. B. nach Änderungen von Hand).",
                "LADEN", false, mx, my, () -> {
                    Config.load(ObsidianClient.MODULES);
                    configMessage = "Neu geladen.";
                    configMessageUntil = System.currentTimeMillis() + 2500;
                });
        cy = actionCard(g, "cfg.share", x, cy, w, "Config teilen", "Kopiert einen Code mit allen Einstellungen (ohne Namenslisten) in die Zwischenablage.",
                "CODE KOPIEREN", false, mx, my, () -> {
                    String code = Config.exportCode(ObsidianClient.MODULES);
                    if (code != null) {
                        Minecraft.getInstance().keyboardHandler.setClipboard(code);
                        configMessage = "Code kopiert (" + code.length() + " Zeichen) – einfach schicken.";
                    } else {
                        configMessage = "Konnte keinen Code erstellen.";
                    }
                    configMessageUntil = System.currentTimeMillis() + 3500;
                });
        cy = actionCard(g, "cfg.import", x, cy, w, "Code laden", "Code eines Freundes kopieren, dann hier klicken. An/Aus deiner Module bleibt.",
                "EINFÜGEN", false, mx, my, () -> {
                    String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
                    if (Config.importCode(clip, ObsidianClient.MODULES)) {
                        ObsidianClient.saveConfig();
                        configMessage = "Config geladen.";
                    } else {
                        configMessage = "In der Zwischenablage ist kein gültiger Code (beginnt mit OBS-).";
                    }
                    configMessageUntil = System.currentTimeMillis() + 3500;
                });
        boolean armed = System.currentTimeMillis() < resetAllArmedUntil;
        cy = actionCard(g, "cfg.reset", x, cy, w, "Alles zurücksetzen", "Setzt die Einstellungen aller Module auf Standard. An/Aus bleibt.",
                armed ? "WIRKLICH?" : "ZURÜCKSETZEN", armed, mx, my, () -> {
                    if (System.currentTimeMillis() < resetAllArmedUntil) {
                        for (Module m : ObsidianClient.MODULES) m.resetSettings();
                        resetAllArmedUntil = 0;
                        configMessage = "Alles zurückgesetzt.";
                        configMessageUntil = System.currentTimeMillis() + 2500;
                    } else {
                        resetAllArmedUntil = System.currentTimeMillis() + 3000;
                    }
                });
        if (configMessage != null && System.currentTimeMillis() < configMessageUntil) {
            boolean bad = configMessage.startsWith("In der") || configMessage.startsWith("Konnte");
            Ui.draw(g, configMessage, x + 2, cy + 6, bad ? Theme.BAD : Theme.GOOD, false);
        }
    }

    /** Karte mit Titel, Beschreibung und Knopf rechts. Gibt die naechste y-Position zurueck. */
    private int actionCard(GuiGraphics g, Object key, int x, int y, int w, String title, String desc, String button,
                           boolean danger, int mx, int my, Runnable action) {
        Draw.card(g, x, y, w, KEYCARD_H, R_CARD, Theme.withAlpha(0xFFFFFFFF, 0.045f), Theme.withAlpha(0xFFFFFFFF, 0.05f));
        float bwf = Logo.smallWidth(button, 0.66f) + 18;
        int bw = Math.round(bwf);
        int bx = x + w - 9 - bw;
        int by = y + (KEYCARD_H - 14) / 2;
        float hT = hoverAnim(key, inside(mx, my, bx, by, bw, 14));
        int accent = danger ? Theme.BAD : Theme.TEXT;
        Draw.card(g, bx, by, bw, 14, 7f, Theme.lerp(Theme.withAlpha(0xFFFFFFFF, 0.08f), Theme.withAlpha(0xFFFFFFFF, 0.9f), danger ? 0f : hT * 0.9f),
                Theme.withAlpha(accent, 0.25f + 0.5f * hT));
        Logo.small(g, button, bx + 9, by + 4.4f, danger ? Theme.BAD : Theme.lerp(Theme.TEXT, Theme.ON_ACCENT, hT * 0.9f), 0.66f);
        addHit(bx, by, bw, 14, action);
        int textW = bx - x - 18;
        Ui.draw(g, fit(title, textW), x + 9, y + 6, Theme.TEXT, false);
        Logo.small(g, fit(desc, (int) (textW / 0.62f)), x + 9, y + 17, Theme.MUTED, 0.62f);
        return y + KEYCARD_H + GAP;
    }

    private String fit(String s, int width) {
        if (s == null) return "";
        if (Ui.width(s) <= width) return s;
        String dots = "…";
        String cut = Ui.cut(s, Math.max(0, width - Ui.width(dots)));
        return cut.stripTrailing() + dots;
    }

    /** Bricht an Leerzeichen um (hoechstens maxLines Zeilen, die letzte bei Bedarf mit "…"). */
    private List<String> wrap(String text, int width, int maxLines) {
        List<String> out = new ArrayList<>();
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        int i = 0;
        while (i < words.length && out.size() < maxLines) {
            String test = line.isEmpty() ? words[i] : line + " " + words[i];
            if (Ui.width(test) <= width || line.isEmpty()) {
                line.setLength(0);
                line.append(test);
                i++;
            } else {
                out.add(line.toString());
                line.setLength(0);
            }
        }
        if (out.size() < maxLines && !line.isEmpty()) {
            out.add(line.toString());
            line.setLength(0);
        }
        if (i < words.length || !line.isEmpty()) {
            // Rest passt nicht mehr: letzte Zeile mit "…" abschliessen
            int last = out.size() - 1;
            StringBuilder rest = new StringBuilder(out.get(last));
            for (int k = i; k < words.length; k++) rest.append(' ').append(words[k]);
            out.set(last, fit(rest.toString(), width));
        }
        for (int k = 0; k < out.size(); k++) out.set(k, fit(out.get(k), width));
        return out;
    }

    private static String safeStatus(Module m) {
        try {
            return m.status();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void toggleModule(Module m) {
        m.toggle();
    }


    // ---------------- Einstellungsseite: Masse ----------------

    private int detailHeight(int inner) {
        int h = 4;
        for (Section s : detail.sections()) {
            if (!hasVisible(s)) continue;
            h += sectionHeight(s, inner) + GAP;
        }
        if (detail.key() != null) h += KEYCARD_H + GAP;
        return h;
    }

    private static boolean hasVisible(Section s) {
        if (s.note() != null) return true;
        for (Setting st : s.settings()) if (!st.hidden) return true;
        return false;
    }

    private int rowHeight(Setting st, int w) {
        if (st.hidden) return 0;
        if (st instanceof NameListSetting nl) return nameListHeight(nl, w);
        if (st instanceof ModeSetting) return MODE_ROW_H;
        if (st instanceof PickerSetting) return PICK_H;
        if (st instanceof IntSetting) return SLIDER_ROW_H;
        return ROW_H;
    }

    /** Innenabstand einer Einstellungskarte oben/unten und Abstand zwischen den Karten. */
    private static final int ROW_PAD = 5, ROW_GAP = 4, SEC_LABEL = 13;

    private int sectionHeight(Section s, int w) {
        int h = SEC_LABEL;
        for (Setting st : s.settings()) {
            if (st.hidden) continue;
            h += rowHeight(st, w) + ROW_PAD * 2 + ROW_GAP;
        }
        if (s.note() != null) h += Ui.split(s.note(), w - 8).size() * 9 + 2;
        return h + 4;
    }

    // ---------------- Einstellungsseite: Zeichnen ----------------

    private void drawDetail(GuiGraphics g, int x, int y, int w, int mx, int my) {
        Module m = detail;
        int cy = y + 4;
        for (Section s : m.sections()) {
            if (!hasVisible(s)) continue;
            int h = sectionHeight(s, w);
            drawSection(g, s, x, cy, w, h, mx, my);
            cy += h + GAP;
        }
        KeyMapping key = m.key();
        if (key != null) drawKeyCard(g, m, key, x, cy, w, mx, my);
    }

    /** Letzte Karte: Taste zum Umschalten – anklicken, dann die neue Taste druecken. */
    private void drawKeyCard(GuiGraphics g, Module m, KeyMapping key, int x, int y, int w, int mx, int my) {
        if (y > clipBottom || y + KEYCARD_H < clipTop) return;
        Draw.card(g, x, y, w, KEYCARD_H, R_CARD, Theme.withAlpha(0xFFFFFFFF, 0.045f), Theme.withAlpha(0xFFFFFFFF, 0.05f));
        boolean waiting = binding == m;
        String label = waiting ? "Taste drücken …" : key.isUnbound() ? "Keine" : Ui.cut(key.getTranslatedKeyMessage().getString(), 70);
        int bw = Math.max(40, Ui.width(label) + 16);
        int bx = x + w - 9 - bw;
        int by = y + (KEYCARD_H - 15) / 2;
        float hT = hoverAnim(BIND, inside(mx, my, bx, by, bw, 15));
        float pulse = waiting ? 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 160.0) : 0f;
        Draw.card(g, bx, by, bw, 15, 5f, Theme.withAlpha(0xFFFFFFFF, 0.07f + 0.06f * hT + 0.08f * pulse),
                Theme.withAlpha(0xFFFFFFFF, waiting ? 0.35f + 0.4f * pulse : 0.1f + 0.15f * hT));
        Ui.draw(g, label, bx + (bw - Ui.width(label)) / 2, by + 4, waiting || !key.isUnbound() ? Theme.TEXT : Theme.MUTED, false);
        bindX = bx;
        bindY = by;
        bindW = bw;
        bindH = 15;
        addHit(bx, by, bw, 15, () -> binding = m, () -> {
            setKey(key, InputConstants.UNKNOWN);
            binding = null;
        });
        int textW = bx - x - 18;
        Ui.draw(g, "Taste", x + 9, y + 6, Theme.TEXT, false);
        String d = waiting ? "Esc bricht ab, Rücktaste entfernt die Taste." : "Schaltet das Modul im Spiel um. Klicken und neue Taste drücken.";
        Logo.small(g, fit(d, (int) (textW / 0.62f)), x + 9, y + 17, Theme.MUTED, 0.62f);
    }

    private void setKey(KeyMapping key, InputConstants.Key value) {
        key.setKey(value);
        KeyMapping.resetMapping();
        Minecraft.getInstance().options.save();
    }

    /** Abschnitt: kleine Ueberschrift, darunter jede Einstellung als eigene Karte (wie Yart). */
    private void drawSection(GuiGraphics g, Section s, int x, int y, int w, int h, int mx, int my) {
        // Ausserhalb des sichtbaren Bereichs nichts zeichnen (spart viel bei langen Seiten)
        if (y > clipBottom || y + h < clipTop) return;
        Logo.small(g, s.title().toUpperCase(Locale.ROOT), x + 3, y + 3, Theme.FAINT, 0.62f);
        if (!s.settings().isEmpty() && s.settings().get(0) instanceof HintSetting) {
            String head = "GEWICHTUNG";
            float hw = Logo.smallWidth(head, 0.62f);
            Logo.small(g, head, x + w - 10 - stepperWidth() / 2f - hw / 2f, y + 3, Theme.FAINT, 0.62f);
        }
        int ry = y + SEC_LABEL;
        for (Setting st : s.settings()) {
            if (st.hidden) continue;
            int rh = rowHeight(st, w);
            int ch = rh + ROW_PAD * 2;
            if (ry + ch >= clipTop && ry <= clipBottom) {
                boolean hov = inside(mx, my, x, ry, w, ch);
                float hT = hoverAnim(new Key(st, K_PAGE), hov);
                Draw.card(g, x, ry, w, ch, R_CARD - 1,
                        Theme.withAlpha(0xFFFFFFFF, 0.045f + 0.025f * hT), Theme.withAlpha(0xFFFFFFFF, 0.05f + 0.05f * hT));
                drawRow(g, st, x, ry + ROW_PAD, w, mx, my);
            }
            ry += ch + ROW_GAP;
        }
        if (s.note() != null) {
            for (FormattedCharSequence line : Ui.split(s.note(), w - 8)) {
                Ui.draw(g, line, x + 3, ry, Theme.FAINT, false);
                ry += 9;
            }
        }
    }

    private int stepperWidth() {
        return 12 + 4 + 40 + 4 + 12;
    }

    /** Minus/Wert/Plus als Pille; registriert die Klicks. */
    private void drawStepper(GuiGraphics g, int right, int ry, String val, Runnable dec, Runnable inc, int mx, int my) {
        int vw = Math.max(Ui.width(val), 40);
        int plusX = right - 12;
        int valX = plusX - 4 - vw;
        int minusX = valX - 4 - 12;
        Draw.card(g, minusX - 2, ry + 0.5f, right - minusX + 2, 14, 7f, Theme.CARD_DARK, Theme.PANEL_BORDER);
        drawStepButton(g, dec, minusX, ry + 1.5f, false, mx, my);
        drawStepButton(g, inc, plusX, ry + 1.5f, true, mx, my);
        Ui.draw(g, val, valX + (vw - Ui.width(val)) / 2, ry + 4, Theme.TEXT, false);
        addHit(minusX - 2, ry, 14, 15, dec);
        addHit(plusX, ry, 14, 15, inc);
    }

    private void drawStepButton(GuiGraphics g, Object owner, float x, float y, boolean plus, int mx, int my) {
        float hT = hoverAnim(owner, inside(mx, my, x, y, 12, 12));
        if (hT > 0.01f) Draw.circle(g, x + 6, y + 6, 11, Theme.mulAlpha(Theme.BORDER_HOVER, hT));
        int c = Theme.lerp(Theme.MUTED, Theme.TEXT, hT);
        Draw.stroke(g, x + 3.5f, y + 6, x + 8.5f, y + 6, 1f, c);
        if (plus) Draw.stroke(g, x + 6, y + 3.5f, x + 6, y + 8.5f, 1f, c);
    }

    private void rowHover(GuiGraphics g, Object key, int x, int ry, int w, int h, int mx, int my) {
        // Hover zeigt jetzt die ganze Einstellungskarte (drawSection)
    }

    private void drawRow(GuiGraphics g, Setting st, int x, int ry, int w, int mx, int my) {
        int right = x + w - 10;
        float toggleY = ry + (ROW_H - TOGGLE_H) / 2f;
        int labelW = w - 20 - (int) TOGGLE_W - 6;
        if (st instanceof BoolSetting b) {
            rowHover(g, b, x, ry, w, ROW_H, mx, my);
            Ui.draw(g, fit(b.name, labelW), x + 10, ry + 4, Theme.TEXT, false);
            Draw.toggle(g, right - TOGGLE_W, toggleY, TOGGLE_W, TOGGLE_H, onAnim(b, b.get()));
            addHit(x + 4, ry, w - 8, ROW_H, b::toggle);
        } else if (st instanceof ColorToggleSetting ct) {
            rowHover(g, ct, x, ry, w, ROW_H, mx, my);
            float onT = onAnim(ct, ct.enabled());
            Draw.circle(g, x + 13.5f, ry + ROW_H / 2f, 7f, Theme.lerp(Theme.withAlpha(ct.color, 0.3f), ct.color, onT));
            Ui.draw(g, fit(ct.name, labelW - 11), x + 21, ry + 4, Theme.lerp(Theme.FAINT, Theme.TEXT, onT), false);
            Draw.toggle(g, right - TOGGLE_W, toggleY, TOGGLE_W, TOGGLE_H, onT);
            addHit(x + 4, ry, w - 8, ROW_H, ct::toggle);
        } else if (st instanceof HintSetting hs) {
            float onT = onAnim(hs, hs.enabled());
            Draw.toggle(g, x + 10, toggleY, TOGGLE_W, TOGGLE_H, onT);
            addHit(x + 6, ry, (int) TOGGLE_W + 8, ROW_H, hs::toggle);
            Ui.draw(g, hs.name, x + 36, ry + 4, Theme.lerp(Theme.FAINT, Theme.TEXT, onT), false);
            int dx = x + 36 + Ui.width(hs.name) + 8;
            int maxDetail = right - stepperWidth() - 10 - dx;
            if (maxDetail > 30) {
                String d = fit(hs.detail, maxDetail);
                Ui.draw(g, d, dx, ry + 4, Theme.FAINT, false);
            }
            String val = hs.weight() == 1 ? "1 Punkt" : hs.weight() + " Punkte";
            drawStepper(g, right, ry, val, hs::decrease, hs::increase, mx, my);
        } else if (st instanceof IntSetting n) {
            drawSliderRow(g, n, x, ry, w, mx, my);
        } else if (st instanceof StringSetting ts) {
            drawTextRow(g, ts, x, ry, w, mx, my);
        } else if (st instanceof ModeSetting mode) {
            Ui.draw(g, mode.name, x + 10, ry + 4, Theme.TEXT, false);
            int sy = ry + ROW_H;
            int bx = x + 10;
            int bw = w - 20;
            float bh = 14f;
            Draw.card(g, bx, sy, bw, bh, bh / 2f, Theme.CARD_DARK, Theme.PANEL_BORDER);
            int count = mode.options.size();
            float segW = (bw - 4f) / count;
            float pos = smooth(mode, K_SLIDE, mode.index(), 30f);
            Draw.card(g, bx + 2 + pos * segW, sy + 2, segW, bh - 4, (bh - 4) / 2f, Theme.SEGMENT, Theme.BORDER_HOVER);
            for (int i = 0; i < count; i++) {
                float sx = bx + 2 + i * segW;
                float near = Math.max(0f, 1f - Math.abs(pos - i));
                String opt = fit(mode.options.get(i), (int) segW - 4);
                boolean hov = inside(mx, my, sx, sy, segW, bh);
                int col = Theme.lerp(hov ? Theme.lerp(Theme.MUTED, Theme.TEXT, 0.5f) : Theme.MUTED, Theme.TEXT, near);
                Ui.draw(g, opt, (int) (sx + (segW - Ui.width(opt)) / 2f), sy + 3, col, false);
                final int idx = i;
                addHit((int) sx, sy, (int) segW, (int) bh, () -> mode.select(idx));
            }
        } else if (st instanceof InfoSetting info) {
            String value = info.value();
            int vw = Ui.width(value);
            int vx = right - vw;
            Ui.draw(g, fit(info.name, Math.max(20, vx - x - 30)), x + 10, ry + 4, Theme.TEXT, false);
            if (info.swatch != 0) {
                Draw.circle(g, vx - 7.5f, ry + ROW_H / 2f, 7f, info.swatch);
                Ui.draw(g, value, vx, ry + 4, Theme.MUTED, false);
            } else {
                Draw.pill(g, vx - 12, ry + 2, vw + 12, 12, Theme.CHIP);
                Ui.draw(g, value, vx - 6, ry + 4, Theme.MUTED, false);
            }
        } else if (st instanceof PickerSetting pk) {
            drawPicker(g, pk, x, ry, w, mx, my);
        } else if (st instanceof NameListSetting nl) {
            drawNameList(g, nl, x, ry, w, mx, my);
        } else if (st instanceof ActionSetting a) {
            int bw = Ui.width(a.button) + 14;
            int bx = right - bw;
            Ui.draw(g, fit(a.name, Math.max(20, bx - x - 16)), x + 10, ry + 4, Theme.TEXT, false);
            float hT = hoverAnim(a, inside(mx, my, bx, ry + 1, bw, 14));
            Draw.card(g, bx, ry + 1, bw, 14, 7f, Theme.lerp(Theme.CARD_DARK, 0xFF2A1A14, hT),
                    Theme.lerp(Theme.withAlpha(Theme.ACCENT, 0.7f), Theme.ACCENT, hT));
            Ui.draw(g, a.button, bx + 7, ry + 4, Theme.lerp(Theme.ACCENT, Theme.ACCENT_LIGHT, hT), false);
            addHit(bx, ry + 1, bw, 14, a.action);
        }
    }

    /** Kleiner Knopf als Pille; aktiv = orange umrandet. */
    private int drawChipButton(GuiGraphics g, Object key, String label, int rightX, int y, boolean active, int mx, int my,
                               Runnable action) {
        int bw = Ui.width(label) + 12;
        int bx = rightX - bw;
        float hT = hoverAnim(key, inside(mx, my, bx, y, bw, 13));
        int border = active ? Theme.ACCENT : Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT);
        Draw.card(g, bx, y, bw, 13, 6.5f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT), border);
        Ui.draw(g, label, bx + 6, y + 3, active ? Theme.ACCENT_LIGHT : Theme.lerp(Theme.MUTED, Theme.TEXT, hT), false);
        addHit(bx, y, bw, 13, action);
        return bx;
    }

    /**
     * Auswahlliste: oben Name, Anzahl, "Nur Auswahl" und "Alle aus"; darunter das Suchfeld;
     * dann die Liste mit Schaltern (Mausrad scrollt die Liste).
     */
    private void drawPicker(GuiGraphics g, PickerSetting pk, int x, int ry, int w, int mx, int my) {
        int right = x + w - 10;
        int n = pk.selected().size();
        // 1. Kopfzeile
        int bx = drawChipButton(g, new Key(pk, 10), "Alle aus", right, ry + 1, false, mx, my, pk::clear);
        bx = drawChipButton(g, new Key(pk, 11), "Nur Auswahl", bx - 5, ry + 1, pk.onlySelected, mx, my, () -> {
            pk.onlySelected = !pk.onlySelected;
            pk.scroll = 0;
        });
        String cnt = n + " an";
        int cw = Ui.width(cnt) + 12;
        Draw.pill(g, bx - 5 - cw, ry + 1, cw, 13, Theme.CHIP);
        Ui.draw(g, cnt, bx - 5 - cw + 6, ry + 4, n > 0 ? Theme.ACCENT_LIGHT : Theme.MUTED, false);
        Ui.draw(g, fit(pk.name, Math.max(20, bx - 10 - cw - x - 10)), x + 10, ry + 4, Theme.TEXT, false);

        // 2. Suchfeld ueber die volle Breite
        StringSetting ts = pk.search;
        int fy = ry + ROW_H + 1, fx = x + 10, fw = w - 20;
        boolean active = editing == ts;
        float hT = hoverAnim(ts, inside(mx, my, fx, fy, fw, 14));
        float aT = approach(ts, K_ON, active ? 1f : 0f, 12f);
        Draw.card(g, fx, fy, fw, 14, 4f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT * 0.6f),
                Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, aT));
        // Lupe
        Draw.circle(g, fx + 8, fy + 6.5f, 6f, Theme.FAINT);
        Draw.circle(g, fx + 8, fy + 6.5f, 3.6f, Theme.CARD_DARK);
        Draw.stroke(g, fx + 10, fy + 8.5f, fx + 12.5f, fy + 11f, 1f, Theme.FAINT);
        String v = ts.get();
        boolean empty = v.isEmpty();
        String shown = empty && !active ? ts.placeholder : v;
        int maxW = fw - 28;
        while (Ui.width(shown) > maxW && shown.length() > 1) shown = shown.substring(1);
        Ui.draw(g, shown, fx + 18, fy + 3, empty && !active ? Theme.FAINT : Theme.TEXT, false);
        if (active && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cx = fx + 18 + Ui.width(empty ? "" : shown) + 1;
            g.fill(cx, fy + 2, cx + 1, fy + 12, Theme.ACCENT);
        }
        if (!empty) {
            int xx = fx + fw - 11;
            Draw.stroke(g, xx - 2.5f, fy + 4.5f, xx + 2.5f, fy + 9.5f, 1f, Theme.MUTED);
            Draw.stroke(g, xx - 2.5f, fy + 9.5f, xx + 2.5f, fy + 4.5f, 1f, Theme.MUTED);
            addHit(xx - 6, fy, 12, 14, () -> {
                ts.set("");
                pk.scroll = 0;
            });
        }
        addHit(fx, fy, fw - (empty ? 0 : 14), 14, () -> editing = editingBeforeClick == ts ? null : ts);

        // 3. Liste
        List<PickerSetting.Option> list = pk.filtered();
        pk.setScroll(pk.scroll, PICK_ROWS);
        int ly = ry + ROW_H + 18, lh = PICK_ROWS * ROW_H + 4;
        Draw.card(g, fx, ly, fw, lh, 5f, Theme.CARD_DARK, Theme.PANEL_BORDER);
        pickAreas.add(new PickArea(fx, ly, fw, lh, pk));
        if (list.isEmpty()) {
            String msg = pk.options().isEmpty() ? "Liste lädt, sobald du in einer Welt bist …"
                    : pk.onlySelected ? "Noch nichts ausgewählt." : "Nichts gefunden.";
            Ui.draw(g, msg, fx + (fw - Ui.width(msg)) / 2, ly + lh / 2 - 4, Theme.FAINT, false);
            return;
        }
        int rowW = fw - 8;
        for (int i = 0; i < PICK_ROWS && pk.scroll + i < list.size(); i++) {
            PickerSetting.Option o = list.get(pk.scroll + i);
            int rowY = ly + 2 + i * ROW_H;
            boolean on = pk.isSelected(o.id());
            Object key = new Key(pk, 1000 + pk.scroll + i);
            float rh = hoverAnim(key, inside(mx, my, fx + 2, rowY, rowW, ROW_H));
            if (rh > 0.01f) Draw.rrect(g, fx + 2, rowY, rowW, ROW_H, 4f, Theme.withAlpha(0xFFFFFFFF, 0.05f * rh));
            int col = PickerSetting.colorFor(o.id());
            Draw.circle(g, fx + 9.5f, rowY + ROW_H / 2f, 6f, on ? col : Theme.withAlpha(col, 0.25f));
            String path = o.id().startsWith("minecraft:") ? o.id().substring(10) : o.id();
            int toggleX = fx + rowW - (int) TOGGLE_W - 2;
            int nameMax = toggleX - (fx + 17) - 6;
            String nm = fit(o.name(), nameMax);
            Ui.draw(g, nm, fx + 17, rowY + 4, on ? Theme.TEXT : Theme.lerp(Theme.MUTED, Theme.TEXT, rh * 0.5f), false);
            int idX = fx + 17 + Ui.width(nm) + 6;
            int idMax = toggleX - 6 - idX;
            if (idMax > 30 && !path.equalsIgnoreCase(o.name().replace(' ', '_'))) {
                Ui.draw(g, fit(path, idMax), idX, rowY + 4, Theme.withAlpha(Theme.FAINT, 0.8f), false);
            }
            Draw.toggle(g, toggleX, rowY + (ROW_H - TOGGLE_H) / 2f, TOGGLE_W, TOGGLE_H,
                    onAnim(new Key(pk, o.id().hashCode()), on));
            addHit(fx + 2, rowY, rowW, ROW_H, () -> pk.toggle(o.id()));
        }
        // Scrollbalken der Liste
        if (list.size() > PICK_ROWS) {
            int trackH = lh - 6;
            int barH = Math.max(12, trackH * PICK_ROWS / list.size());
            int maxS = list.size() - PICK_ROWS;
            int barY = ly + 3 + (int) ((trackH - barH) * (pk.scroll / (float) maxS));
            Draw.pill(g, fx + fw - 4.5f, barY, 2.5f, barH, Theme.withAlpha(Theme.ACCENT, 0.55f));
            String pos = (pk.scroll + 1) + "–" + Math.min(list.size(), pk.scroll + PICK_ROWS) + " von " + list.size();
            Ui.draw(g, pos, fx + fw - 8 - Ui.width(pos), ly + lh + 1, Theme.FAINT, false);
        }
    }

    // ---------------- Namensliste (ignorierte Spieler) ----------------

    private static final int CHIP_H = 13, CHIP_GAP = 4, CHIP_PITCH = 16;
    private static final int NL_INPUT_H = 18, NL_EMPTY_H = 14, NL_LABEL_H = 15;
    /** Hoechstens so viele Zeilen Online-Spieler, der Rest wird nur gezaehlt. */
    private static final int ONLINE_MAX_LINES = 3;
    private static final String ADD_LABEL = "Hinzufügen";

    private static int nameChipWidth(String n, int maxW) {
        return Math.min(maxW, Ui.width(n) + 30);
    }

    private static int onlineChipWidth(String n, int maxW) {
        return Math.min(maxW, Ui.width(n) + 21);
    }

    /**
     * Legt Chips zeilenweise an. Ergebnis je Chip: {x relativ zum Anfang, Zeile}; Zeile = -1, wenn er
     * nach maxLines Zeilen nicht mehr passt.
     */
    private static int[][] layoutChips(int[] widths, int maxW, int maxLines) {
        int[][] out = new int[widths.length][2];
        int line = 0, lx = 0;
        for (int i = 0; i < widths.length; i++) {
            if (lx > 0 && lx + widths[i] > maxW) {
                line++;
                lx = 0;
            }
            if (line >= maxLines) {
                out[i][1] = -1;
                continue;
            }
            out[i][0] = lx;
            out[i][1] = line;
            lx += widths[i] + CHIP_GAP;
        }
        return out;
    }

    private static int linesUsed(int[][] layout) {
        int max = -1;
        for (int[] c : layout) max = Math.max(max, c[1]);
        return max + 1;
    }

    private static int hiddenChips(int[][] layout) {
        int n = 0;
        for (int[] c : layout) if (c[1] < 0) n++;
        return n;
    }

    private int[][] nameLayout(NameListSetting nl, int inner) {
        List<String> names = nl.names();
        int[] w = new int[names.size()];
        for (int i = 0; i < w.length; i++) w[i] = nameChipWidth(names.get(i), inner);
        return layoutChips(w, inner, Integer.MAX_VALUE);
    }

    private int[][] onlineLayout(List<String> online, int inner) {
        int[] w = new int[online.size()];
        for (int i = 0; i < w.length; i++) w[i] = onlineChipWidth(online.get(i), inner);
        return layoutChips(w, inner, ONLINE_MAX_LINES);
    }

    /** Muss genau zu drawNameList passen. */
    private int nameListHeight(NameListSetting nl, int w) {
        int inner = w - 20;
        int h = ROW_H + NL_INPUT_H;
        int nameLines = nl.isEmpty() ? 0 : linesUsed(nameLayout(nl, inner));
        h += nameLines == 0 ? NL_EMPTY_H : nameLines * CHIP_PITCH;
        h += 4 + NL_LABEL_H;
        List<String> online = PlayerMemory.onlineNames();
        if (online.isEmpty()) {
            h += NL_EMPTY_H;
        } else {
            int[][] lay = onlineLayout(online, inner);
            h += linesUsed(lay) * CHIP_PITCH;
            if (hiddenChips(lay) > 0) h += 12;
        }
        return h + 2;
    }

    /**
     * Kopfzeile (Anzahl, "Alle entfernen"), Textfeld + "Hinzufügen", die Namen als Chips
     * (Klick = entfernen) und die Spieler, die gerade online sind (Klick = an/aus).
     */
    private void drawNameList(GuiGraphics g, NameListSetting nl, int x, int ry, int w, int mx, int my) {
        int right = x + w - 10;
        int inner = w - 20;
        int lx = x + 10;

        // 1. Kopfzeile
        int n = nl.size();
        int left = right;
        if (n > 0) {
            boolean armed = clearArmedFor == nl && System.currentTimeMillis() < clearArmedUntil;
            left = drawChipButton(g, new Key(nl, 10), armed ? "Wirklich?" : "Alle entfernen", right, ry + 1, armed,
                    mx, my, () -> {
                        if (clearArmedFor == nl && System.currentTimeMillis() < clearArmedUntil) {
                            nl.clear();
                            clearArmedFor = null;
                        } else {
                            clearArmedFor = nl;
                            clearArmedUntil = System.currentTimeMillis() + 3000;
                        }
                    }) - 5;
        }
        String cnt = n == 0 ? "leer" : n == 1 ? "1 Name" : n + " Namen";
        int cw = Ui.width(cnt) + 12;
        Draw.pill(g, left - cw, ry + 1, cw, 13, Theme.CHIP);
        Ui.draw(g, cnt, left - cw + 6, ry + 4, n > 0 ? Theme.ACCENT_LIGHT : Theme.MUTED, false);
        Ui.draw(g, fit(nl.name, Math.max(20, left - cw - 6 - lx)), lx, ry + 4, Theme.TEXT, false);

        // 2. Textfeld + Hinzufuegen
        StringSetting ts = nl.input;
        int fy = ry + ROW_H + 1;
        int addW = Ui.width(ADD_LABEL) + 22;
        int fw = inner - addW - 5;
        boolean active = editing == ts;
        float hT = hoverAnim(ts, inside(mx, my, lx, fy, fw, 14));
        float aT = approach(ts, K_ON, active ? 1f : 0f, 12f);
        Draw.card(g, lx, fy, fw, 14, 4f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT * 0.6f),
                Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, aT));
        String v = ts.get();
        boolean empty = v.isEmpty();
        String shown = empty && !active ? ts.placeholder : v;
        int maxW = fw - 10;
        if (empty && !active) shown = fit(shown, maxW);
        else while (Ui.width(shown) > maxW && shown.length() > 1) shown = shown.substring(1);
        Ui.draw(g, shown, lx + 5, fy + 3, empty && !active ? Theme.FAINT : Theme.TEXT, false);
        if (active && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cx = lx + 5 + Ui.width(empty ? "" : shown) + 1;
            g.fill(cx, fy + 2, cx + 1, fy + 12, Theme.ACCENT);
        }
        addHit(lx, fy, fw, 14, () -> editing = editingBeforeClick == ts ? null : ts);

        int bx = lx + fw + 5;
        float hb = hoverAnim(new Key(nl, 11), inside(mx, my, bx, fy, addW, 14));
        Draw.card(g, bx, fy, addW, 14, 7f, Theme.lerp(Theme.CARD_DARK, 0xFF2A1A14, hb),
                Theme.lerp(Theme.withAlpha(Theme.ACCENT, 0.7f), Theme.ACCENT, hb));
        int bc = Theme.lerp(Theme.ACCENT, Theme.ACCENT_LIGHT, hb);
        Draw.stroke(g, bx + 6.5f, fy + 7f, bx + 11.5f, fy + 7f, 1.1f, bc);
        Draw.stroke(g, bx + 9f, fy + 4.5f, bx + 9f, fy + 9.5f, 1.1f, bc);
        Ui.draw(g, ADD_LABEL, bx + 15, fy + 3, bc, false);
        addHit(bx, fy, addW, 14, () -> {
            nl.addFromInput();
            editing = ts; // gleich den naechsten Namen tippen
        });

        // 3. Namen auf der Liste
        int cy = ry + ROW_H + NL_INPUT_H;
        List<String> names = nl.names();
        if (names.isEmpty()) {
            Ui.draw(g, fit("Noch niemand – Namen eintippen oder unten antippen.", inner), lx, cy + 3, Theme.FAINT, false);
            cy += NL_EMPTY_H;
        } else {
            int[][] lay = nameLayout(nl, inner);
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i);
                drawNameChip(g, nl, name, lx + lay[i][0], cy + lay[i][1] * CHIP_PITCH + 1, nameChipWidth(name, inner), mx, my);
            }
            cy += linesUsed(lay) * CHIP_PITCH;
        }

        // 4. Gerade online
        cy += 4;
        List<String> online = PlayerMemory.onlineNames();
        Draw.hairline(g, lx, cy, inner, Theme.withAlpha(Theme.PANEL_BORDER, 0.8f));
        String head = online.isEmpty() ? "GERADE ONLINE" : "GERADE ONLINE · " + online.size();
        Ui.draw(g, head, lx, cy + 4, Theme.FAINT, false);
        String tip = "antippen = auf die Liste";
        if (Ui.width(head) + 10 + Ui.width(tip) <= inner) {
            Ui.draw(g, tip, right - Ui.width(tip), cy + 4, Theme.withAlpha(Theme.FAINT, 0.75f), false);
        }
        cy += NL_LABEL_H;
        if (online.isEmpty()) {
            boolean inWorld = Minecraft.getInstance().getConnection() != null;
            Ui.draw(g, fit(inWorld ? "Sonst ist gerade niemand online." : "Erscheint, sobald du auf einem Server bist.", inner),
                    lx, cy + 3, Theme.FAINT, false);
            return;
        }
        int[][] lay = onlineLayout(online, inner);
        for (int i = 0; i < online.size(); i++) {
            if (lay[i][1] < 0) continue;
            String name = online.get(i);
            drawOnlineChip(g, nl, name, lx + lay[i][0], cy + lay[i][1] * CHIP_PITCH + 1, onlineChipWidth(name, inner), mx, my);
        }
        int hidden = hiddenChips(lay);
        if (hidden > 0) {
            int ty = cy + linesUsed(lay) * CHIP_PITCH + 1;
            Ui.draw(g, fit("+" + hidden + " weitere – Namen oben eintippen", inner), lx, ty, Theme.FAINT, false);
        }
    }

    /** Name auf der Liste: farbiger Punkt, Name, Kreuz. Klick = entfernen. */
    private void drawNameChip(GuiGraphics g, NameListSetting nl, String name, int bx, int by, int cw, int mx, int my) {
        String low = name.toLowerCase(Locale.ROOT);
        float hT = hoverAnim(new Key(nl, 2000 + low.hashCode()), inside(mx, my, bx, by, cw, CHIP_H));
        Draw.card(g, bx, by, cw, CHIP_H, CHIP_H / 2f, Theme.lerp(Theme.CHIP, Theme.CARD_HOVER, hT),
                Theme.lerp(Theme.withAlpha(Theme.ACCENT, 0.5f), Theme.BAD, hT * 0.8f));
        Draw.circle(g, bx + 8.5f, by + CHIP_H / 2f, 6f, Theme.fromName(low));
        Ui.draw(g, fit(name, cw - 30), bx + 15, by + 3, Theme.TEXT, false);
        float cx = bx + cw - 8.5f, cy = by + CHIP_H / 2f;
        int xc = Theme.lerp(Theme.MUTED, Theme.BAD, hT);
        Draw.stroke(g, cx - 2.2f, cy - 2.2f, cx + 2.2f, cy + 2.2f, 1f, xc);
        Draw.stroke(g, cx - 2.2f, cy + 2.2f, cx + 2.2f, cy - 2.2f, 1f, xc);
        addHit(bx, by, cw, CHIP_H, () -> nl.remove(name));
    }

    /** Spieler aus der Tabliste. Orange = steht auf der Liste. Klick = drauf / runter. */
    private void drawOnlineChip(GuiGraphics g, NameListSetting nl, String name, int bx, int by, int cw, int mx, int my) {
        String low = name.toLowerCase(Locale.ROOT);
        boolean listed = nl.contains(name);
        float hT = hoverAnim(new Key(nl, 3000 + low.hashCode()), inside(mx, my, bx, by, cw, CHIP_H));
        float onT = onAnim(new Key(nl, 4000 + low.hashCode()), listed);
        Draw.card(g, bx, by, cw, CHIP_H, CHIP_H / 2f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT),
                Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, onT));
        Draw.circle(g, bx + 8f, by + CHIP_H / 2f, 5f, Theme.lerp(Theme.TRACK_OFF, Theme.ACCENT, onT));
        int tc = Theme.lerp(Theme.lerp(Theme.MUTED, Theme.TEXT, hT * 0.6f), Theme.ACCENT_LIGHT, onT);
        Ui.draw(g, fit(name, cw - 21), bx + 14, by + 3, tc, false);
        addHit(bx, by, cw, CHIP_H, () -> nl.toggle(name));
    }

    /** Gehoert das Textfeld zu einer Namensliste auf der offenen Seite? */
    private NameListSetting nameListFor(StringSetting ts) {
        if (detail == null || ts == null) return null;
        for (Section s : detail.sections()) {
            for (Setting st : s.settings()) {
                if (st instanceof NameListSetting nl && nl.input == ts) return nl;
            }
        }
        return null;
    }

    /** Zeile mit Name links und Textfeld rechts. Klick = tippen, Enter/Esc = fertig. */
    private void drawTextRow(GuiGraphics g, StringSetting ts, int x, int ry, int w, int mx, int my) {
        int right = x + w - 10;
        int fw = Math.max(70, Math.min(110, w / 2 - 6));
        int fx = right - fw;
        Ui.draw(g, fit(ts.name, fx - x - 16), x + 10, ry + 4, Theme.TEXT, false);
        boolean active = editing == ts;
        float hT = hoverAnim(ts, inside(mx, my, fx, ry + 1, fw, 14));
        float aT = approach(ts, K_ON, active ? 1f : 0f, 12f);
        Draw.card(g, fx, ry + 1, fw, 14, 4f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT * 0.6f),
                Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, aT));
        String v = ts.get();
        boolean empty = v.isEmpty();
        String shown = empty && !active ? ts.placeholder : v;
        // Bei langem Text das Ende zeigen (dort wird getippt)
        int maxW = fw - 10;
        while (Ui.width(shown) > maxW && shown.length() > 1) shown = shown.substring(1);
        Ui.draw(g, shown, fx + 5, ry + 4, empty && !active ? Theme.FAINT : Theme.TEXT, false);
        if (active && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cx = fx + 5 + Ui.width(empty ? "" : shown) + 1;
            g.fill(cx, ry + 3, cx + 1, ry + 13, Theme.ACCENT);
        }
        addHit(fx, ry + 1, fw, 14, () -> editing = editingBeforeClick == ts ? null : ts);
    }

    /** Zeile mit Name + Wert oben und Schieberegler darunter. */
    private void drawSliderRow(GuiGraphics g, IntSetting n, int x, int ry, int w, int mx, int my) {
        rowHover(g, n, x, ry, w, SLIDER_ROW_H, mx, my);
        String val = n.display();
        int vw = Ui.width(val);
        int right = x + w - 10;
        Ui.draw(g, fit(n.name, w - 32 - vw), x + 10, ry + 3, Theme.TEXT, false);
        // Wert als kleine Pille
        Draw.pill(g, right - vw - 8, ry + 1, vw + 8, 12, Theme.CHIP);
        Ui.draw(g, val, right - vw - 4, ry + 3, dragging == n ? Theme.ACCENT_LIGHT : Theme.MUTED, false);

        float sx = x + 14, sw = w - 28;
        float sy = ry + 19;
        boolean hov = inside(mx, my, x + 4, ry + 12, w - 8, SLIDER_ROW_H - 12);
        float hT = approach(n, K_HOVER, hov ? 1f : 0f, 14f);
        float dT = approach(n, K_DRAG, dragging == n ? 1f : 0f, 14f);
        float pos = smooth(n, K_SLIDE, n.fraction(), dragging == n ? 60f : 22f);
        Draw.slider(g, sx, sy, sw, pos, hT, dT);
        addSlider(x + 4, ry + 11, w - 8, SLIDER_ROW_H - 11, n, sx, sw);
    }

    // ---------------- Maus ----------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int button = event.button();
        StringSetting wasEditing = editing;
        editing = null;
        if (binding != null) {
            // Klick waehrend des Belegens: abbrechen. Klick auf den Tastenknopf selbst: nur abbrechen.
            binding = null;
            if (event.x() >= bindX && event.x() < bindX + bindW && event.y() >= bindY && event.y() < bindY + bindH) return true;
        }
        if (button == 0 || button == 1) {
            for (Hit h : new ArrayList<>(hits)) {
                if (h.clipped && (event.y() < clipTop || event.y() > clipBottom)) continue;
                if (!h.contains(event.x(), event.y())) continue;
                if (h.slider != null) {
                    if (button != 0) continue;
                    dragging = h.slider;
                    dragX = h.sx;
                    dragW = Math.max(1f, h.sw);
                    dragging.setFraction((float) ((event.x() - dragX) / dragW));
                    return true;
                }
                Runnable r = button == 0 ? h.action : h.rightAction;
                if (r == null) continue;
                editingBeforeClick = wasEditing;
                r.run();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX0, double dragY0) {
        if (dragging != null) {
            dragging.setFraction((float) ((event.x() - dragX) / dragW));
            return true;
        }
        return super.mouseDragged(event, dragX0, dragY0);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) {
            dragging = null;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (binding != null) {
            KeyMapping km = binding.key();
            if (key == 256) { // Esc: abbrechen
                binding = null;
                return true;
            }
            if (km != null) {
                if (key == 259 || key == 261) setKey(km, InputConstants.UNKNOWN); // Ruecktaste/Entf: entfernen
                else setKey(km, InputConstants.Type.KEYSYM.getOrCreate(key));
            }
            binding = null;
            return true;
        }
        if (editing != null) {
            if (key == 259) { // Rueckschritt
                editing.backspace();
                if (editing == search) resetScroll();
                else resetPickScroll(editing);
                return true;
            }
            if (key == 257 || key == 335) { // Enter, Ziffernblock-Enter
                // Namensliste: Enter fuegt den Namen hinzu und bleibt im Feld (fuer den naechsten)
                NameListSetting nl = nameListFor(editing);
                if (nl != null && !nl.input.get().trim().isEmpty()) {
                    nl.addFromInput();
                    return true;
                }
                // Suche: Enter oeffnet den ersten Treffer
                if (editing == search) {
                    List<Module> found = searchResults();
                    editing = null;
                    if (found.size() == 1) openPage(found.get(0));
                    return true;
                }
                editing = null;
                return true;
            }
            if (key == 256) { // Esc
                editing = null;
                return true;
            }
            return true; // waehrend des Tippens keine anderen Tasten (z. B. kein Schliessen mit "E")
        }
        // Strg+F: Suche
        if (key == 70 && (event.modifiers() & 2) != 0) {
            openPage(null);
            editing = search;
            return true;
        }
        return super.keyPressed(event);
    }

    /** Nach dem Tippen in ein Suchfeld die Liste wieder oben anfangen. */
    private void resetPickScroll(StringSetting ts) {
        if (detail == null) return;
        for (Section s : detail.sections()) {
            for (Setting st : s.settings()) {
                if (st instanceof PickerSetting pk && pk.search == ts) pk.scroll = 0;
            }
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (binding != null) return true;
        if (editing != null) {
            if (editing == search) {
                if (search.type(event.codepoint())) {
                    detail = null;
                    resetScroll();
                }
                return true;
            }
            editing.type(event.codepoint());
            resetPickScroll(editing);
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        for (PickArea a : pickAreas) {
            if (mouseX >= a.x() && mouseX < a.x() + a.w() && mouseY >= a.y() && mouseY < a.y() + a.h()
                    && mouseY >= clipTop && mouseY <= clipBottom) {
                int steps = (int) Math.signum(scrollY) * (Math.abs(scrollY) >= 1 ? (int) Math.round(Math.abs(scrollY)) : 1);
                a.p().setScroll(a.p().scroll - steps * 3, PICK_ROWS);
                return true;
            }
        }
        if (maxScroll > 0) {
            scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget - scrollY * 24));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
