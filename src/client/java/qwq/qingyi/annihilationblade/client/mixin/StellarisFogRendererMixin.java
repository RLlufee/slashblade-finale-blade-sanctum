package qwq.qingyi.annihilationblade.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;

/**
 * 26.1.2 电影过场远距雾效压制与深空雾色调和 Mixin（一步替代 NeoForge {@code ViewportEvent.RenderFog + ComputeFogColor}）。
 */
@Mixin(FogRenderer.class)
public abstract class StellarisFogRendererMixin {
    @Inject(
            method = "setupFog(Lnet/minecraft/client/Camera;ILnet/minecraft/client/DeltaTracker;FLnet/minecraft/client/multiplayer/ClientLevel;)Lnet/minecraft/client/renderer/fog/FogData;",
            at = @At("RETURN")
    )
    private void annihilationbladeex$applyCutsceneFogOverride(
            Camera camera,
            int renderDistanceChunks,
            DeltaTracker deltaTracker,
            float darkenWorldAmount,
            ClientLevel level,
            CallbackInfoReturnable<FogData> cir
    ) {
        FogData fogData = cir.getReturnValue();
        if (fogData != null) {
            float partialTick = deltaTracker != null ? deltaTracker.getGameTimeDeltaPartialTick(false) : 0.0F;
            EngineHookRegistry.applyFogOverrides(fogData, camera, partialTick);
        }
    }
}
