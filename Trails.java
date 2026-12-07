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

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Leuchtende Spur hinter dir (und optional hinter anderen Spielern), die langsam verblasst. */
public class Trails extends Module {
    private final BoolSetting self = new BoolSetting("Eigene Spur", true);
    private final BoolSetting others = new BoolSetting("Spuren anderer Spieler", false);
    private final IntSetting length = new IntSetting("Länge", 40, 10, 200, 10, "Tick", "Ticks");
    private final IntSetting width = new IntSetting("Linienstärke", 2, 1, 4, 1, "px", "px");
    private final ModeSetting color = new ModeSetting("Farbe", 0, "Weiß", "Regenbogen", "Freunde grün");
    private final IntSetting height = new IntSetting("Höhe über dem Boden", 1, 0, 18, 1, "Zehntel", "Zehntel");

    private record Point(Vec3 pos, long tick) {}

    private final Map<UUID, ArrayDeque<Point>> trails = new HashMap<>();
    private long tick = 0;

    public Trails() {
        super("Trails", "Eine leuchtende Spur hinter dir, die langsam verblasst.", Icon.TRAIL, false);
        sections.add(new Section("Spur", self, others, length));
        sections.add(new Section("Aussehen", color, width, height));
    }

    @Override
    protected void onDisable(Minecraft mc) {
        trails.clear();
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc.level == null) return;
        tick++;
        Set<UUID> seen = new HashSet<>();
        for (AbstractClientPlayer p : mc.level.players()) {
            boolean me = p == mc.player;
            if (me ? !self.get() : !others.get()) continue;
            if (p.isSpectator()) continue;
            UUID id = p.getUUID();
            seen.add(id);
            ArrayDeque<Point> d = trails.computeIfAbsent(id, k -> new ArrayDeque<>());
            Vec3 pos = p.position();
            Point last = d.peekLast();
            if (last == null || last.pos.distanceToSqr(pos) > 0.0025) d.addLast(new Point(pos, tick));
        }
        Iterator<Map.Entry<UUID, ArrayDeque<Point>>> it = trails.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ArrayDeque<Point>> e = it.next();
            ArrayDeque<Point> d = e.getValue();
            while (!d.isEmpty() && tick - d.peekFirst().tick > length.get()) d.removeFirst();
            if (d.isEmpty() || !seen.contains(e.getKey())) {
                if (d.isEmpty()) it.remove();
            }
        }
    }

    @Override
    public void renderWorld(Minecraft mc, GuiGraphics g, DeltaTracker delta) {
        if (mc.level == null || trails.isEmpty()) return;
        float pt = delta.getGameTimeDeltaPartialTick(true);
        Projector proj = Projector.create(mc, pt);
        if (proj == null) return;
        double lift = height.get() / 10.0;
        float max = length.get();
        proj.begin(g);
        for (Map.Entry<UUID, ArrayDeque<Point>> e : trails.entrySet()) {
            ArrayDeque<Point> d = e.getValue();
            if (d.size() < 2) continue;
            AbstractClientPlayer owner = null;
            for (AbstractClientPlayer p : mc.level.players()) if (p.getUUID().equals(e.getKey())) owner = p;
            boolean friend = owner != null && Friends.highlight(owner);
            Point prev = null;
            int i = 0;
            int n = d.size();
            for (Point cur : d) {
                if (prev != null) {
                    float age = (tick - cur.tick + pt) / max;
                    float alpha = Math.max(0f, 1f - age) * 0.9f;
                    int c;
                    if (color.index() == 1) c = Theme.hsv((tick + i * 2) / 60f % 1f, 0.6f, 1f);
                    else if (color.index() == 2 && friend) c = Friends.COLOR;
                    else c = 0xFFFFFFFF;
                    proj.line(g, prev.pos.x, prev.pos.y + lift, prev.pos.z, cur.pos.x, cur.pos.y + lift, cur.pos.z,
                            Theme.withAlpha(c, alpha), width.get());
                }
                prev = cur;
                i++;
            }
            // Letztes Stueck bis zur aktuellen (interpolierten) Position, damit die Spur nicht hinterherhinkt
            if (owner != null && prev != null) {
                Vec3 now = owner.getPosition(pt);
                int c = color.index() == 2 && friend ? Friends.COLOR : 0xFFFFFFFF;
                if (color.index() == 1) c = Theme.hsv((tick + n * 2) / 60f % 1f, 0.6f, 1f);
                proj.line(g, prev.pos.x, prev.pos.y + lift, prev.pos.z, now.x, now.y + lift, now.z, Theme.withAlpha(c, 0.9f), width.get());
            }
        }
        proj.end(g);
    }
}
