package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallAtmosphereEmitter;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonVfxOverlay;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallWingStormVfx;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexBuffer.Usage;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.Collection;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL13;

/**
 * 魔龙夜陨常驻奇观高空墨云天帛、3D 雷脉丝带、Stage 2b 热浪折射与破封爆发编舞器。
 * <p>
 * 仅在玩家背后高空外域与双翼外侧生成宏阔水墨龙云天帛（避开正面与胸腹视野），
 * 并驱动 {@link RibbonParticles} 灵脉连线、独立 VBO Stage 2b 热浪折射与 Z 键破封雷暴爆发。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallPresenceAuraChoreographer {
   private static final int MAX_PLAYERS = NightfallPresenceVfxBridge.MAX_VFX_PLAYERS;
   private static final int ARCH_PTS = 40;
   private static final float TAU = (float)(Math.PI * 2.0D);

   private static final float[] SCRATCH_X = new float[ARCH_PTS];
   private static final float[] SCRATCH_Y = new float[ARCH_PTS];
   private static final float[] SCRATCH_Z = new float[ARCH_PTS];
   private static final Vector3f TMP_OUT = new Vector3f();
   private static final Vector3f TMP_SWEEP = new Vector3f();

   private final BufferBuilder warpBuilder = new BufferBuilder(16384);
   @Nullable private VertexBuffer warpVbo;
   private int lastWarpVerts;

   private static int opticsBurstTicks;
   private static float opticsBurstForm01;
   private static int rngState = 0x62A1F31D;

   NightfallPresenceAuraChoreographer() {
   }

   static void clearStaticState() {
      opticsBurstTicks = 0;
      opticsBurstForm01 = 0.0F;
   }

   static void tickStaticState() {
      if (opticsBurstTicks > 0) {
         opticsBurstTicks--;
      }
   }

   /** 供大尺度巨构共用的矿洞深度收拢曲线（开阔 cl=1.0 全释放，矿洞 cl=0.42 压缩至约 0.56 倍）。 */
   static float grandRadialScale(float cl, float mount) {
      float t = Mth.clamp((cl - 0.35F) / 0.65F, 0.0F, 1.0F);
      return Mth.lerp(t, 0.38F, 1.00F) * (1.0F - 0.18F * mount);
   }

   /** 供大尺度巨构共用的垂直高度收拢曲线（开阔 cl=1.0 全释放，矿洞 cl=0.42 压缩至约 0.52 倍）。 */
   static float grandHeightScale(float cl, float mount) {
      float t = Mth.clamp((cl - 0.35F) / 0.65F, 0.0F, 1.0F);
      return Mth.lerp(t, 0.44F, 1.00F) * (1.0F - 0.14F * mount);
   }

   /**
    * 每渲染帧向水墨绸带覆盖层提交位于玩家背后高空的大跨度墨云天帛。
    * <p>
    * 几何位于玩家背侧外域（局部 Z 恒为负值），不横切玩家胸前或正脸区域。
    */
   void submitFrameHelices(FxFrame frame, Collection<NightfallPresenceController.TrackedEntry> entries, float cfgAlpha) {
      if (frame == null || entries == null || entries.isEmpty() || cfgAlpha <= 0.05F) {
         return;
      }
      int processed = 0;
      float dominantForm = -1.0F;
      boolean anyCombat = false;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (processed >= MAX_PLAYERS) {
            break;
         }
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive() || entry.simplifiedLod) {
            continue;
         }
         NightfallPresencePhysics p = entry.physics;
         float eff = p.effectiveAlpha() * cfgAlpha;
         if (eff <= 0.10F) {
            continue;
         }
         float w0 = p.sealedFormWeight();
         float w1 = p.awakenedFormWeight();
         if (w1 > 0.18F) {
            submitForm2BackCloudCanopy(frame, entry, p, eff * w1);
            dominantForm = Math.max(dominantForm, 0.50F);
            anyCombat |= p.combatSpring.value > 0.35F;
            processed++;
         } else if (w0 > 0.18F) {
            submitForm1BackAbyssCanopy(frame, entry, p, eff * w0);
            if (dominantForm < 0.0F) {
               dominantForm = 0.0F;
            }
            anyCombat |= p.combatSpring.value > 0.35F;
            processed++;
         }
      }
      if (dominantForm >= 0.0F) {
         NightfallDragonVfxOverlay.INSTANCE.setPresenceDominantForm(dominantForm, anyCombat);
      }
   }

   private static void submitForm2BackCloudCanopy(
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      NightfallPresencePhysics p,
      float strength
   ) {
      NightfallPresenceSpecs.BackBasis b = p.basis;
      float cl = p.clearance();
      float rScale = grandRadialScale(cl, p.mountFactor());
      float hScale = grandHeightScale(cl, p.mountFactor());
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float f5Vis = p.f5NearFadeVis();
      float f5Alpha = f5Vis * f5Vis;
      float widthScale = (0.58F + 0.42F * f5Vis) * (0.62F + 0.38F * rScale);
      float t = p.periodicTimeSec();
      float spd = combat > 0.35F ? 0.94F : 0.62F;

      NightfallPresenceVfxBridge.PlayerAnchorSlot slot = NightfallPresenceVfxBridge.findPlayerSlot(entry.entityId);
      double hcx;
      double hcy;
      double hcz;
      float haloR;
      if (slot != null && slot.hasRecentForm2Halo()) {
         hcx = slot.haloCx - frame.camera.x;
         hcy = slot.haloCy - frame.camera.y;
         hcz = slot.haloCz - frame.camera.z;
         haloR = Math.max(0.85F, slot.haloRadius);
      } else {
         hcx = (b.feetX - frame.camera.x) - b.forward.x * (1.05F * rScale) + b.up.x * (2.48F * hScale);
         hcy = (b.feetY - frame.camera.y) - b.forward.y * (1.05F * rScale) + b.up.y * (2.48F * hScale);
         hcz = (b.feetZ - frame.camera.z) - b.forward.z * (1.05F * rScale) + b.up.z * (2.48F * hScale);
         haloR = 1.65F * rScale;
      }

      // 1. 穹顶主墨云天帛：高跨巨天轮顶部外域（总展宽 5.4~6.4m，高度 2.3~5.3m），背置不入正面
      for (int layer = 0; layer < 2; layer++) {
         float spanHalf = (layer == 0 ? 3.10F : 2.65F) * rScale;
         float crownLift = (layer == 0 ? 1.55F : 0.92F) * hScale;
         float backDepth = (layer == 0 ? -0.45F : -0.82F) * rScale;
         float wavePhase = t * (layer == 0 ? 2.6F : -2.2F) + layer * 1.9F + (entry.entityId & 7) * 0.37F;
         for (int i = 0; i < ARCH_PTS; i++) {
            float u = i / (float)(ARCH_PTS - 1);
            float s = (u - 0.5F) * 2.0F;
            float arch = 1.0F - s * s;
            float wingSweep = Mth.sin(s * 1.45F) * spanHalf;
            float rippleY = Mth.sin(u * 5.8F - wavePhase) * (0.20F + 0.12F * combat) * (0.45F + 0.55F * arch);
            float lx = wingSweep;
            float ly = crownLift * (0.35F + 0.85F * arch) - (1.0F - arch) * (0.65F * hScale) + rippleY;
            float lz = backDepth - arch * (0.42F * rScale) - Math.abs(s) * (0.35F * rScale);
            SCRATCH_X[i] = (float)(hcx + b.left.x * lx + b.up.x * ly + b.forward.x * lz);
            SCRATCH_Y[i] = (float)(hcy + b.left.y * lx + b.up.y * ly + b.forward.y * lz);
            SCRATCH_Z[i] = (float)(hcz + b.left.z * lx + b.up.z * ly + b.forward.z * lz);
         }
         float goldBias = (layer == 0) ? 0.92F : 0.14F;
         float halfW = (layer == 0 ? 0.185F : 0.155F) * widthScale;
         float alpha = (layer == 0 ? 0.82F : 0.76F) * strength * f5Alpha;
         NightfallDragonVfxOverlay.INSTANCE.submitCustomRibbonRel(
            SCRATCH_X, SCRATCH_Y, SCRATCH_Z, ARCH_PTS,
            halfW, 0.50F, goldBias, spd, alpha, layer == 0 ? 0.19F : 0.67F
         );
      }

      // 2. 左右双翼外掠墨云长卷：从天轮两侧向外下翻卷舒展，与十二巨剑羽阵形成呼应
      for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
         float side = (sideIdx == 0) ? 1.0F : -1.0F;
         float goldBias = (sideIdx == 0) ? 0.12F : 0.95F;
         for (int i = 0; i < ARCH_PTS; i++) {
            float u = i / (float)(ARCH_PTS - 1);
            float bell = Mth.sin(u * Mth.PI);
            float lx = side * (haloR * 0.82F + u * 2.15F * rScale);
            float ly = (0.32F - u * 1.42F) * hScale + Mth.sin(u * 4.6F - t * 2.9F + sideIdx * 1.7F) * 0.18F * bell;
            float lz = -(0.28F + u * 0.72F + bell * 0.26F) * rScale;
            SCRATCH_X[i] = (float)(hcx + b.left.x * lx + b.up.x * ly + b.forward.x * lz);
            SCRATCH_Y[i] = (float)(hcy + b.left.y * lx + b.up.y * ly + b.forward.y * lz);
            SCRATCH_Z[i] = (float)(hcz + b.left.z * lx + b.up.z * ly + b.forward.z * lz);
         }
         NightfallDragonVfxOverlay.INSTANCE.submitCustomRibbonRel(
            SCRATCH_X, SCRATCH_Y, SCRATCH_Z, ARCH_PTS,
            0.150F * widthScale, 0.50F, goldBias, spd * 1.06F, 0.74F * strength * f5Alpha, sideIdx == 0 ? 0.31F : 0.83F
         );
      }
   }

   private static void submitForm1BackAbyssCanopy(
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      NightfallPresencePhysics p,
      float strength
   ) {
      NightfallPresenceSpecs.BackBasis b = p.basis;
      float cl = p.clearance();
      float rScale = grandRadialScale(cl, p.mountFactor());
      float hScale = grandHeightScale(cl, p.mountFactor());
      float struggle = Math.max(Mth.clamp(p.combatSpring.value, 0.0F, 1.0F), p.strugglePulse());
      float f5Vis = p.f5NearFadeVis();
      float f5Alpha = f5Vis * f5Vis;
      float widthScale = (0.60F + 0.40F * f5Vis) * (0.64F + 0.36F * rScale);
      float t = p.periodicTimeSec();
      float spd = 0.52F + 0.44F * struggle;

      NightfallPresenceVfxBridge.PlayerAnchorSlot slot = NightfallPresenceVfxBridge.findPlayerSlot(entry.entityId);
      double rcx;
      double rcy;
      double rcz;
      float ringR;
      if (slot != null && slot.hasRecentForm1Anchor()) {
         rcx = slot.f1RingCx - frame.camera.x;
         rcy = slot.f1RingCy - frame.camera.y;
         rcz = slot.f1RingCz - frame.camera.z;
         ringR = Math.max(0.75F, slot.f1RingR);
      } else {
         rcx = (b.feetX - frame.camera.x) - b.forward.x * (0.92F * rScale) + b.up.x * (2.18F * hScale);
         rcy = (b.feetY - frame.camera.y) - b.forward.y * (0.92F * rScale) + b.up.y * (2.18F * hScale);
         rcz = (b.feetZ - frame.camera.z) - b.forward.z * (0.92F * rScale) + b.up.z * (2.18F * hScale);
         ringR = 1.52F * rScale;
      }

      // 一态背后双股冷紫黑墨锁渊天帛（全部置于背侧外域，form01=0.0F、goldBias=0.0F，0% 暖金）
      for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
         float side = (sideIdx == 0) ? 1.0F : -1.0F;
         for (int i = 0; i < ARCH_PTS; i++) {
            float u = i / (float)(ARCH_PTS - 1);
            float bell = Mth.sin(u * Mth.PI);
            float tremor = Mth.sin(u * 8.5F - t * (3.4F + 4.0F * struggle) + sideIdx * 2.1F) * (0.10F + 0.14F * struggle) * bell;
            float lx = side * (ringR * 0.65F + u * 1.75F * rScale) + tremor;
            float ly = (0.85F - u * 1.85F) * hScale + Mth.cos(u * 5.0F + t * 2.4F) * 0.14F * bell;
            float lz = -(0.32F + u * 0.62F + bell * 0.24F) * rScale;
            SCRATCH_X[i] = (float)(rcx + b.left.x * lx + b.up.x * ly + b.forward.x * lz);
            SCRATCH_Y[i] = (float)(rcy + b.left.y * lx + b.up.y * ly + b.forward.y * lz);
            SCRATCH_Z[i] = (float)(rcz + b.left.z * lx + b.up.z * ly + b.forward.z * lz);
         }
         NightfallDragonVfxOverlay.INSTANCE.submitCustomRibbonRel(
            SCRATCH_X, SCRATCH_Y, SCRATCH_Z, ARCH_PTS,
            0.19F * widthScale, 0.0F, 0.0F, spd, 0.76F * strength * f5Alpha, sideIdx == 0 ? 0.23F : 0.79F
         );
      }
   }

   /**
    * 每帧向 {@link RibbonParticles} 提交 GPU 实例化 3D 雷脉能量丝带。
    * <p>
    * 二态连接升腾巨龙珠与巨天轮外弧；一态连接六柄镇魔巨剑碑锋尖与镇狱渊环（0% 暖金）。
    */
   void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      if (frame == null || ribbons == null) {
         return;
      }
      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      float cfgAlpha = cfg.presenceAlpha();
      if (!cfg.rendererEnabled() || !cfg.presenceEnabled() || cfgAlpha <= 0.05F) {
         return;
      }
      Collection<NightfallPresenceController.TrackedEntry> entries = NightfallPresenceController.INSTANCE.trackedEntries();
      if (entries.isEmpty()) {
         return;
      }

      int processed = 0;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (processed >= MAX_PLAYERS) {
            break;
         }
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive() || entry.simplifiedLod) {
            continue;
         }
         NightfallPresencePhysics p = entry.physics;
         float eff = p.effectiveAlpha() * cfgAlpha;
         if (eff <= 0.12F) {
            continue;
         }
         float f5Vis = p.f5NearFadeVis();
         float w0 = p.sealedFormWeight();
         float w1 = p.awakenedFormWeight();
         if (w1 > 0.20F) {
            collectForm2SiphonRibbons(frame, ribbons, entry, p, eff * w1 * f5Vis);
            processed++;
         } else if (w0 > 0.20F) {
            collectForm1SealRibbons(frame, ribbons, entry, p, eff * w0 * f5Vis);
            processed++;
         }
      }
   }

   private static void collectForm2SiphonRibbons(
      FxFrame frame,
      RibbonParticles ribbons,
      NightfallPresenceController.TrackedEntry entry,
      NightfallPresencePhysics p,
      float alpha
   ) {
      if (alpha <= 0.04F) {
         return;
      }
      NightfallPresenceSpecs.BackBasis b = p.basis;
      NightfallPresenceVfxBridge.PlayerAnchorSlot slot = NightfallPresenceVfxBridge.findPlayerSlot(entry.entityId);
      float rScale = grandRadialScale(p.clearance(), p.mountFactor());
      float hScale = grandHeightScale(p.clearance(), p.mountFactor());
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float t = p.periodicTimeSec();

      double hcx;
      double hcy;
      double hcz;
      float haloR;
      if (slot != null && slot.hasRecentForm2Halo()) {
         hcx = slot.haloCx;
         hcy = slot.haloCy;
         hcz = slot.haloCz;
         haloR = Math.max(0.80F, slot.haloRadius);
      } else {
         hcx = b.feetX - b.forward.x * (1.05F * rScale) + b.up.x * (2.48F * hScale);
         hcy = b.feetY - b.forward.y * (1.05F * rScale) + b.up.y * (2.48F * hScale);
         hcz = b.feetZ - b.forward.z * (1.05F * rScale) + b.up.z * (2.48F * hScale);
         haloR = 1.65F * rScale;
      }

      // 6 条外扩雷脉弧线：自两翼高悬巨龙珠旋弧接入巨天轮左右外缘（绕开玩家正面中心）
      for (int k = 0; k < 6; k++) {
         int orbIdx = (k + ((int)(t * 0.5F) & 1)) & 7;
         double sx;
         double sy;
         double sz;
         if (slot != null && slot.hasRecentForm2Orb(orbIdx)) {
            sx = slot.orbX[orbIdx];
            sy = slot.orbY[orbIdx];
            sz = slot.orbZ[orbIdx];
         } else {
            float ang = (orbIdx / 8.0F) * TAU - t * 0.30F;
            float r = 2.80F * rScale;
            sx = b.feetX + Mth.cos(ang) * r;
            sy = b.feetY + (0.75D + 1.45D * (0.5D + 0.5D * Mth.sin(t * 1.4F + orbIdx * 0.785F))) * hScale;
            sz = b.feetZ + Mth.sin(ang) * r;
         }

         // 跳过落于玩家正前窄角的龙珠，避免丝线跨过玩家正脸
         double dx = sx - b.feetX;
         double dz = sz - b.feetZ;
         double dLen = Math.sqrt(dx * dx + dz * dz);
         if (dLen > 0.2D) {
            float fwdDot = (float)((dx * b.forward.x + dz * b.forward.z) / dLen);
            if (fwdDot > 0.78F) {
               continue;
            }
         }

         float sideSign = (dx * b.left.x + dz * b.left.z) >= 0.0D ? 1.0F : -1.0F;
         double tx = hcx + b.left.x * (sideSign * haloR * 0.92F) + b.up.x * (((k % 3) - 1) * haloR * 0.38F);
         double ty = hcy + b.left.y * (sideSign * haloR * 0.92F) + b.up.y * (((k % 3) - 1) * haloR * 0.38F);
         double tz = hcz + b.left.z * (sideSign * haloR * 0.92F) + b.up.z * (((k % 3) - 1) * haloR * 0.38F);

         boolean goldLine = (k & 1) == 0;
         int rgb = goldLine ? 0xFFD866 : 0xB052FF;
         float emit = (goldLine ? 2.55F : 2.45F) + combat * 1.05F;
         float lineAlpha = alpha * (0.52F + 0.18F * Mth.sin(t * 3.0F + k * 1.35F));
         float ctrlOut = 0.65F * rScale;
         float nx = dLen > 1.0E-4D ? (float)(dx / dLen) : sideSign;
         float nz = dLen > 1.0E-4D ? (float)(dz / dLen) : 0.0F;

         emitCurvedRibbonRel(
            ribbons,
            (float)(sx - frame.camera.x), (float)(sy - frame.camera.y), (float)(sz - frame.camera.z),
            (float)(tx - frame.camera.x), (float)(ty - frame.camera.y), (float)(tz - frame.camera.z),
            nx * ctrlOut, 0.72F * hScale, nz * ctrlOut,
            10, 0.026F + combat * 0.008F, rgb, emit, lineAlpha,
            goldLine ? RibbonParticles.Style.CELESTIAL_SIPHON : RibbonParticles.Style.LIGHTNING_FILAMENT,
            0.13F + k * 0.17F
         );
      }
   }

   private static void collectForm1SealRibbons(
      FxFrame frame,
      RibbonParticles ribbons,
      NightfallPresenceController.TrackedEntry entry,
      NightfallPresencePhysics p,
      float alpha
   ) {
      if (alpha <= 0.04F) {
         return;
      }
      NightfallPresenceSpecs.BackBasis b = p.basis;
      NightfallPresenceVfxBridge.PlayerAnchorSlot slot = NightfallPresenceVfxBridge.findPlayerSlot(entry.entityId);
      float struggle = Math.max(p.combatSpring.value, p.strugglePulse());
      float rScale = grandRadialScale(p.clearance(), p.mountFactor());
      float hScale = grandHeightScale(p.clearance(), p.mountFactor());
      float t = p.periodicTimeSec();

      double cx;
      double cy;
      double cz;
      float ringR;
      if (slot != null && slot.hasRecentForm1Anchor()) {
         cx = slot.f1RingCx;
         cy = slot.f1RingCy;
         cz = slot.f1RingCz;
         ringR = Math.max(0.75F, slot.f1RingR);
      } else {
         cx = b.feetX - b.forward.x * (0.92F * rScale) + b.up.x * (2.18F * hScale);
         cy = b.feetY - b.forward.y * (0.92F * rScale) + b.up.y * (2.18F * hScale);
         cz = b.feetZ - b.forward.z * (0.92F * rScale) + b.up.z * (2.18F * hScale);
         ringR = 1.52F * rScale;
      }

      // 6 条冷紫雷锁丝自 6 柄巨型镇魔剑碑锋尖连接至镇狱巨环外缘（0% 暖金）
      for (int i = 0; i < NightfallPresenceVfxBridge.FORM1_SWORD_COUNT; i++) {
         double sx;
         double sy;
         double sz;
         float ang = (i / (float)NightfallPresenceVfxBridge.FORM1_SWORD_COUNT) * TAU + 0.52F;
         if (slot != null && slot.hasRecentForm1Sword(i)) {
            sx = slot.f1SwordX[i];
            sy = slot.f1SwordY[i];
            sz = slot.f1SwordZ[i];
         } else {
            float r = ringR * 1.38F;
            sx = cx + (b.left.x * Mth.cos(ang) + b.up.x * Mth.sin(ang)) * r;
            sy = cy + (b.left.y * Mth.cos(ang) + b.up.y * Mth.sin(ang)) * r;
            sz = cz + (b.left.z * Mth.cos(ang) + b.up.z * Mth.sin(ang)) * r;
         }

         double tx = cx + (b.left.x * Mth.cos(ang) + b.up.x * Mth.sin(ang)) * ringR;
         double ty = cy + (b.left.y * Mth.cos(ang) + b.up.y * Mth.sin(ang)) * ringR;
         double tz = cz + (b.left.z * Mth.cos(ang) + b.up.z * Mth.sin(ang)) * ringR;

         int rgb = ((i & 1) == 0) ? 0xA644FF : 0xD0DCFF;
         float emit = 2.15F + struggle * 1.55F;
         float lineAlpha = alpha * (0.44F + 0.36F * struggle + 0.14F * Mth.sin(t * 5.0F + i * 1.4F));
         emitCurvedRibbonRel(
            ribbons,
            (float)(sx - frame.camera.x), (float)(sy - frame.camera.y), (float)(sz - frame.camera.z),
            (float)(tx - frame.camera.x), (float)(ty - frame.camera.y), (float)(tz - frame.camera.z),
            -b.forward.x * (0.35F * rScale), 0.18F * hScale, -b.forward.z * (0.35F * rScale),
            8, 0.022F + struggle * 0.009F, rgb, emit, lineAlpha,
            RibbonParticles.Style.LIGHTNING_FILAMENT,
            0.14F + i * 0.15F
         );
      }
   }

   private static void emitCurvedRibbonRel(
      RibbonParticles ribbons,
      float sx, float sy, float sz,
      float ex, float ey, float ez,
      float ctrlX, float ctrlY, float ctrlZ,
      int steps, float halfWidth, int rgb, float hdrEmission, float alpha,
      RibbonParticles.Style style, float seed01
   ) {
      if (steps < 1 || alpha <= 0.005F) {
         return;
      }
      float mx = (sx + ex) * 0.5F + ctrlX;
      float my = (sy + ey) * 0.5F + ctrlY;
      float mz = (sz + ez) * 0.5F + ctrlZ;
      float prevX = sx;
      float prevY = sy;
      float prevZ = sz;
      for (int i = 1; i <= steps; i++) {
         float t0 = (i - 1) / (float)steps;
         float t1 = i / (float)steps;
         float omt = 1.0F - t1;
         float nx = omt * omt * sx + 2.0F * omt * t1 * mx + t1 * t1 * ex;
         float ny = omt * omt * sy + 2.0F * omt * t1 * my + t1 * t1 * ey;
         float nz = omt * omt * sz + 2.0F * omt * t1 * mz + t1 * t1 * ez;
         float env0 = Mth.sin(Mth.PI * t0);
         float env1 = Mth.sin(Mth.PI * t1);
         ribbons.addSegmentRel(
            prevX, prevY, prevZ, halfWidth * (0.32F + 0.68F * env0), alpha * (0.20F + 0.80F * env0), t0,
            nx, ny, nz, halfWidth * (0.32F + 0.68F * env1), alpha * (0.20F + 0.80F * env1), t1,
            rgb, hdrEmission, style, seed01
         );
         prevX = nx;
         prevY = ny;
         prevZ = nz;
      }
   }

   /** 判断当前是否存在常驻奇观 Stage 2b 热浪空气折射工作。 */
   boolean hasWarpWork() {
      if (!NightfallShaders.heatWarpReady()) {
         return false;
      }
      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      if (!cfg.rendererEnabled() || !cfg.presenceEnabled() || cfg.presenceAlpha() <= 0.08F) {
         return false;
      }
      return NightfallPresenceController.INSTANCE.hasVisibleGeometry();
   }

   /** Stage 2b 热浪折射独立绘制通道：向 {@code warpMask} 写入巨天轮心与巨龙口核上升热浪软盘。 */
   boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = NightfallShaders.heatWarp;
      if (shader == null || frame == null || !hasWarpWork()) {
         return false;
      }
      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      float cfgAlpha = cfg.presenceAlpha();
      Collection<NightfallPresenceController.TrackedEntry> entries = NightfallPresenceController.INSTANCE.trackedEntries();
      if (entries.isEmpty()) {
         return false;
      }

      int verts = 0;
      this.warpBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      try {
         int processed = 0;
         for (NightfallPresenceController.TrackedEntry entry : entries) {
            if (processed >= MAX_PLAYERS) {
               break;
            }
            if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive() || entry.simplifiedLod) {
               continue;
            }
            NightfallPresencePhysics p = entry.physics;
            float eff = p.effectiveAlpha() * cfgAlpha;
            if (eff <= 0.14F) {
               continue;
            }
            float f5Vis = p.f5NearFadeVis();
            float f5Atten = f5Vis * f5Vis;
            if (f5Atten <= 0.05F) {
               continue;
            }
            float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
            float rScale = grandRadialScale(p.clearance(), p.mountFactor());
            NightfallPresenceSpecs.BackBasis b = p.basis;
            NightfallPresenceVfxBridge.PlayerAnchorSlot pSlot = NightfallPresenceVfxBridge.findPlayerSlot(entry.entityId);

            float w1 = p.awakenedFormWeight();
            float w0 = p.sealedFormWeight();
            if (w1 > 0.22F) {
               float baseStr = Mth.clamp((0.30F + 0.34F * combat) * eff * w1 * f5Atten, 0.0F, 0.78F);
               double hcx = (pSlot != null && pSlot.hasRecentForm2Halo()) ? pSlot.haloCx : (b.anchorX - b.forward.x * 1.05D);
               double hcy = (pSlot != null && pSlot.hasRecentForm2Halo()) ? pSlot.haloCy : (b.anchorY + 1.24D * rScale);
               double hcz = (pSlot != null && pSlot.hasRecentForm2Halo()) ? pSlot.haloCz : (b.anchorZ - b.forward.z * 1.05D);
               verts += emitWarpBillboard(this.warpBuilder, frame, hcx, hcy, hcz, 0.95F * rScale, baseStr, (entry.entityId * 37) & 255);

               for (int d = 0; d < 2; d++) {
                  NightfallPresenceVfxBridge.DragonAnchorSlot dSlot = NightfallPresenceVfxBridge.findDragonSlot(entry.entityId, d);
                  if (dSlot != null && dSlot.hasHead) {
                     verts += emitWarpBillboard(
                        this.warpBuilder, frame,
                        dSlot.mouthX, dSlot.mouthY, dSlot.mouthZ,
                        0.76F * rScale, baseStr * 0.95F, ((entry.entityId * 53 + d * 89) & 255)
                     );
                  }
               }
               processed++;
            } else if (w0 > 0.22F) {
               float struggle = Math.max(combat, p.strugglePulse());
               float baseStr = Mth.clamp((0.24F + 0.32F * struggle) * eff * w0 * f5Atten, 0.0F, 0.68F);
               if (pSlot != null && pSlot.hasRecentForm1Anchor()) {
                  verts += emitWarpBillboard(
                     this.warpBuilder, frame,
                     pSlot.f1MouthX, pSlot.f1MouthY, pSlot.f1MouthZ,
                     0.82F * rScale, baseStr, (entry.entityId * 41) & 255
                  );
                  verts += emitWarpBillboard(
                     this.warpBuilder, frame,
                     pSlot.f1RingCx, pSlot.f1RingCy, pSlot.f1RingCz,
                     0.86F * rScale, baseStr * 0.80F, (entry.entityId * 71) & 255
                  );
               } else {
                  double rx = b.anchorX - b.forward.x * 0.90D;
                  double ry = b.anchorY + 0.92D * rScale;
                  double rz = b.anchorZ - b.forward.z * 0.90D;
                  verts += emitWarpBillboard(this.warpBuilder, frame, rx, ry, rz, 0.82F * rScale, baseStr, (entry.entityId * 41) & 255);
               }
               processed++;
            }
         }
      } finally {
         BufferBuilder.RenderedBuffer rendered = this.warpBuilder.endOrDiscardIfEmpty();
         if (rendered != null && verts > 0) {
            if (this.warpVbo == null) {
               this.warpVbo = new VertexBuffer(Usage.DYNAMIC);
            }
            this.warpVbo.bind();
            this.warpVbo.upload(rendered);
            VertexBuffer.unbind();
            this.lastWarpVerts = verts;
         } else {
            if (rendered != null) {
               rendered.release();
            }
            this.lastWarpVerts = 0;
         }
      }

      if (this.lastWarpVerts <= 0 || this.warpVbo == null) {
         return false;
      }

      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("WarpMeta").set(1.0F, ctx.noise3dTex() > 0 ? 1.0F : 0.0F, 0.0F, 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());

      this.warpVbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.warpVbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
      return true;
   }

   private static int emitWarpBillboard(
      BufferBuilder b, FxFrame frame,
      double wx, double wy, double wz,
      float halfSize, float strength, int seedByte
   ) {
      if (strength <= 0.02F || halfSize <= 0.05F) {
         return 0;
      }
      float cx = (float)(wx - frame.camera.x);
      float cy = (float)(wy - frame.camera.y);
      float cz = (float)(wz - frame.camera.z);
      float lx = frame.left.x * halfSize;
      float ly = frame.left.y * halfSize;
      float lz = frame.left.z * halfSize;
      float ux = frame.up.x * halfSize;
      float uy = frame.up.y * halfSize;
      float uz = frame.up.z * halfSize;

      int rByte = Mth.clamp(Math.round(strength * 255.0F), 0, 255);
      int aByte = Mth.clamp(Math.round(strength * 215.0F), 0, 255);

      float x0 = cx - lx - ux, y0 = cy - ly - uy, z0 = cz - lz - uz;
      float x1 = cx + lx - ux, y1 = cy + ly - uy, z1 = cz + lz - uz;
      float x2 = cx + lx + ux, y2 = cy + ly + uy, z2 = cz + lz + uz;
      float x3 = cx - lx + ux, y3 = cy - ly + uy, z3 = cz - lz + uz;

      putWarpVert(b, x0, y0, z0, rByte, 210, 255, aByte, 0.0F, 0.0F, seedByte);
      putWarpVert(b, x1, y1, z1, rByte, 210, 255, aByte, 1.0F, 0.0F, seedByte);
      putWarpVert(b, x2, y2, z2, rByte, 210, 255, aByte, 1.0F, 1.0F, seedByte);

      putWarpVert(b, x0, y0, z0, rByte, 210, 255, aByte, 0.0F, 0.0F, seedByte);
      putWarpVert(b, x2, y2, z2, rByte, 210, 255, aByte, 1.0F, 1.0F, seedByte);
      putWarpVert(b, x3, y3, z3, rByte, 210, 255, aByte, 0.0F, 1.0F, seedByte);
      return 6;
   }

   private static void putWarpVert(
      BufferBuilder b, float x, float y, float z,
      int r, int g, int bl, int a, float u, float v, int seedByte
   ) {
      b.vertex(x, y, z).color(r, g, bl, a).uv(u, v).overlayCoords(2, seedByte).uv2(128, 255).normal(0.0F, 1.0F, 0.0F).endVertex();
   }

   /** Z 键破封龙蜕瞬态爆发：双层巨型篆纹气环、12 道冲霄天雷、6 瓣外掀墨风弧与 24 枚翻滚碎甲。 */
   static void triggerAscensionBurst(NightfallPresenceSpecs.BackBasis b, float clearance, int toForm, float strength) {
      float form01 = (toForm == NightfallPresenceSpecs.FORM_SEALED) ? 0.0F : (toForm == NightfallPresenceSpecs.FORM_AWAKENED ? 0.50F : 1.0F);
      float goldScale = (form01 < 0.28F) ? 0.0F : 1.0F;
      float rScale = grandRadialScale(clearance, 0.0F);
      float hScale = grandHeightScale(clearance, 0.0F);

      NightfallDragonVfxOverlay overlay = NightfallDragonVfxOverlay.INSTANCE;
      NightfallWingStormVfx storm = NightfallWingStormVfx.INSTANCE;
      overlay.setPresenceDominantForm(form01, true);
      storm.setPresenceDominantContext(form01, true);
      NightfallAtmosphereEmitter.INSTANCE.setLastSmokeForm(form01);

      Vec3 lowRing = new Vec3(b.feetX, b.feetY + 0.24D, b.feetZ);
      Vec3 highRing = new Vec3(b.feetX, b.feetY + 2.40D * hScale, b.feetZ);
      Vector3f upAxis = new Vector3f(0.0F, 1.0F, 0.0F);
      overlay.spawnQiRing(lowRing, upAxis, 0.90F * rScale, 4.10F * rScale, form01, 20, 0.80F * strength, 0.92F * goldScale);
      overlay.spawnQiRing(highRing, upAxis, 0.65F * rScale, 3.20F * rScale, form01, 16, 0.58F * strength, 0.48F * goldScale);

      // 12 道自圣阵直劈苍穹与高空倒劈的 3D 分叉主神雷
      for (int i = 0; i < 12; i++) {
         float ang = (i / 12.0F) * TAU + nextFloat() * 0.20F;
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         double sx = b.feetX + ca * ((1.20D + nextFloat() * 1.40D) * rScale);
         double sy = b.feetY + 0.22D;
         double sz = b.feetZ + sa * ((1.20D + nextFloat() * 1.40D) * rScale);
         double ex = b.feetX + ca * ((2.50D + nextFloat() * 1.40D) * rScale);
         double ey = b.feetY + (4.80D + nextFloat() * 2.40D) * hScale;
         double ez = b.feetZ + sa * ((2.50D + nextFloat() * 1.40D) * rScale);
         float gold = ((i & 1) == 0 ? 0.96F : 0.10F) * goldScale;
         overlay.spawnLightningBolt(sx, sy, sz, ex, ey, ez, 0.52F * rScale, 0.19F * rScale, gold, 0.98F * strength, 8, true);
      }

      // 6 瓣沿外周斜掀的弯月墨风弧
      for (int i = 0; i < 6; i++) {
         float ang = (i / 6.0F) * TAU + 0.25F;
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         TMP_OUT.set(ca * 0.80F, 0.60F, sa * 0.80F).normalize();
         TMP_SWEEP.set(-sa, 0.0F, ca).normalize();
         storm.spawnPresenceCrescentGust(
            b.feetX + ca * (1.85D * rScale), b.feetY + 1.45D * hScale, b.feetZ + sa * (1.85D * rScale),
            TMP_OUT.x * 0.22F, TMP_OUT.y * 0.12F, TMP_OUT.z * 0.22F,
            TMP_OUT, TMP_SWEEP, 1.05F * rScale, 3.10F * rScale,
            form01, ((i & 1) == 0 ? 0.94F : 0.18F) * goldScale, 0.82F * strength, 16
         );
      }

      // 24 枚向四周高抛的暗曜龙鳞碎屑
      for (int i = 0; i < 24; i++) {
         float ang = i * 2.3999632F + nextFloat() * 0.3F;
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         float spd = 0.16F + nextFloat() * 0.20F;
         storm.spawnPresenceObsidianShard(
            b.anchorX + ca * (0.95D * rScale), b.anchorY + (nextFloat() - 0.2F) * 1.1D, b.anchorZ + sa * (0.95D * rScale),
            ca * spd, 0.18F + nextFloat() * 0.22F, sa * spd,
            0.014F, 0.20F + nextFloat() * 0.16F, i & 3,
            form01, (0.35F + 0.62F * nextFloat()) * goldScale, 0.94F * strength, 24 + (i % 12)
         );
      }

      opticsBurstTicks = 10;
      opticsBurstForm01 = form01;
   }

   /** 仅在 Z 键破封瞬态脉冲期向 {@link OpticsState} 贡献短暂水平星芒，常态无输出。 */
   void contributeOptics(OpticsState optics) {
      if (optics == null || opticsBurstTicks <= 0) {
         return;
      }
      float env = opticsBurstTicks / 10.0F;
      float strength = 0.36F * env * env;
      int tintRgb = (opticsBurstForm01 < 0.28F) ? 0xA84EFF : 0xFFD45A;
      optics.addAnamorphicStreak(strength, 2.20F, tintRgb);
   }

   void destroyGpu() {
      if (this.warpVbo != null) {
         this.warpVbo.close();
         this.warpVbo = null;
      }
      this.lastWarpVerts = 0;
   }

   private static float nextFloat() {
      int x = rngState;
      x ^= x << 13;
      x ^= x >>> 17;
      x ^= x << 5;
      rngState = x;
      return (x & 0x7FFFFFFF) / (float)0x7FFFFFFF;
   }
}
