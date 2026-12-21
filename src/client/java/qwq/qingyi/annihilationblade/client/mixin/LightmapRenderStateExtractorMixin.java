package qwq.qingyi.annihilationblade.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.client.annihilation_blade.ClientBladeVision;

/**
 * 在局部光照状态提取阶段为持有湮灭之刃或无尽星空的玩家提供无图标夜视级亮度，
 * 并联动 {@link ClientBladeVision#shouldApplyNightVision()}，在配置关闭、光影包开启或夺夜演出期间自动退让。
 */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightmapRenderStateExtractorMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(
            method = "extract(Lnet/minecraft/client/renderer/state/LightmapRenderState;F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/profiling/ProfilerFiller;pop()V"
            )
    )
    private void annihilationbladeex$applyBladeNightVision(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        if (this.minecraft.player != null && ClientBladeVision.shouldApplyNightVision()) {
            state.nightVisionEffectIntensity = Math.max(state.nightVisionEffectIntensity, 1.0F);
        }
    }
}
