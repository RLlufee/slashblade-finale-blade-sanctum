package QWQ.QingYi.annihilationblade.annihilation_blade.render.spatial_fracture;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.void_dominion.TerminusBlueprintField;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.EngineEffect;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePass;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SA 独立可配置空间余韵（Step T5 · 默认 30s，支持 0 ~ 60s 配置，最多 2 座并发）。
 * <p>
 * 彻底解耦于 SA 本体 600t（30s）总轴：在 {@code t = 576t} 由 {@link TerminusSpatialFractureFx} 无缝交接生成，
 * 以极低开销持续维持“大招过后整个空间仍未愈合”的宏大仪式感：
 * <ul>
 *   <li>Stage 2e 天空碎裂镜穹（由外向内缓慢拉链缝合，最终丝滑还回原版晴空）；</li>
 *   <li>Stage 4 地面无底深渊星裂地疤（缓慢向爆心拉链收缩合拢）；</li>
 *   <li>14 片失重漂浮旋转的 3D 厚晶五边形折射碎镜 + 爆心高耸可进入主空间裂隙（{@code PART_PORTAL_RIFT}，直接为 Step T5.5 预留锚点）；</li>
 *   <li>零散星尘微光粒子 + 尾声晶钟缝合音效。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSpatialAftermathFx extends EngineEffect {
   private static final int MAX_CONCURRENT = 2;
   private static final List<TerminusSpatialAftermathFx> ACTIVE = new ArrayList<>(4);

   private final Vec3 center;
   private final double groundY;
   private final float radius;
   private final float visualScale;
   private final float seed01;
   private final boolean openSky;
   private final boolean debugForceBlueprint;
   private final RandomSource rng;
   private final TerminusSpatialFractureMeshBuilder meshBuilder = new TerminusSpatialFractureMeshBuilder();

   private int lastBuiltFrame = Integer.MIN_VALUE;
   private float cachedBpMix;
   private boolean droneStarted;
   private boolean sealChimePlayed;

   private TerminusSpatialAftermathFx(
      Vec3 center,
      double groundY,
      float radius,
      float visualScale,
      long seed,
      boolean openSky,
      boolean debugForceBlueprint,
      int durationTicks
   ) {
      super(Math.max(40, durationTicks));
      this.center = center;
      this.groundY = groundY;
      this.radius = Mth.clamp(radius, 12.0F, 128.0F);
      this.visualScale = Mth.clamp(visualScale, 0.45F, 2.2F);
      this.seed01 = (float)((seed & 0xFFFFL) / 65535.0);
      this.openSky = openSky;
      this.debugForceBlueprint = debugForceBlueprint;
      this.rng = RandomSource.create(seed ^ 0x41465445524D4154L);
   }

   /** 生成独立空间余韵（按配置 {@code saAftermathSeconds} 决定寿命，超出 2 座并发上限时自动平滑淡出最旧一座）。 */
   public static void spawn(
      Vec3 center,
      double groundY,
      float radius,
      float visualScale,
      long seed,
      boolean openSky,
      boolean debugForceBlueprint,
      float overrideSeconds
   ) {
      float sec = overrideSeconds >= 0.0F ? overrideSeconds : TerminusConfigSnapshot.current().saAftermathSeconds();
      if (sec < 0.5F) {
         return;
      }
      int ticks = Math.max(40, Math.min(1200, Math.round(sec * 20.0F)));
      ACTIVE.removeIf(fx -> fx.finished());
      while (ACTIVE.size() >= MAX_CONCURRENT) {
         TerminusSpatialAftermathFx oldest = ACTIVE.remove(0);
         oldest.beginCancelFade(24);
      }
      TerminusSpatialAftermathFx created = new TerminusSpatialAftermathFx(
         center, groundY, radius, visualScale, seed, openSky, debugForceBlueprint, ticks
      );
      ACTIVE.add(created);
      EngineManager.add(created);
   }

   public static void clearActiveList() {
      ACTIVE.clear();
   }

   public static int activeCount() {
      ACTIVE.removeIf(EngineEffect::finished);
      return ACTIVE.size();
   }

   @Override
   public Vec3 focus() {
      return this.center;
   }

   @Override
   public double cullDistance() {
      return 280.0;
   }

   @Override
   public float skyBudgetWeight() {
      return this.openSky ? 0.35F : 0.0F;
   }

   @Override
   public void tick(ClientLevel level) {
      float prog = Mth.clamp((float)this.age / Math.max(1.0F, (float)this.lifetime), 0.0F, 1.0F);
      Minecraft mc = Minecraft.getInstance();
      float distAtt = computeDistanceAttenuation(mc, this.center);
      if (!this.droneStarted && this.age >= 2) {
         this.droneStarted = true;
         TerminusSpatialAudioDirector.startAftermathDrone(distAtt);
      }
      if (!this.sealChimePlayed && prog >= 0.90F) {
         this.sealChimePlayed = true;
         TerminusSpatialAudioDirector.playAftermathSealChime(this.center, distAtt);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      float prog = Mth.clamp((float)this.age / Math.max(1.0F, (float)this.lifetime), 0.0F, 1.0F);
      if (prog > 0.94F || (this.age & 1) != 0) {
         return;
      }
      boolean bp = this.cachedBpMix > 0.5F;
      float remain = 1.0F - prog;
      for (int i = 0; i < 3; i++) {
         float ang = this.rng.nextFloat() * Mth.TWO_PI;
         float r = (1.5F + this.rng.nextFloat() * this.radius * 0.45F) * (0.35F + 0.65F * remain);
         double px = this.center.x + Mth.cos(ang) * r;
         double py = this.groundY + 0.35 + this.rng.nextFloat() * 4.5;
         double pz = this.center.z + Mth.sin(ang) * r;
         int col = bp ? TerminusSpatialCannonAndParticles.COL_BP_PAPER
            : (this.rng.nextFloat() < 0.65F ? TerminusSpatialCannonAndParticles.COL_SPATIAL_CYAN : TerminusSpatialCannonAndParticles.COL_PLATINUM_SILVER);
         particles.spawn(px, py, pz,
            (this.rng.nextFloat() - 0.5F) * 0.025F, 0.028F + this.rng.nextFloat() * 0.032F, (this.rng.nextFloat() - 0.5F) * 0.025F,
            this.center.x, this.center.y, this.center.z, 0.0F, 1.0F, 0.0F,
            0.0F, 0.065F * this.visualScale, 0.3F, col, 2.8F * remain, 32 + this.rng.nextInt(26),
            GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL);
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
      float prog = Mth.clamp(t / Math.max(1.0F, (float)this.lifetime), 0.0F, 1.0F);
      float inA = FxMath.easeOutCubic(FxMath.window(t, 0.0F, 18.0F));
      float outA = 1.0F - FxMath.easeInQuad(FxMath.window(prog, 0.80F, 1.0F));
      float alpha = inA * outA * this.cancelAlpha(frame.partialTick);
      this.cachedBpMix = TerminusBlueprintField.sampleForEffect(this.center, this.debugForceBlueprint);

      this.meshBuilder.beginBuild();
      if (alpha > 0.01F) {
         Vector3f relCenter = frame.rel(this.center);
         int baseSeed = Math.round(this.seed01 * 200.0F) & 0xFF;

         // 1. 中心高耸可进入主空间裂隙（Step T5.5 四维超立方体空间入口，双端开关与时长同步收束）
         boolean showPortalRift = TerminusConfigSnapshot.current().fractureInteriorEnabled()
            && Boolean.TRUE.equals(ModConfig.COMMON.annihilationBlade.spatialFracture.tesseractPortalEnabled.getValue());
         double serverPortalSec = ModConfig.COMMON.annihilationBlade.spatialFracture.tesseractPortalDurationSeconds.getValue();
         float portalLifeTicks = (showPortalRift && Double.isFinite(serverPortalSec) && serverPortalSec >= 0.5)
            ? Math.min((float)this.lifetime, (float)(serverPortalSec * 20.0))
            : 0.0F;
         float portalProg = portalLifeTicks > 1.0F ? Mth.clamp(t / portalLifeTicks, 0.0F, 1.0F) : 1.0F;
         float riftScale = portalLifeTicks > 1.0F
            ? Mth.clamp(1.0F - FxMath.easeInQuad(FxMath.window(portalProg, 0.78F, 1.0F)), 0.0F, 1.0F)
            : 0.0F;
         if (riftScale > 0.03F) {
            Vector3f portalPos = new Vector3f(relCenter.x, (float)(this.groundY - frame.camera.y) + 2.8F * this.visualScale, relCenter.z);
            this.meshBuilder.emitCenterPortalRift(portalPos,
               1.45F * this.visualScale * riftScale, 3.95F * this.visualScale * riftScale,
               this.cachedBpMix, alpha, baseSeed + 5);
         }

         // 2. 24 片遍布全域 44m 失重悬浮旋转的 3D 厚晶五边形碎镜片
         float shrink = 1.0F - prog * 0.58F;
         float orbitR = Mth.clamp(this.radius * 0.68F, 6.5F, 44.0F) * (0.35F + 0.65F * shrink);
         for (int i = 0; i < 24; i++) {
            float fi = (float)i / 24.0F;
            float ang = fi * Mth.TWO_PI + t * (0.006F + 0.005F * (i % 3)) * ((i & 1) == 0 ? 1.0F : -1.0F) + this.seed01 * 6.28F;
            float rad = orbitR * (0.16F + 0.90F * ((i * 19 % 13) / 12.0F));
            float y = (float)(this.groundY - frame.camera.y) + 1.5F + (i % 6) * 1.45F + Mth.sin(t * 0.038F + i) * 0.42F;
            Vector3f pos = new Vector3f(relCenter.x + Mth.cos(ang) * rad, y, relCenter.z + Mth.sin(ang) * rad);

            float rA = t * 0.022F + i * 0.91F;
            float rB = t * 0.015F + i * 1.37F;
            Vector3f u = new Vector3f(Mth.cos(rA), Mth.sin(rB) * 0.4F, Mth.sin(rA)).normalize();
            Vector3f ref = new Vector3f(-Mth.sin(rB) * 0.3F, Mth.cos(rB), Mth.cos(rA) * 0.3F).normalize();
            Vector3f n = new Vector3f(u).cross(ref).normalize();
            Vector3f v = new Vector3f(n).cross(u).normalize();

            float sz = (0.48F + 0.72F * ((i * 7 % 9) / 8.0F)) * this.visualScale * shrink;
            this.meshBuilder.emitFloatingMirrorShard(pos, u, v, sz, 0.72F + 0.55F * ((i % 3) * 0.5F),
               this.cachedBpMix, alpha * 0.88F, baseSeed + 40 + i);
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
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      float t = this.age(frame.partialTick);
      float prog = Mth.clamp(t / Math.max(1.0F, (float)this.lifetime), 0.0F, 1.0F);
      float env = FxMath.easeOutCubic(FxMath.window(t, 0.0F, 16.0F))
         * (1.0F - FxMath.easeInQuad(FxMath.window(prog, 0.84F, 1.0F)))
         * this.cancelAlpha(frame.partialTick);
      if (env <= 0.01F) {
         return;
      }
      float bp = TerminusBlueprintField.sampleForEffect(this.center, this.debugForceBlueprint);
      this.cachedBpMix = bp;

      // Stage 2e：缓慢拉链愈合的天空碎裂镜穹（露天维开启）
      if (this.openSky) {
         float heal = FxMath.easeInOutCubic(prog);
         EnginePass skyPass = TerminusSkyFracturePass.buildPass(
            frame, this.center, env * (1.0F - prog * 0.45F), 0.76F, heal, 0.0F, bp, this.seed01, 0.42F
         );
         if (skyPass != null) {
            out.add(skyPass);
         }
      }

      // Stage 4：缓慢缝合的地面无底深渊星裂地疤
      if (TerminusShaders.spatialWorldShatterReady()) {
         Vector3f relC = frame.rel(this.center);
         float relGroundY = (float)(this.groundY - frame.camera.y);
         float scarHeal = FxMath.easeInOutCubic(prog);
         out.add(new EnginePass(
            EnginePass.Kind.SCENE,
            () -> TerminusShaders.saWorldShatter,
            shader -> {
               shader.safeGetUniform("CenterRad").set(relC.x, relC.y, relC.z, this.radius);
               shader.safeGetUniform("GroundMeta").set(relGroundY, 0.0F, env * 0.92F, scarHeal);
               shader.safeGetUniform("ShatterMeta").set(0.0F, env * 0.14F, bp, 1.0F);
               shader.safeGetUniform("ShockMeta").set(0.0F, 0.0F, 0.0F, this.seed01);
            },
            null,
            null
         ));
      }
   }

   @Override
   public void onRemoved() {
      ACTIVE.remove(this);
      this.meshBuilder.destroy();
      if (ACTIVE.isEmpty()) {
         TerminusSpatialAudioDirector.stopAftermathDrone();
      }
   }

   private static float computeDistanceAttenuation(Minecraft mc, Vec3 pos) {
      if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
         return 0.7F;
      }
      double d = mc.gameRenderer.getMainCamera().getPosition().distanceTo(pos);
      return Mth.clamp((float)(1.0 - d / 96.0), 0.0F, 1.0F);
   }
}
