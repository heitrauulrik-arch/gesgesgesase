package dev.obsidian.client.module;

import dev.obsidian.client.setting.ModeSetting;
import dev.obsidian.client.setting.Section;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/** Eigenes Wetter, nur bei dir sichtbar (der Server merkt nichts). */
public class Weather extends Module {
    private final ModeSetting mode = new ModeSetting("Wetter", 0, "Klar", "Regen", "Gewitter");
    private float savedRain = -1f, savedThunder = -1f;
    private ClientLevel savedFor = null;

    public Weather() {
        super("Weather", "Klarer Himmel, Regen oder Gewitter – nur bei dir.", Icon.CLOUD, false);
        sections.add(new Section("Wetter", mode).withNote("Beim Ausschalten kommt das echte Wetter des Servers zurück."));
    }

    @Override
    public String status() {
        return mode.get();
    }

    @Override
    public void onTick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) return;
        if (savedFor != level) {
            savedRain = level.getRainLevel(1f);
            savedThunder = level.getThunderLevel(1f);
            savedFor = level;
        }
        float rain = mode.index() == 0 ? 0f : 1f;
        float thunder = mode.index() == 2 ? 1f : 0f;
        level.setRainLevel(rain);
        level.setThunderLevel(thunder);
    }

    @Override
    protected void onDisable(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level != null && savedFor == level && savedRain >= 0) {
            level.setRainLevel(savedRain);
            level.setThunderLevel(savedThunder);
        }
        savedFor = null;
    }
}
