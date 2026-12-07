package dev.obsidian.client.module;

import dev.obsidian.client.render.Projector;
import dev.obsidian.client.render.Theme;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.IntSetting;
import dev.obsidian.client.setting.Section;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Zeigt die Flugbahn von Bogen, Armbrust, Dreizack, Enderperle, Schneeball, Ei und Wurftraenken
 * samt Aufschlagpunkt – berechnet mit derselben Schwerkraft und Luftreibung wie Minecraft.
 */
public class Trajectories extends Module {
    private final BoolSetting bowAlways = new BoolSetting("Bogen auch ungespannt zeigen", false);
    private final BoolSetting landing = new BoolSetting("Aufschlagpunkt markieren", true);
    private final IntSetting width = new IntSetting("Linienstärke", 2, 1, 4, 1, "px", "px");
    private final IntSetting maxSteps = new IntSetting("Reichweite", 200, 50, 400, 25, "Schritt", "Schritte");

    public Trajectories() {
        super("Trajectories", "Zeigt, wo Pfeile, Perlen und Tränke landen.", Icon.ARROW, false);
        sections.add(new Section("Flugbahn", bowAlways, landing, width, maxSteps)
                .withNote("Bogen, Armbrust (geladen), Dreizack, Enderperle, Schneeball, Ei, Wurf- und Verweiltrank, Erfahrungsfläschchen."));
    }

    /** Startgeschwindigkeit, Schwerkraft und Neigung (Grad nach oben) fuer das Item, oder null. */
    private double[] physics(LocalPlayer p, ItemStack st) {
        if (st.isEmpty()) return null;
        Item it = st.getItem();
        if (it == Items.BOW) {
            float power;
            if (p.isUsingItem() && p.getUseItem() == st) power = BowItem.getPowerForTime(p.getTicksUsingItem());
            else if (bowAlways.get()) power = 1f;
            else return null;
            if (power < 0.1f) return null;
            return new double[] { power * 3.0, 0.05, 0, 0.99 };
        }
        if (it == Items.CROSSBOW) return CrossbowItem.isCharged(st) ? new double[] { 3.15, 0.05, 0, 0.99 } : null;
        if (it == Items.TRIDENT) return new double[] { 2.5, 0.05, 0, 0.99 };
        if (it == Items.ENDER_PEARL || it == Items.SNOWBALL || it == Items.EGG) return new double[] { 1.5, 0.03, 0, 0.99 };
        if (it == Items.SPLASH_POTION || it == Items.LINGERING_POTION) return new double[] { 0.5, 0.05, 20, 0.99 };
        if (it == Items.EXPERIENCE_BOTTLE) return new double[] { 0.7, 0.07, 20, 0.99 };
        return null;
    }

    @Override
    public void renderWorld(Minecraft mc, GuiGraphics g, DeltaTracker delta) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        ItemStack st = p.getMainHandItem();
        double[] ph = physics(p, st);
        if (ph == null) {
            st = p.getOffhandItem();
            ph = physics(p, st);
        }
        if (ph == null) return;
        float pt = delta.getGameTimeDeltaPartialTick(true);
        Projector proj = Projector.create(mc, pt);
        if (proj == null) return;

        float yaw = p.getViewYRot(pt);
        float pitch = p.getViewXRot(pt) - (float) ph[2];
        Vec3 vel = Vec3.directionFromRotation(pitch, yaw).scale(ph[0]);
        Vec3 pos = p.getEyePosition(pt).subtract(0, 0.1, 0);
        // Nur zum Zeichnen: leicht nach rechts unten versetzt, damit die Linie in 1st Person sichtbar ist
        double yr = Math.toRadians(yaw);
        Vec3 drawOffset = new Vec3(-Math.cos(yr) * 0.18, -0.12, -Math.sin(yr) * 0.18);
        double gravity = ph[1], drag = ph[3];

        proj.begin(g);
        Vec3 hit = null;
        boolean blockHit = false;
        int steps = maxSteps.get();
        for (int i = 0; i < steps; i++) {
            Vec3 next = pos.add(vel);
            HitResult r = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (r.getType() != HitResult.Type.MISS) {
                next = r.getLocation();
                hit = next;
                blockHit = true;
            }
            float k = Math.max(0f, 1f - i / (float) steps);
            float fadeIn = Math.min(1f, i / 3f);
            Vec3 a = pos.add(drawOffset.scale(Math.max(0, 1 - i / 10.0)));
            Vec3 b = next.add(drawOffset.scale(Math.max(0, 1 - (i + 1) / 10.0)));
            proj.line(g, a, b, Theme.withAlpha(0xFFFFFFFF, (0.35f + 0.6f * k) * fadeIn), width.get());
            if (hit != null) break;
            pos = next;
            vel = vel.scale(drag).subtract(0, gravity, 0);
            if (pos.y < -200) break;
        }
        if (landing.get() && hit != null && blockHit) {
            double s = 0.18;
            proj.box(g, hit.x - s, hit.y - s, hit.z - s, hit.x + s, hit.y + s, hit.z + s, Theme.withAlpha(0xFFFF4D4D, 0.95f), width.get());
        }
        proj.end(g);
    }
}
