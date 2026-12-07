package dev.obsidian.client.mixin;

import dev.obsidian.client.ObsidianClient;
import dev.obsidian.client.module.FreecamBuild;
import dev.obsidian.client.render.Projector;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1. Merkt sich das echte Sichtfeld der Welt-Kamera (inkl. Sprint-/Trank-Effekt),
 *    falls die volle Projektionsmatrix einmal nicht abgegriffen werden kann.
 * 2. Freecam: die eigene Hand wird ausgeblendet (wie bei Meteor).
 * 3. Freecam: Bauen & Abbauen – nach pick() von der Kamera aus neu zielen.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), require = 0)
    private void obsidian$fov(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
        if (useFovSetting) Projector.captureFov(cir.getReturnValueF());
    }

    /** Freecam: nach der normalen Zielsuche mit langem Strahl von der Kamera aus neu zielen (Bauen & Abbauen). */
    @Inject(method = "pick(F)V", at = @At("TAIL"), require = 0)
    private void obsidian$freecamPick(float partialTick, CallbackInfo ci) {
        FreecamBuild.retarget();
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true, require = 0)
    private void obsidian$hideHand(CallbackInfo ci) {
        if (ObsidianClient.freecam().hidesHand()) ci.cancel();
    }
}
