package dev.obsidian.client.mixin;

import dev.obsidian.client.module.Esp;
import dev.obsidian.client.module.FreecamBuild;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ESP "Leuchten" (Umriss durch Waende) und Freecam-Bauen (Zielen vor der Tastenverarbeitung). */
@Mixin(Minecraft.class)
public class MinecraftMixin {
    /** Freecam: direkt vor der Tastenverarbeitung noch einmal von der Kamera aus zielen (Bauen & Abbauen). */
    @Inject(method = "handleKeybinds", at = @At("HEAD"), require = 0)
    private void obsidian$freecamKeys(CallbackInfo ci) {
        FreecamBuild.retarget();
    }

    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true, require = 0)
    private void obsidian$glow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (Esp.shouldGlow(entity)) cir.setReturnValue(true);
    }
}
