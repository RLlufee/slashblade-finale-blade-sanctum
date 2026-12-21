package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.tesseract;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.dimension.TesseractDimension;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.spatial_fracture.TerminusSpatialFractureMeshBuilder;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.void_dominion.TerminusBlueprintField;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEffect;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePass;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.FxMath;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.CloudSuppression;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 四维超立方体空间常驻维度级渲染特效。
 * <p>
 * <ul>
 *   <li>Stage 4 全空间 6-DOF 精确 3D DDA {@code ab_tesseract_4d}：以玩家真实坐标驱动 16m³ 无限正交黑曜架构、
 *       平行时间拉丝光弦帘幕与跨维冻结的 {@link TesseractWorldSnapshot} 真实 MC 世界时间切片；</li>
 *   <li>Stage 2a/2b 共享 D24 立体前景地标：中庭正北高耸可进入的「现实归返裂隙」（{@code PART_PORTAL_RIFT}）
 *       与 18 片沿超立方体主轴缓慢失重悬浮的冷靛厚晶碎镜；</li>
 *   <li>全维零重力钻石星尘微光粒子（0 原版粒子）与支持调试命令离线预览模式。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TesseractSpaceFx extends EngineEffect {
   private static final int COL_SPATIAL_CYAN = 0x32E6FF;
   private static final int COL_PLATINUM_SILVER = 0xC8E2FF;
   private static final int COL_BP_PAPER = 0xF5FAFF;

   private final boolean debugPreviewMode;
   private final boolean forceBlueprint;
   private final Vec3 anchorCenter;
   private final Vec3 returnRiftPos;
   private final TerminusSpatialFractureMeshBuilder meshBuilder = new TerminusSpatialFractureMeshBuilder();
   private final RandomSource rng = RandomSource.create(0x4D7E55E4A7L);

   private int lastBuiltFrame = Integer.MIN_VALUE;
   private float cachedBpMix;

   public TesseractSpaceFx(boolean debugPreviewMode, boolean forceBlueprint, Vec3 anchorCenter, Vec3 returnRiftPos) {
      super(debugPreviewMode ? 600 : 2400);
      this.debugPreviewMode = debugPreviewMode;
      this.forceBlueprint = forceBlueprint;
      this.anchorCenter = anchorCenter;
      this.returnRiftPos = returnRiftPos;
   }

   public boolean isDebugPreviewMode() {
      return this.debugPreviewMode;
   }

   @Override
   public Vec3 focus() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null) {
         return mc.gameRenderer.getMainCamera().getPosition();
      }
      return this.anchorCenter;
   }

   @Override
   public double cullDistance() {
      return 100000.0;
   }

   @Override
   public float skyBudgetWeight() {
      return 1.0F;
   }

   @Override
   public void tick(ClientLevel level) {
      if (!this.debugPreviewMode) {
         if (level == null || !TesseractDimension.isTesseract(level)) {
            if (!this.isCancelling()) {
               this.beginCancelFade(12);
            }
            return;
         }
         // 只要玩家仍处于四维维度内，无限续期寿命零闪断
         this.lifetime = this.age + 240;
      }
      CloudSuppression.requestSkySuppress(6);
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      if ((this.age & 1) != 0) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      Vec3 cam = (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null)
         ? mc.gameRenderer.getMainCamera().getPosition()
         : this.anchorCenter;
      boolean bp = this.cachedBpMix > 0.5F;

      // 围绕玩家四周缓缓漂浮的 4D 零重力钻石星尘
      for (int i = 0; i < 4; i++) {
         double ox = (this.rng.nextDouble() - 0.5) * 28.0;
         double oy = (this.rng.nextDouble() - 0.5) * 18.0;
         double oz = (this.rng.nextDouble() - 0.5) * 28.0;
         int col = bp ? COL_BP_PAPER : (this.rng.nextFloat() < 0.62F ? COL_SPATIAL_CYAN : COL_PLATINUM_SILVER);
         particles.spawn(
            cam.x + ox, cam.y + oy, cam.z + oz,
            (this.rng.nextFloat() - 0.5F) * 0.014F,
            (this.rng.nextFloat() - 0.5F) * 0.018F,
            (this.rng.nextFloat() - 0.5F) * 0.014F,
            cam.x, cam.y, cam.z, 0.0F, 1.0F, 0.0F,
            0.0F, 0.048F + this.rng.nextFloat() * 0.036F, 0.25F,
            col, 2.2F, 48 + this.rng.nextInt(36),
            GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   @Override
   public boolean hasCustomGeometry() {
      return TerminusShaders.spatialGeoReady();
   }

   @Override
   public boolean hasWarpGeometry() {
      return TerminusShaders.saGeoWarp != null;
   }

   private void ensureFrameBuilt(FxFrame frame) {
      int seq = EngineManager.renderFrameSeq();
      if (this.lastBuiltFrame == seq) {
         return;
      }
      this.lastBuiltFrame = seq;

      float t = this.age(frame.partialTick);
      float inAlpha = FxMath.easeOutCubic(FxMath.window(t, 0.0F, 18.0F));
      float alpha = inAlpha * this.cancelAlpha(frame.partialTick);
      this.cachedBpMix = TerminusBlueprintField.sampleForEffect(frame.camera, this.forceBlueprint);

      this.meshBuilder.beginBuild();
      if (alpha > 0.01F) {
         // 1. 中庭正北高耸可进入的「现实归返裂隙」（与 SA 余韵入口对称呼应）
         Vector3f relRift = frame.rel(this.returnRiftPos);
         this.meshBuilder.emitCenterPortalRift(relRift, 1.55F, 4.15F, this.cachedBpMix, alpha, 17);

         // 2. 围绕观测中庭缓慢失重浮游的 18 片冷靛厚晶时间碎镜
         Vector3f relCenter = frame.rel(this.anchorCenter);
         for (int i = 0; i < 18; i++) {
            float fi = (float)i / 18.0F;
            float ang = fi * Mth.TWO_PI + t * (0.0038F + 0.0022F * (i % 3)) * ((i & 1) == 0 ? 1.0F : -1.0F);
            float rad = 5.2F + (i % 5) * 2.85F;
            float yOff = -2.2F + (i % 6) * 1.85F + Mth.sin(t * 0.025F + i * 1.1F) * 0.45F;
            Vector3f pos = new Vector3f(relCenter.x + Mth.cos(ang) * rad, relCenter.y + yOff, relCenter.z + Mth.sin(ang) * rad);

            float rA = t * 0.015F + i * 0.87F;
            float rB = t * 0.011F + i * 1.29F;
            Vector3f u = new Vector3f(Mth.cos(rA), Mth.sin(rB) * 0.35F, Mth.sin(rA)).normalize();
            Vector3f ref = new Vector3f(-Mth.sin(rB) * 0.3F, Mth.cos(rB), Mth.cos(rA) * 0.3F).normalize();
            Vector3f n = new Vector3f(u).cross(ref).normalize();
            Vector3f v = new Vector3f(n).cross(u).normalize();

            float sz = 0.42F + 0.48F * ((i * 7 % 9) / 8.0F);
            this.meshBuilder.emitFloatingMirrorShard(pos, u, v, sz, 0.78F + 0.45F * ((i % 3) * 0.5F),
               this.cachedBpMix, alpha * 0.90F, 90 + i);
         }
      }
      this.meshBuilder.finishAndUpload();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      return this.meshBuilder.renderBody(frame, ctx, this.cachedBpMix);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      return this.meshBuilder.renderHdr(frame, ctx, this.cachedBpMix);
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      return this.meshBuilder.renderWarp(frame, ctx);
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      float t = this.age(frame.partialTick);
      float env = FxMath.easeOutCubic(FxMath.window(t, 0.0F, 18.0F)) * this.cancelAlpha(frame.partialTick);
      if (env > 0.01F) {
         optics.streakStrength = Math.max(optics.streakStrength, env * 0.26F);
         optics.streakThreshold = Math.min(optics.streakThreshold, 1.45F);
         if (this.cachedBpMix > 0.5F) {
            optics.anamorphicMonochrome = true;
            optics.streakTintR = 0.96F;
            optics.streakTintG = 0.98F;
            optics.streakTintB = 1.00F;
         } else {
            optics.streakTintR = 0.22F;
            optics.streakTintG = 0.88F;
            optics.streakTintB = 1.00F;
         }
      }
   }

   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      if (!TerminusShaders.tesseract4dReady()) {
         return;
      }
      float t = this.age(frame.partialTick);
      float fade = FxMath.easeOutCubic(FxMath.window(t, 0.0F, 20.0F)) * this.cancelAlpha(frame.partialTick);
      if (fade <= 0.005F) {
         return;
      }
      float bp = TerminusBlueprintField.sampleForEffect(frame.camera, this.forceBlueprint);
      this.cachedBpMix = bp;

      // 依画质档位优雅缩放 3D DDA 穿透层数（ULTIMATE 24 层 / CINEMATIC 20 层 / BALANCED 16 层）
      int maxSteps = switch (quality.preset()) {
         case ULTIMATE -> 24;
         case CINEMATIC -> 20;
         case BALANCED -> 16;
         case FALLBACK -> 12;
         default -> 20;
      };

      TesseractWorldSnapshot snap = TesseractWorldSnapshot.INSTANCE;
      boolean hasSnap = snap.isValid();
      int snapTex = hasSnap ? snap.textureId() : 0;
      float snapFaceSz = snap.faceSize();
      float wPhase = t * 0.016F;

      // 调试预览模式以当前玩家附近锚点归零偏移，使 16m 腔室刚好包裹观察者
      double camX = this.debugPreviewMode ? (frame.camera.x - this.anchorCenter.x + 0.5) : frame.camera.x;
      double camY = this.debugPreviewMode ? (frame.camera.y - this.anchorCenter.y + 65.0) : frame.camera.y;
      double camZ = this.debugPreviewMode ? (frame.camera.z - this.anchorCenter.z + 0.5) : frame.camera.z;
      float riftX = this.debugPreviewMode ? (float)(this.returnRiftPos.x - this.anchorCenter.x + 0.5) : (float)this.returnRiftPos.x;
      float riftY = this.debugPreviewMode ? (float)(this.returnRiftPos.y - this.anchorCenter.y + 65.0) : (float)this.returnRiftPos.y;
      float riftZ = this.debugPreviewMode ? (float)(this.returnRiftPos.z - this.anchorCenter.z + 0.5) : (float)this.returnRiftPos.z;

      out.add(new EnginePass(
         EnginePass.Kind.SCENE,
         () -> TerminusShaders.tesseract4d,
         shader -> {
            shader.safeGetUniform("CamWorldPos").set((float)camX, (float)camY, (float)camZ, fade);
            shader.safeGetUniform("TesseractMeta").set(1.0F, 16.0F, wPhase, bp);
            shader.safeGetUniform("SnapshotMeta").set(hasSnap ? 1.0F : 0.0F, snapFaceSz, (float)maxSteps, this.debugPreviewMode ? 0.0F : 1.0F);
            shader.safeGetUniform("ReturnRiftPos").set(riftX, riftY, riftZ, 1.0F);
         },
         programId -> {
            if (hasSnap && snapTex != 0) {
               EnginePipeline.bindOptional2D(programId, "WorldSnapshotTex", GlGuard.WORLD_CAPTURE_UNIT, snapTex);
            }
         },
         null
      ));
   }

   @Override
   public void onRemoved() {
      this.meshBuilder.destroy();
      TesseractDimensionController.INSTANCE.onEffectRemoved(this);
   }
}
