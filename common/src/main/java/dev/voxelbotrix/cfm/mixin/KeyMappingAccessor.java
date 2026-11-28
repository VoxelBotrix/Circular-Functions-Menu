package dev.voxelbotrix.cfm.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("key")
    InputConstants.Key cfm$getKey();

    @Accessor("clickCount")
    int cfm$getClickCount();

    @Accessor("clickCount")
    void cfm$setClickCount(int clickCount);
}
