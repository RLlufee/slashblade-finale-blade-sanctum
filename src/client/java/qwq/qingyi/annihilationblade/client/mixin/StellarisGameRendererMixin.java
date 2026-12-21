package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.GameType;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;
import qwq.qingyi.annihilationblade.render_engine.HandPostPass;
import qwq.qingyi.annihilationblade.render_engine.gl.HandCompat;

/**
 * 第一人称手部直绘刀身、独立真 HDR Bloom、导演过场隐手与 Iris 1.11.4 延迟重绘钩子（MC 26.1.2 {@code GameRenderer} 适配版）。
 */
@Mixin(value = GameRenderer.class, priority = 900)
public abstract class StellarisGameRendererMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private GameRenderState gameRenderState;
    @Shadow @Final private RenderBuffers renderBuffers;
    @Shadow @Final public ItemInHandRenderer itemInHandRenderer;
    @Shadow @Final private FeatureRenderDispatcher featureRenderDispatcher;

    @Shadow public abstract SubmitNodeStorage getSubmitNodeStorage();
    @Shadow protected abstract void bobHurt(CameraRenderState cameraState, PoseStack poseStack);
    @Shadow protected abstract void bobView(CameraRenderState cameraState, PoseStack poseStack);

    @Inject(
            method = "bobView(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$suppressBobViewDuringDirectorCutscene(
            CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci
    ) {
        if (EngineCutsceneBridge.isCameraActive()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;FLorg/joml/Matrix4fc;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$handleDirectorAndDeferredIrisHand(
            CameraRenderState cameraState, float partialTick, Matrix4fc viewMatrix, CallbackInfo ci
    ) {
        if (EngineCutsceneBridge.shouldHideFirstPersonHand()) {
            ci.cancel();
            return;
        }
        int winW = this.gameRenderState.windowRenderState.width;
        int winH = this.gameRenderState.windowRenderState.height;
        HandCompat.updateHandProjection(cameraState, winW, winH);

        if (!HandCompat.shouldDeferIrisHand()) {
            return;
        }
        ci.cancel();
        if (cameraState.isPanoramicMode || this.minecraft.player == null || this.minecraft.gameMode == null) {
            return;
        }
        this.featureRenderDispatcher.renderAllFeatures();
        this.renderBuffers.bufferSource().endBatch();
        PoseStack pose = new PoseStack();
        pose.pushPose();
        pose.mulPose(viewMatrix.invert(new Matrix4f()));
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix().mul(viewMatrix);
        try {
            this.bobHurt(cameraState, pose);
            if (this.gameRenderState.optionsRenderState.bobView) {
                this.bobView(cameraState, pose);
            }
            if (this.gameRenderState.optionsRenderState.cameraType.isFirstPerson()
                    && !cameraState.entityRenderState.isSleeping
                    && !this.gameRenderState.optionsRenderState.hideGui
                    && this.minecraft.gameMode.getPlayerMode() != GameType.SPECTATOR) {
                HandCompat.renderingLateHand = true;
                HandCompat.inFirstPersonHandRender = true;
                try {
                    this.itemInHandRenderer.renderHandsWithItems(
                            partialTick,
                            pose,
                            this.getSubmitNodeStorage(),
                            this.minecraft.player,
                            this.minecraft.getEntityRenderDispatcher().getPackedLightCoords(this.minecraft.player, partialTick)
                    );
                    this.featureRenderDispatcher.renderAllFeatures();
                    this.renderBuffers.bufferSource().endBatch();
                    EngineHookRegistry.flushDirectBladeFirstPerson(this.minecraft);
                } finally {
                    HandCompat.inFirstPersonHandRender = false;
                    HandCompat.renderingLateHand = false;
                }
            }
        } finally {
            modelView.popMatrix();
            pose.popPose();
        }
    }

    @Inject(
            method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;FLorg/joml/Matrix4fc;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V"
            )
    )
    private void annihilationbladeex$beginHandHdrCapture(
            CameraRenderState cameraState, float partialTick, Matrix4fc viewMatrix, CallbackInfo ci
    ) {
        int winW = this.gameRenderState.windowRenderState.width;
        int winH = this.gameRenderState.windowRenderState.height;
        HandCompat.updateHandProjection(cameraState, winW, winH);
        HandCompat.inFirstPersonHandRender = true;
        HandPostPass.INSTANCE.beginHandCapture();
    }

    @Inject(
            method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;FLorg/joml/Matrix4fc;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V",
                    shift = At.Shift.AFTER
            )
    )
    private void annihilationbladeex$finishHandHdrComposite(
            CameraRenderState cameraState, float partialTick, Matrix4fc viewMatrix, CallbackInfo ci
    ) {
        HandCompat.inFirstPersonHandRender = false;
        this.featureRenderDispatcher.renderAllFeatures();
        this.renderBuffers.bufferSource().endBatch();
        EngineHookRegistry.flushDirectBladeFirstPerson(this.minecraft);
        if (HandPostPass.INSTANCE.isCapturing()) {
            HandPostPass.INSTANCE.finishAndComposite(this.minecraft);
        }
    }
}
