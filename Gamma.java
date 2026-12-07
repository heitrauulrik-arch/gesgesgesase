package dev.obsidian.client.module;

import dev.obsidian.client.setting.InfoSetting;
import dev.obsidian.client.setting.Section;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** Fullbright: alles hell wie am Tag – ueber eine Nachtsicht, die nur dein Client kennt. */
public class Gamma extends Module {
    private MobEffectInstance ours;

    public Gamma() {
        super("Gamma", "Höhlen und Nächte taghell – nur bei dir.", Icon.SUN, false);
        sections.add(new Section("Helligkeit", new InfoSetting("Methode", "Nachtsicht (nur Client)", 0))
                .withNote("Echte Nachtsicht vom Server wird nicht angefasst. Funktioniert auch mit Freecam."));
    }

    @Override
    public void onTick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null) {
            ours = null;
            return;
        }
        MobEffectInstance cur = p.getEffect(MobEffects.NIGHT_VISION);
        if (cur != null) return; // schon Nachtsicht (unsere, Freecams oder echte)
        ours = new MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, true, false, false);
        p.forceAddEffect(ours, null);
    }

    @Override
    protected void onDisable(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p != null && ours != null && p.getEffect(MobEffects.NIGHT_VISION) == ours) {
            p.removeEffectNoUpdate(MobEffects.NIGHT_VISION);
        }
        ours = null;
    }
}
