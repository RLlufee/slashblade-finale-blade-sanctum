package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraftforge.client.ForgeHooksClient;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 能力 B2 非破坏真实世界 3D 区块空间切片单职责客户端 Mixin（Step T3 Track A）。
 * <p>
 * <ul>
 *   <li>常态下 {@link WorldSliceController#isGeometryTrackActive()} O(1) 短路返回 {@code false}，零额外开销；</li>
 *   <li>在原版渲染环境 + 高画质下触发纳刀齐斩等空间切片瞬间，仅对四大标准区块层按活跃板块执行多半空间精确裁剪与刚体置换，
 *       并配合 16³ 区块 8 角点 AABB 剔除与副 Pass 屏蔽重复 {@code ForgeHooksClient.dispatchRenderStage}；</li>
 *   <li>检测到 Embeddium / Sodium / Iris 光影包时 100% 静默让权给 Track B（高精度深度重建 3D 空间切片）。</li>
 * </ul>
 */
@Mixin(LevelRenderer.class)
public abstract class TerminusWorldSliceMixin {
   @Shadow
   protected abstract void renderChunkLayer(
      RenderType renderType, PoseStack poseStack, double camX, double camY, double camZ, Matrix4f projectionMatrix
   );

   @Unique
   private boolean annihilationblade$sliceActive;
   @Unique
   private boolean annihilationblade$blueprintActive;
   @Unique
   private boolean annihilationblade$sliceReentry;
   @Unique
   private int annihilationblade$currentSector;
   @Unique
   private RenderType annihilationblade$activeLayer;
   @Unique
   private double annihilationblade$camX;
   @Unique
   private double annihilationblade$camY;
   @Unique
   private double annihilationblade$camZ;
   @Unique
   private float annihilationblade$chunkRelX;
   @Unique
   private float annihilationblade$chunkRelY;
   @Unique
   private float annihilationblade$chunkRelZ;
   @Unique
   private boolean annihilationblade$hasChunkOffset;

   @Inject(method = "renderChunkLayer", at = @At("HEAD"), require = 0)
   private void annihilationblade$beginChunkSlicePass(
      RenderType renderType, PoseStack poseStack, double camX, double camY, double camZ, Matrix4f projectionMatrix, CallbackInfo ci
   ) {
      if (this.annihilationblade$sliceReentry) {
         this.annihilationblade$hasChunkOffset = false;
         return;
      }
      if (WorldSliceController.isSupportedChunkLayer(renderType) && WorldSliceController.isGeometryTrackActive()) {
         this.annihilationblade$sliceActive = true;
         this.annihilationblade$blueprintActive = false;
         this.annihilationblade$currentSector = 0;
         this.annihilationblade$activeLayer = renderType;
         this.annihilationblade$camX = camX;
         this.annihilationblade$camY = camY;
         this.annihilationblade$camZ = camZ;
         this.annihilationblade$hasChunkOffset = false;
      } else if (WorldSliceController.isSupportedChunkLayer(renderType) && WorldSliceController.isBlueprintTrackActive()) {
         this.annihilationblade$sliceActive = false;
         this.annihilationblade$blueprintActive = true;
         this.annihilationblade$activeLayer = renderType;
         this.annihilationblade$camX = camX;
         this.annihilationblade$camY = camY;
         this.annihilationblade$camZ = camZ;
         this.annihilationblade$hasChunkOffset = false;
      } else {
         this.annihilationblade$sliceActive = false;
         this.annihilationblade$blueprintActive = false;
      }
   }

   @Redirect(
      method = "renderChunkLayer",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;getShader()Lnet/minecraft/client/renderer/ShaderInstance;"),
      require = 0
   )
   private ShaderInstance annihilationblade$swapChunkSliceShader() {
      if (this.annihilationblade$sliceActive) {
         ShaderInstance sliceShader = WorldSliceController.prepareChunkShaderForSector(
            this.annihilationblade$activeLayer,
            this.annihilationblade$camX,
            this.annihilationblade$camY,
            this.annihilationblade$camZ,
            this.annihilationblade$currentSector
         );
         if (sliceShader != null) {
            return sliceShader;
         }
      } else if (this.annihilationblade$blueprintActive) {
         ShaderInstance bpShader = WorldSliceController.prepareBlueprintChunkShader(
            this.annihilationblade$activeLayer,
            this.annihilationblade$camX,
            this.annihilationblade$camY,
            this.annihilationblade$camZ
         );
         if (bpShader != null) {
            return bpShader;
         }
      }
      return RenderSystem.getShader();
   }

   @Redirect(
      method = "renderChunkLayer",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/shaders/Uniform;set(FFF)V", ordinal = 0),
      require = 0
   )
   private void annihilationblade$captureChunkOffset(Uniform uniform, float rx, float ry, float rz) {
      if (this.annihilationblade$sliceActive) {
         this.annihilationblade$chunkRelX = rx;
         this.annihilationblade$chunkRelY = ry;
         this.annihilationblade$chunkRelZ = rz;
         this.annihilationblade$hasChunkOffset = true;
      }
      uniform.set(rx, ry, rz);
   }

   @Redirect(
      method = "renderChunkLayer",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexBuffer;draw()V"),
      require = 0
   )
   private void annihilationblade$drawChunkIfInSector(VertexBuffer buffer) {
      if (this.annihilationblade$sliceActive && this.annihilationblade$hasChunkOffset) {
         if (!WorldSliceController.shouldDrawChunkForSector(
            this.annihilationblade$chunkRelX,
            this.annihilationblade$chunkRelY,
            this.annihilationblade$chunkRelZ,
            this.annihilationblade$currentSector
         )) {
            return;
         }
      }
      buffer.draw();
   }

   @Redirect(
      method = "renderChunkLayer",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraftforge/client/ForgeHooksClient;dispatchRenderStage(Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/LevelRenderer;Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;ILnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;)V",
         remap = false
      ),
      require = 0
   )
   private void annihilationblade$guardForgeRenderStage(
      RenderType renderType, LevelRenderer levelRenderer, PoseStack poseStack, Matrix4f projectionMatrix, int ticks, Camera camera, Frustum frustum
   ) {
      // 副板块重入 Pass 严禁重复触发 Forge RenderLevelStageEvent，保证事件严格每层仅派发一次
      if (!this.annihilationblade$sliceReentry) {
         ForgeHooksClient.dispatchRenderStage(renderType, levelRenderer, poseStack, projectionMatrix, ticks, camera, frustum);
      }
   }

   @Inject(method = "renderChunkLayer", at = @At("RETURN"), require = 0)
   private void annihilationblade$finishChunkSlicePasses(
      RenderType renderType, PoseStack poseStack, double camX, double camY, double camZ, Matrix4f projectionMatrix, CallbackInfo ci
   ) {
      if (this.annihilationblade$sliceReentry) {
         return;
      }
      if (this.annihilationblade$blueprintActive) {
         this.annihilationblade$blueprintActive = false;
         this.annihilationblade$activeLayer = null;
         return;
      }
      if (!this.annihilationblade$sliceActive) {
         return;
      }
      int totalSectors = WorldSliceController.sectorCount();
      if (totalSectors > 1) {
         this.annihilationblade$sliceReentry = true;
         try {
            for (int s = 1; s < totalSectors; s++) {
               this.annihilationblade$currentSector = s;
               this.renderChunkLayer(renderType, poseStack, camX, camY, camZ, projectionMatrix);
            }
         } finally {
            this.annihilationblade$sliceReentry = false;
            this.annihilationblade$sliceActive = false;
            this.annihilationblade$currentSector = 0;
            this.annihilationblade$activeLayer = null;
         }
      } else {
         this.annihilationblade$sliceActive = false;
         this.annihilationblade$activeLayer = null;
      }
   }
}
