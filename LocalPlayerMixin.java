package dev.obsidian.client.mixin;

import dev.obsidian.client.ObsidianClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Freecam: Minecraft bewegt deinen Spieler und schickt seine Position an den Server nur,
 * solange die Kamera an ihm haengt ("isControlledCamera"). In der Freecam haengt sie an der
 * freien Kamera – ohne diesen Mixin bliebe dein Spieler deshalb in der Luft stehen, wenn du
 * die Freecam im Sprung oder Fall einschaltest. So faellt er ganz normal weiter und landet,
 * und der Server (und andere Spieler) sehen das auch.
 * Die Tasten gehen trotzdem an die Kamera, weil der Spieler waehrenddessen eine leere Eingabe hat.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "isControlledCamera", at = @At("HEAD"), cancellable = true, require = 0)
    private void obsidian$freecamPhysics(CallbackInfoReturnable<Boolean> cir) {
        if (ObsidianClient.freecam().keepsPlayerPhysics()) cir.setReturnValue(true);
    }
}
