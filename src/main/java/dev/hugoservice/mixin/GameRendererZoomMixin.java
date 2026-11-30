package dev.hugoservice.mixin;

import dev.hugoservice.MoreExtras;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom: the world FOV divided while the zoom key is held (the hand keeps its own FOV). */
@Mixin(GameRenderer.class)
public class GameRendererZoomMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true, require = 0)
    private void hugoservice$zoom(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        if (changingFov) {
            cir.setReturnValue(cir.getReturnValue() / MoreExtras.fovScale(tickDelta));
        }
    }
}
