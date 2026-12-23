package dev.angle.mixin;

import dev.angle.MacroManager;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sperrt die Mausbewegung waehrend der Wiedergabe. */
@Mixin(Entity.class)
public class EntityTurnMixin {
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true, require = 0)
    private void angle$blockLook(double yaw, double pitch, CallbackInfo ci) {
        if (MacroManager.blocksLook() && (Object) this == Minecraft.getInstance().player) {
            ci.cancel();
        }
    }
}
