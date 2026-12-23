package dev.angle.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Zugriff auf den Klickzaehler, damit auch sehr kurze Klicks erfasst werden. */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("clickCount") int angle$getClickCount();
    @Accessor("clickCount") void angle$setClickCount(int count);
}
