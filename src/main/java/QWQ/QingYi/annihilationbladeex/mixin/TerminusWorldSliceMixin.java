package QWQ.QingYi.annihilationbladeex.mixin;

import QWQ.QingYi.annihilationbladeex.render_engine.world.WorldSliceController;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.neoforged.neoforge.client.ClientHooks;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 非破坏真实世界 3D 区块空间切片单职责客户端 Mixin（Track A，1.21.1 {@code renderSectionLayer} 适配版）。
 * <p>
 * <ul>
 *   <li>常态下 {@link WorldSliceController#isGeometryTrackActive} O(1) 短路返回 {@code false}，零额外开销；</li>
 *   <li>在原版渲染环境 + 高画质下触发纳刀齐斩等空间切片瞬间，仅对四大标准区块层按活跃板块执行多半空间精确裁剪与刚体置换，
 *       并配合 16³ 区块 8 角点 AABB 剔除与副 Pass 屏蔽重复 {@code ClientHooks.dispatchRenderStage}；</li>
 *   <li>检测到 Sodium / Embeddium / Iris 光影包时由 {@link AnnihilationMixinPlugin} 与运行期双保险静默让权给 Track B。</li>
 * </ul>
 */
@Mixin(LevelRenderer.class)
public abstract class TerminusWorldSliceMixin {
   @Shadow
   private void renderSectionLayer(
      RenderType renderType, double camX, double camY, double camZ, Matrix4f modelViewMatrix, Matrix4f projectionMatrix
   ) {
      throw new AssertionError();
   }

   @Unique
   private boolean annihilationbladeex$sliceActive;
   @Unique
   private boolean annihilationbladeex$blueprintActive;
   @Unique
   private boolean annihilationbladeex$sliceReentry;
   @Unique
   private int annihilationbladeex$currentSector;
   @Unique
   private RenderType annihilationbladeex$activeLayer;
   @Unique
   private double annihilationbladeex$camX;
   @Unique
   private double annihilationbladeex$camY;
   @Unique
   private double annihilationbladeex$camZ;
   @Unique
   private float annihilationbladeex$chunkRelX;
   @Unique
   private float annihilationbladeex$chunkRelY;
   @Unique
   private float annihilationbladeex$chunkRelZ;
   @Unique
   private boolean annihilationbladeex$hasChunkOffset;

   @Inject(method = "renderSectionLayer", at = @At("HEAD"), require = 0)
   private void annihilationbladeex$beginChunkSlicePass(
      RenderType renderType, double camX, double camY, double camZ, Matrix4f modelViewMatrix, Matrix4f projectionMatrix, CallbackInfo ci
   ) {
      if (this.annihilationbladeex$sliceReentry) {
         this.annihilationbladeex$hasChunkOffset = false;
         return;
      }
      if (WorldSliceController.isSupportedChunkLayer(renderType) && WorldSliceController.isGeometryTrackActive()) {
         this.annihilationbladeex$sliceActive = true;
         this.annihilationbladeex$blueprintActive = false;
         this.annihilationbladeex$currentSector = 0;
         this.annihilationbladeex$activeLayer = renderType;
         this.annihilationbladeex$camX = camX;
         this.annihilationbladeex$camY = camY;
         this.annihilationbladeex$camZ = camZ;
         this.annihilationbladeex$hasChunkOffset = false;
      } else if (WorldSliceController.isSupportedChunkLayer(renderType) && WorldSliceController.isBlueprintTrackActive()) {
         this.annihilationbladeex$sliceActive = false;
         this.annihilationbladeex$blueprintActive = true;
         this.annihilationbladeex$activeLayer = renderType;
         this.annihilationbladeex$camX = camX;
         this.annihilationbladeex$camY = camY;
         this.annihilationbladeex$camZ = camZ;
         this.annihilationbladeex$hasChunkOffset = false;
      } else {
         this.annihilationbladeex$sliceActive = false;
         this.annihilationbladeex$blueprintActive = false;
      }
   }

   @Redirect(
      method = "renderSectionLayer",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;getShader()Lnet/minecraft/client/renderer/ShaderInstance;"),
      require = 0
   )
   private ShaderInstance annihilationbladeex$swapChunkSliceShader() {
      if (this.annihilationbladeex$sliceActive) {
         ShaderInstance sliceShader = WorldSliceController.prepareChunkShaderForSector(
            this.annihilationbladeex$activeLayer,
            this.annihilationbladeex$camX,
            this.annihilationbladeex$camY,
            this.annihilationbladeex$camZ,
            this.annihilationbladeex$currentSector
         );
         if (sliceShader != null) {
            return sliceShader;
         }
      } else if (this.annihilationbladeex$blueprintActive) {
         ShaderInstance bpShader = WorldSliceController.prepareBlueprintChunkShader(
            this.annihilationbladeex$activeLayer,
            this.annihilationbladeex$camX,
            this.annihilationbladeex$camY,
            this.annihilationbladeex$camZ
         );
         if (bpShader != null) {
            return bpShader;
         }
      }
      return RenderSystem.getShader();
   }

   @Redirect(
      method = "renderSectionLayer",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/shaders/Uniform;set(FFF)V", ordinal = 0),
      require = 0
   )
   private void annihilationbladeex$captureChunkOffset(Uniform uniform, float rx, float ry, float rz) {
      if (this.annihilationbladeex$sliceActive) {
         this.annihilationbladeex$chunkRelX = rx;
         this.annihilationbladeex$chunkRelY = ry;
         this.annihilationbladeex$chunkRelZ = rz;
         this.annihilationbladeex$hasChunkOffset = true;
      }
      uniform.set(rx, ry, rz);
   }

   @Redirect(
      method = "renderSectionLayer",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexBuffer;draw()V"),
      require = 0
   )
   private void annihilationbladeex$drawChunkIfInSector(VertexBuffer buffer) {
      if (this.annihilationbladeex$sliceActive && this.annihilationbladeex$hasChunkOffset) {
         if (!WorldSliceController.shouldDrawChunkForSector(
            this.annihilationbladeex$chunkRelX,
            this.annihilationbladeex$chunkRelY,
            this.annihilationbladeex$chunkRelZ,
            this.annihilationbladeex$currentSector
         )) {
            return;
         }
      }
      buffer.draw();
   }

   @Redirect(
      method = "renderSectionLayer",
      at = @At(
         value = "INVOKE",
         target = "Lnet/neoforged/neoforge/client/ClientHooks;dispatchRenderStage(Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/LevelRenderer;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;ILnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;)V",
         remap = false
      ),
      require = 0
   )
   private void annihilationbladeex$guardNeoForgeRenderStage(
      RenderType renderType, LevelRenderer levelRenderer, Matrix4f modelViewMatrix, Matrix4f projectionMatrix, int ticks, Camera camera, Frustum frustum
   ) {
      // 副板块重入 Pass 严禁重复触发 NeoForge RenderLevelStageEvent，保证事件严格每层仅派发一次
      if (!this.annihilationbladeex$sliceReentry) {
         ClientHooks.dispatchRenderStage(renderType, levelRenderer, modelViewMatrix, projectionMatrix, ticks, camera, frustum);
      }
   }

   @Inject(method = "renderSectionLayer", at = @At("RETURN"), require = 0)
   private void annihilationbladeex$finishChunkSlicePasses(
      RenderType renderType, double camX, double camY, double camZ, Matrix4f modelViewMatrix, Matrix4f projectionMatrix, CallbackInfo ci
   ) {
      if (this.annihilationbladeex$sliceReentry) {
         return;
      }
      if (this.annihilationbladeex$blueprintActive) {
         this.annihilationbladeex$blueprintActive = false;
         this.annihilationbladeex$activeLayer = null;
         return;
      }
      if (!this.annihilationbladeex$sliceActive) {
         return;
      }
      int totalSectors = WorldSliceController.sectorCount();
      if (totalSectors > 1) {
         this.annihilationbladeex$sliceReentry = true;
         try {
            for (int s = 1; s < totalSectors; s++) {
               this.annihilationbladeex$currentSector = s;
               this.renderSectionLayer(renderType, camX, camY, camZ, modelViewMatrix, projectionMatrix);
            }
         } finally {
            this.annihilationbladeex$sliceReentry = false;
            this.annihilationbladeex$sliceActive = false;
            this.annihilationbladeex$currentSector = 0;
            this.annihilationbladeex$activeLayer = null;
         }
      } else {
         this.annihilationbladeex$sliceActive = false;
         this.annihilationbladeex$activeLayer = null;
      }
   }
}
