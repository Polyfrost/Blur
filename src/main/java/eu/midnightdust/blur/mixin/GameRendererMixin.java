package eu.midnightdust.blur.mixin;

import eu.midnightdust.blur.BlurRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resource.manager.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;bindWrite(Z)V"))
    private void blur$render(float tickDelta, long limitTime, CallbackInfo ci) {
        BlurRenderer.render();
    }

    @Inject(method = "render(FJ)V", at = @At("TAIL"))
    private void blur$renderScreenId(float tickDelta, long limitTime, CallbackInfo ci) {
        BlurRenderer.renderScreenId();
    }

    @Inject(method = "reload", at = @At("HEAD"))
    private void blur$reload(ResourceManager manager, CallbackInfo ci) {
        BlurRenderer.closeShader();
    }
}
