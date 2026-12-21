package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * MC 26.1.2 Retained-Mode {@link GuiRenderer} 桥接 Mixin。
 * <p>
 * <ul>
 *   <li>在 {@code prepare()} 头部统一烘焙本帧脏掉的离屏 UI 贴图（如圣物级 GUI 光环），零额外 RenderPass 拆批；</li>
 *   <li>当本帧登记了 Stratum 级自定义 GL Pass（如液态玻璃/黑洞 Tooltip 实时抓屏折射）时，在
 *       {@code addElementsToMeshes} 精确切分并绑定 {@code drawIndex}，随后在 {@code draw} 的两次
 *       {@code executeDrawRange} 中分段执行原版绘制与 {@link EngineGuiBridge} 原生 GL Pass；</li>
 *   <li>普通无自定义 Stratum Pass 的帧全程 O(1) 短路，100% 直通原版合批管线。</li>
 * </ul>
 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
    @Shadow
    @Final
    private GuiRenderState renderState;

    @Shadow
    @Final
    private List<?> meshesToDraw;

    @Shadow
    @Nullable
    private ScreenRectangle previousScissorArea;

    @Shadow
    @Nullable
    private RenderPipeline previousPipeline;

    @Shadow
    @Nullable
    private TextureSetup previousTextureSetup;

    @Shadow
    @Nullable
    private BufferBuilder bufferBuilder;

    @Shadow
    protected abstract void recordMesh(
            BufferBuilder bufferBuilder,
            RenderPipeline pipeline,
            TextureSetup textureSetup,
            @Nullable ScreenRectangle scissorArea
    );

    @Shadow
    protected abstract void addElementToMesh(GuiElementRenderState element);

    @Shadow
    protected abstract void executeDrawRange(
            Supplier<String> label,
            RenderTarget target,
            GpuBufferSlice fog,
            GpuBufferSlice dynamicTransforms,
            GpuBuffer indexBuffer,
            VertexFormat.IndexType indexType,
            int start,
            int end
    );

    @Inject(method = "prepare()V", at = @At("HEAD"))
    private void annihilationbladeex$beforePrepare(CallbackInfo ci) {
        EngineGuiBridge.beginPrepareFrame();
        EngineGuiBridge.bakeDirtyOffscreenTargets();
    }

    @Inject(
            method = "addElementsToMeshes(Lnet/minecraft/client/renderer/state/gui/GuiRenderState$TraverseRange;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$splitStrataMeshes(GuiRenderState.TraverseRange range, CallbackInfo ci) {
        if (!EngineGuiBridge.hasPendingStratumPasses()) {
            return;
        }
        this.previousScissorArea = null;
        this.previousPipeline = null;
        this.previousTextureSetup = null;
        this.bufferBuilder = null;

        List<GuiRenderState.Node> strata = this.renderState.strata;
        int start = 0;
        int end = strata.size();
        if (range == GuiRenderState.TraverseRange.BEFORE_BLUR) {
            end = Math.min(this.renderState.firstStratumAfterBlur, end);
        } else if (range == GuiRenderState.TraverseRange.AFTER_BLUR) {
            start = this.renderState.firstStratumAfterBlur;
        }

        for (int i = start; i < end; i++) {
            if (EngineGuiBridge.hasBeforePasses(i)) {
                this.annihilationbladeex$flushPendingMesh();
                EngineGuiBridge.bindBeforePasses(i, this.meshesToDraw.size(), range);
            }
            this.annihilationbladeex$emitNodeChain(strata.get(i));
            if (EngineGuiBridge.hasAfterPasses(i)) {
                this.annihilationbladeex$flushPendingMesh();
                EngineGuiBridge.bindAfterPasses(i, this.meshesToDraw.size(), range);
            }
        }
        this.annihilationbladeex$flushPendingMesh();
        ci.cancel();
    }

    @Redirect(
            method = "draw(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/render/GuiRenderer;executeDrawRange(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/pipeline/RenderTarget;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/buffers/GpuBuffer;Lcom/mojang/blaze3d/vertex/VertexFormat$IndexType;II)V",
                    ordinal = 0
            )
    )
    private void annihilationbladeex$drawBeforeBlurSplit(
            GuiRenderer instance,
            Supplier<String> label,
            RenderTarget target,
            GpuBufferSlice fog,
            GpuBufferSlice dynamicTransforms,
            GpuBuffer indexBuffer,
            VertexFormat.IndexType indexType,
            int start,
            int end
    ) {
        this.annihilationbladeex$executeSplitDrawRange(
                label,
                target,
                fog,
                dynamicTransforms,
                indexBuffer,
                indexType,
                start,
                end,
                GuiRenderState.TraverseRange.BEFORE_BLUR
        );
    }

    @Redirect(
            method = "draw(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/render/GuiRenderer;executeDrawRange(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/pipeline/RenderTarget;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/buffers/GpuBuffer;Lcom/mojang/blaze3d/vertex/VertexFormat$IndexType;II)V",
                    ordinal = 1
            )
    )
    private void annihilationbladeex$drawAfterBlurSplit(
            GuiRenderer instance,
            Supplier<String> label,
            RenderTarget target,
            GpuBufferSlice fog,
            GpuBufferSlice dynamicTransforms,
            GpuBuffer indexBuffer,
            VertexFormat.IndexType indexType,
            int start,
            int end
    ) {
        this.annihilationbladeex$executeSplitDrawRange(
                label,
                target,
                fog,
                dynamicTransforms,
                indexBuffer,
                indexType,
                start,
                end,
                GuiRenderState.TraverseRange.AFTER_BLUR
        );
    }

    @Inject(method = "draw(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V", at = @At("RETURN"))
    private void annihilationbladeex$flushRemainingPasses(GpuBufferSlice fog, CallbackInfo ci) {
        if (EngineGuiBridge.hasPendingStratumPasses()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getMainRenderTarget() != null) {
                EngineGuiBridge.flushUnexecutedPasses(mc.getMainRenderTarget());
            }
        }
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V", at = @At("RETURN"))
    private void annihilationbladeex$endGuiFrame(GpuBufferSlice fog, CallbackInfo ci) {
        EngineGuiBridge.endFrame();
    }

    @Inject(method = "close()V", at = @At("HEAD"))
    private void annihilationbladeex$onGuiRendererClose(CallbackInfo ci) {
        EngineGuiBridge.destroy();
    }

    @Unique
    private void annihilationbladeex$flushPendingMesh() {
        if (this.bufferBuilder != null) {
            this.recordMesh(this.bufferBuilder, this.previousPipeline, this.previousTextureSetup, this.previousScissorArea);
            this.bufferBuilder = null;
            this.previousPipeline = null;
            this.previousTextureSetup = null;
            this.previousScissorArea = null;
        }
    }

    @Unique
    private void annihilationbladeex$emitNodeChain(GuiRenderState.Node root) {
        for (GuiRenderState.Node node = root; node != null; node = node.up) {
            if (node.elementStates != null) {
                for (int i = 0; i < node.elementStates.size(); i++) {
                    this.addElementToMesh(node.elementStates.get(i));
                }
            }
            if (node.glyphStates != null) {
                for (int i = 0; i < node.glyphStates.size(); i++) {
                    this.addElementToMesh(node.glyphStates.get(i));
                }
            }
        }
    }

    @Unique
    private void annihilationbladeex$executeSplitDrawRange(
            Supplier<String> label,
            RenderTarget target,
            GpuBufferSlice fog,
            GpuBufferSlice dynamicTransforms,
            GpuBuffer indexBuffer,
            VertexFormat.IndexType indexType,
            int start,
            int end,
            GuiRenderState.TraverseRange range
    ) {
        if (!EngineGuiBridge.hasBoundStratumPasses(range)) {
            this.executeDrawRange(label, target, fog, dynamicTransforms, indexBuffer, indexType, start, end);
            return;
        }
        List<EngineGuiBridge.BoundStratumPass> passes = EngineGuiBridge.getBoundPasses(range);
        int cursor = start;
        for (int i = 0; i < passes.size(); i++) {
            EngineGuiBridge.BoundStratumPass entry = passes.get(i);
            if (entry.executed) {
                continue;
            }
            int split = Math.max(start, Math.min(end, entry.drawIndex));
            if (split > cursor) {
                this.executeDrawRange(label, target, fog, dynamicTransforms, indexBuffer, indexType, cursor, split);
                cursor = split;
            }
            EngineGuiBridge.executeBoundPass(entry, target);
        }
        if (cursor < end) {
            this.executeDrawRange(label, target, fog, dynamicTransforms, indexBuffer, indexType, cursor, end);
        }
    }
}
