package dev.hugoservice.mixin;

import dev.hugoservice.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Swing speed: only your own arm's animation; hits and cooldowns are untouched. */
@Mixin(LivingEntity.class)
public class LivingEntitySwingMixin {
    @Inject(method = "getHandSwingDuration", at = @At("RETURN"), cancellable = true, require = 0)
    private void hugoservice$swing(CallbackInfoReturnable<Integer> cir) {
        int speed = Config.INSTANCE.swingSpeed;
        if (speed != 100 && speed > 0 && (Object)this == MinecraftClient.getInstance().player) {
            cir.setReturnValue(Math.max(1, Math.round(cir.getReturnValue() * 100.0f / speed)));
        }
    }
}
