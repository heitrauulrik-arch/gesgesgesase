package dev.obsidian.client.module;

import dev.obsidian.client.ObsidianClient;
import dev.obsidian.client.render.Notifications;
import dev.obsidian.client.render.Theme;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.InfoSetting;
import dev.obsidian.client.setting.NameListSetting;
import dev.obsidian.client.setting.Section;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Freundesliste fuer den ganzen Client. Freunde werden in ESP und Nametags gruen hervorgehoben.
 * Mittelklick auf einen Spieler fuegt ihn hinzu bzw. entfernt ihn.
 */
public class Friends extends Module {
    /** Farbe fuer Freunde (ESP, Nametags). */
    public static final int COLOR = 0xFF5BD66B;

    public final NameListSetting list = new NameListSetting("Liste");
    private final BoolSetting middleClick = new BoolSetting("Mittelklick auf Spieler: hinzufügen/entfernen", true);
    private final BoolSetting highlight = new BoolSetting("Freunde grün hervorheben (ESP, Nametags)", true);

    private boolean pickWasDown = false;

    public Friends() {
        super("Freunde", "Deine Freunde: grün in ESP und Nametags, per Mittelklick hinzufügen.", Icon.FRIEND, true);
        sections.add(new Section("Freunde", list).asWide()
                .withNote("Name eintippen und Enter, oder unter „Gerade online“ antippen. Groß-/Kleinschreibung egal."));
        sections.add(new Section("Verhalten", middleClick, highlight,
                new InfoSetting("Farbe", "Grün", COLOR)));
    }

    @Override
    public String status() {
        int n = list.size();
        return n == 0 ? "Noch keine Freunde" : n == 1 ? "1 Freund" : n + " Freunde";
    }

    /** Ist dieser Spieler ein Freund (egal ob das Modul an ist)? */
    public boolean isFriend(Player p) {
        return p != null && list.contains(p.getName().getString());
    }

    /** Soll dieser Spieler als Freund eingefaerbt werden? */
    public static boolean highlight(Player p) {
        Friends f = ObsidianClient.friends();
        return f != null && f.isEnabled() && f.highlight.get() && f.isFriend(p);
    }

    @Override
    public void onTick(Minecraft mc) {
        boolean down = mc.options.keyPickItem.isDown();
        if (down && !pickWasDown && middleClick.get() && mc.screen == null) {
            Entity e = mc.crosshairPickEntity;
            if (e instanceof Player p && p != mc.player) {
                String name = p.getName().getString();
                if (list.contains(name)) {
                    list.remove(name);
                    Notifications.push("Freunde", name + " entfernt", Theme.FAINT);
                } else if (list.add(name)) {
                    Notifications.push("Freunde", name + " hinzugefügt", COLOR);
                }
                ObsidianClient.saveSoon();
            }
        }
        pickWasDown = down;
    }
}
