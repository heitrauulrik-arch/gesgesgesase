package dev.obsidian.client.render;

import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix3x2fStack;

/**
 * Das Obsidian-Logo: ein geschliffener Splitter (Umriss + innere Kanten), einfarbig.
 * Wird im GUI (Seitenleiste, Wasserzeichen) und im HUD (Watermark) benutzt.
 */
public final class Logo {
    private Logo() {}

    /**
     * Zeichnet den Splitter. (cx, top) = Spitze oben, size = Hoehe in GUI-Pixeln.
     * Breite ist etwa 0.86 * size.
     */
    public static void shard(GuiGraphics g, float cx, float top, float size, int color) {
        float k = size / 14f;
        float t = Math.max(0.8f, 1.15f * k);
        float ti = Math.max(0.6f, 0.75f * k);
        int inner = Theme.mulAlpha(color, 0.55f);
        float x0 = cx, y0 = top;
        float x1 = cx + 6 * k, y1 = top + 5 * k;
        float x2 = cx + 4 * k, y2 = top + 14 * k;
        float x3 = cx - 4 * k, y3 = top + 14 * k;
        float x4 = cx - 6 * k, y4 = top + 5 * k;
        float mx = cx - 1 * k, my = top + 8 * k;
        Draw.stroke(g, x0, y0, x1, y1, t, color);
        Draw.stroke(g, x1, y1, x2, y2, t, color);
        Draw.stroke(g, x2, y2, x3, y3, t, color);
        Draw.stroke(g, x3, y3, x4, y4, t, color);
        Draw.stroke(g, x4, y4, x0, y0, t, color);
        Draw.stroke(g, x0, y0, mx, my, ti, inner);
        Draw.stroke(g, mx, my, cx + 1 * k, y2, ti, inner);
        Draw.stroke(g, x4, y4, mx, my, ti, inner);
        Draw.stroke(g, mx, my, x1, y1, ti, inner);
    }

    /** Text verkleinert zeichnen (z. B. kleine Grossbuchstaben-Labels). */
    public static void small(GuiGraphics g, String s, float x, float y, int color, float scale) {
        if (s == null || s.isEmpty()) return;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        Ui.draw(g, s, 0, 0, color, false);
        pose.popMatrix();
    }

    /** Breite eines verkleinerten Textes. */
    public static float smallWidth(String s, float scale) {
        return Ui.width(s) * scale;
    }

    /** Text mit Buchstabenabstand (fuer "CLIENT" unter dem Namen). */
    public static void spaced(GuiGraphics g, String s, float x, float y, int color, float scale, float spacing) {
        float cx = x;
        for (int i = 0; i < s.length(); i++) {
            String c = String.valueOf(s.charAt(i));
            small(g, c, cx, y, color, scale);
            cx += Ui.width(c) * scale + spacing;
        }
    }

    /** Wortmarke: Splitter + "OBSIDIAN" + gesperrtes "CLIENT". Gibt die Breite zurueck. */
    public static float wordmark(GuiGraphics g, float x, float y, float h, int color, int sub) {
        shard(g, x + h * 0.43f, y, h, color);
        float tx = x + h * 0.86f + h * 0.45f;
        float nameScale = h / 14f;
        small(g, "OBSIDIAN", tx, y + h * 0.08f, color, nameScale);
        spaced(g, "CLIENT", tx + 0.5f, y + h * 0.62f, sub, nameScale * 0.62f, 1.6f * nameScale);
        return tx - x + Ui.width("OBSIDIAN") * nameScale;
    }
}
