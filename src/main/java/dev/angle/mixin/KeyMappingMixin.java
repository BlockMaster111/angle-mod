package dev.angle.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.angle.MacroManager;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Merkt sich echte Eingaben, getrennt von den abgespielten. */
@Mixin(KeyMapping.class)
public class KeyMappingMixin {
    @Inject(method = "set", at = @At("HEAD"))
    private static void angle$trackInput(InputConstants.Key key, boolean down, CallbackInfo ci) {
        MacroManager.onPhysicalInput(key, down);
    }
}
