package dev.angle.mixin;

import dev.angle.MacroManager;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Glaettet die Kamera beim Abspielen in jedem Frame (require = 0: fehlt die Methode, gibt es keinen Absturz). */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
    @Inject(method = "handleAccumulatedMovement", at = @At("TAIL"), require = 0)
    private void angle$smoothReplay(CallbackInfo ci) {
        MacroManager.onFrame();
    }
}
