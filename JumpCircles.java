package dev.obsidian.client.module;

import dev.obsidian.client.render.Projector;
import dev.obsidian.client.render.Theme;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.IntSetting;
import dev.obsidian.client.setting.ModeSetting;
import dev.obsidian.client.setting.Section;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Beim Springen breitet sich unter den Fuessen ein Ring aus und verblasst. */
public class JumpCircles extends Module {
    private final BoolSetting others = new BoolSetting("Auch bei anderen Spielern", false);
    private final IntSetting size = new IntSetting("Größe", 12, 4, 30, 1, "Zehntel", "Zehntel");
    private final IntSetting duration = new IntSetting("Dauer", 800, 300, 2000, 100, "ms", "ms");
    private final IntSetting width = new IntSetting("Linienstärke", 2, 1, 4, 1, "px", "px");
    private final ModeSetting style = new ModeSetting("Stil", 0, "Ring", "Doppelring", "Regenbogen");

    private record Circle(Vec3 pos, long start) {}

    private final List<Circle> circles = new ArrayList<>();
    private final Map<UUID, Boolean> wasOnGround = new HashMap<>();

    public JumpCircles() {
        super("Jump Circles", "Beim Springen breitet sich ein Ring unter dir aus.", Icon.CIRCLE, false);
        sections.add(new Section("Ringe", others, style, size, duration, width));
    }

    @Override
    protected void onDisable(Minecraft mc) {
        circles.clear();
        wasOnGround.clear();
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc.level == null) return;
        long now = System.currentTimeMillis();
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p != mc.player && !others.get()) continue;
            boolean ground = p.onGround();
            Boolean before = wasOnGround.put(p.getUUID(), ground);
            if (before != null && before && !ground && p.getDeltaMovement().y > 0.1) {
                circles.add(new Circle(p.position(), now));
            }
        }
        if (wasOnGround.size() > 200) wasOnGround.clear();
        circles.removeIf(c -> now - c.start > duration.get());
        while (circles.size() > 64) circles.remove(0);
    }

    @Override
    public void renderWorld(Minecraft mc, GuiGraphics g, DeltaTracker delta) {
        if (circles.isEmpty()) return;
        Projector proj = Projector.create(mc, delta.getGameTimeDeltaPartialTick(true));
        if (proj == null) return;
        long now = System.currentTimeMillis();
        float maxR = size.get() / 10f;
        proj.begin(g);
        Iterator<Circle> it = circles.iterator();
        while (it.hasNext()) {
            Circle c = it.next();
            float t = (now - c.start) / (float) duration.get();
            if (t >= 1f) {
                it.remove();
                continue;
            }
            float e = 1f - (1f - t) * (1f - t) * (1f - t);
            float alpha = 1f - t;
            ring(proj, g, c.pos, 0.2f + maxR * e, alpha, t);
            if (style.index() == 1) ring(proj, g, c.pos, 0.1f + maxR * 0.6f * e, alpha * 0.6f, t);
        }
        proj.end(g);
    }

    private void ring(Projector proj, GuiGraphics g, Vec3 c, float r, float alpha, float t) {
        int seg = 48;
        double y = c.y + 0.02;
        double px = c.x + r, pz = c.z;
        for (int i = 1; i <= seg; i++) {
            double a = Math.PI * 2 * i / seg;
            double x = c.x + Math.cos(a) * r, z = c.z + Math.sin(a) * r;
            int col = style.index() == 2 ? Theme.hsv(i / (float) seg + t * 0.3f, 0.6f, 1f) : 0xFFFFFFFF;
            proj.line(g, px, y, pz, x, y, z, Theme.withAlpha(col, alpha), width.get());
            px = x;
            pz = z;
        }
    }
}
