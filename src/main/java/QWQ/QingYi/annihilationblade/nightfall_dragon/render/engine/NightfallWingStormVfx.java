package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 永夜引擎龙翼四层风暴特效管理器与动态合批绘制器。
 * <p>
 * 负责驱动双翼对称弯月裂空墨风弧（Mode 3）、深渊空间撕裂爪痕（Mode 4）以及
 * 拍翼抛洒的 2x2 暗曜龙鳞/焦焰残膜碎屑（Mode 5），并区分常态展翼档与爆发铺屏档（{@code surge}）。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallWingStormVfx {
   public static final NightfallWingStormVfx INSTANCE = new NightfallWingStormVfx();

   private static final int MAX_GUSTS = 48;
   private static final int MAX_RIFTS = 40;
   private static final int MAX_SHARDS = 260;

   private static final class CrescentGustSlot {
      boolean active;
      double cx, cy, cz;
      float vx, vy, vz;
      float outX, outY, outZ;
      float sweepX, sweepY, sweepZ;
      float rStart, rEnd;
      float goldBias;
      float alpha;
      float seed01;
      int age;
      int maxAge;
   }

   private static final class VoidRiftSlot {
      boolean active;
      double cx, cy, cz;
      float vx, vy, vz;
      float axisX, axisY, axisZ;
      float halfW, halfH;
      int cellIndex;
      boolean mirrorU;
      float goldBias;
      float alpha;
      float seed01;
      int age;
      int maxAge;
   }

   private static final class WingShardSlot {
      boolean active;
      double x, y, z;
      float vx, vy, vz;
      float swirlX, swirlZ;
      float gravity;
      float size;
      float angle;
      float angVel;
      int cellIndex;
      float goldBias;
      float alpha;
      float seed01;
      int age;
      int maxAge;
   }

   private final CrescentGustSlot[] gusts = new CrescentGustSlot[MAX_GUSTS];
   private final VoidRiftSlot[] rifts = new VoidRiftSlot[MAX_RIFTS];
   private final WingShardSlot[] shards = new WingShardSlot[MAX_SHARDS];

   private final BufferBuilder gustBuffer = new BufferBuilder(65536);
   private final BufferBuilder riftBuffer = new BufferBuilder(65536);
   private final BufferBuilder shardBuffer = new BufferBuilder(262144);
   @Nullable private VertexBuffer gustVbo;
   @Nullable private VertexBuffer riftVbo;
   @Nullable private VertexBuffer shardVbo;
   private int gustVerts;
   private int riftVerts;
   private int shardVerts;
   private int builtFrameSeq = -1;
   private int renderedBodySeq = -1;
   private int renderedHdrSeq = -1;

   private int tickCounter;
   private int lastGustTickL = -100;
   private int lastGustTickR = -100;
   private int lastRiftTickL = -100;
   private int lastRiftTickR = -100;
   private int lastSpineRiftTick = -100;
   private float dominantForm01 = 1.0F;
   private boolean dominantSurge;
   private int rngState = 0x51C39B2D;

   private final Vector3f tmpOut = new Vector3f();
   private final Vector3f tmpDown = new Vector3f();
   private final Vector3f tmpBack = new Vector3f();
   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpU = new Vector3f();
   private final Vector3f tmpV = new Vector3f();

   private NightfallWingStormVfx() {
      for (int i = 0; i < MAX_GUSTS; i++) {
         this.gusts[i] = new CrescentGustSlot();
      }
      for (int i = 0; i < MAX_RIFTS; i++) {
         this.rifts[i] = new VoidRiftSlot();
      }
      for (int i = 0; i < MAX_SHARDS; i++) {
         this.shards[i] = new WingShardSlot();
      }
   }

   public boolean hasActiveWork() {
      for (CrescentGustSlot g : this.gusts) {
         if (g.active) return true;
      }
      for (VoidRiftSlot r : this.rifts) {
         if (r.active) return true;
      }
      for (WingShardSlot s : this.shards) {
         if (s.active) return true;
      }
      return false;
   }

   public int activeGustCount() {
      int c = 0;
      for (CrescentGustSlot g : this.gusts) {
         if (g.active) c++;
      }
      return c;
   }

   public int activeRiftCount() {
      int c = 0;
      for (VoidRiftSlot r : this.rifts) {
         if (r.active) c++;
      }
      return c;
   }

   public int activeShardCount() {
      int c = 0;
      for (WingShardSlot s : this.shards) {
         if (s.active) c++;
      }
      return c;
   }

   public void clear() {
      for (CrescentGustSlot g : this.gusts) g.active = false;
      for (VoidRiftSlot r : this.rifts) r.active = false;
      for (WingShardSlot s : this.shards) s.active = false;
      this.gustVerts = 0;
      this.riftVerts = 0;
      this.shardVerts = 0;
      this.builtFrameSeq = -1;
      this.renderedBodySeq = -1;
      this.renderedHdrSeq = -1;
      if (this.gustVbo != null) {
         this.gustVbo.close();
         this.gustVbo = null;
      }
      if (this.riftVbo != null) {
         this.riftVbo.close();
         this.riftVbo = null;
      }
      if (this.shardVbo != null) {
         this.shardVbo.close();
         this.shardVbo = null;
      }
   }

   /** 推进弯月墨风弧、深渊空间撕裂爪痕与暗曜碎屑物理演化，并从活跃裂口触发锯齿雷电弧。 */
   public void tick() {
      this.tickCounter++;
      float goldScale = formGoldScale(this.dominantForm01);

      for (CrescentGustSlot g : this.gusts) {
         if (!g.active) continue;
         g.cx += g.vx;
         g.cy += g.vy;
         g.cz += g.vz;
         g.vx *= 0.90F;
         g.vy *= 0.90F;
         g.vz *= 0.90F;
         if (++g.age >= g.maxAge) {
            g.active = false;
         }
      }

      for (VoidRiftSlot r : this.rifts) {
         if (!r.active) continue;
         r.cx += r.vx;
         r.cy += r.vy;
         r.cz += r.vz;
         r.vx *= 0.88F;
         r.vy *= 0.88F;
         r.vz *= 0.88F;
         // 空间裂口存续前 65% 阶段周期性自裂口两端窜出 3D 紫金锯齿雷电弧
         if (r.age < (int)(r.maxAge * 0.65F) && ((this.tickCounter + r.cellIndex) % 3) == 0) {
            float span = r.halfH * 0.82F;
            double sx = r.cx - r.axisX * span;
            double sy = r.cy - r.axisY * span;
            double sz = r.cz - r.axisZ * span;
            double ex = r.cx + r.axisX * span + (nextFloat() - 0.5F) * 0.45D;
            double ey = r.cy + r.axisY * span + (nextFloat() - 0.5F) * 0.45D;
            double ez = r.cz + r.axisZ * span + (nextFloat() - 0.5F) * 0.45D;
            NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
               sx, sy, sz, ex, ey, ez,
               0.26F, this.dominantSurge ? 0.105F : 0.072F,
               (0.55F + 0.42F * nextFloat()) * goldScale,
               this.dominantSurge ? 0.94F : 0.78F, 3, true
            );
         }
         if (++r.age >= r.maxAge) {
            r.active = false;
         }
      }

      for (WingShardSlot s : this.shards) {
         if (!s.active) continue;
         s.x += s.vx;
         s.y += s.vy;
         s.z += s.vz;
         // 空气阻尼 + 轻微涡旋偏摆 + 重力缓降（D3 砸地碎岩采用更强抛物线重力）
         s.vx = s.vx * 0.94F + s.swirlX * 0.0045F;
         s.vy = s.vy * 0.95F - s.gravity;
         s.vz = s.vz * 0.94F + s.swirlZ * 0.0045F;
         s.angle += s.angVel;
         if (++s.age >= s.maxAge) {
            s.active = false;
         }
      }
   }

   /** 每 tick 依据双翼实时骨骼节点与下拍冲量，发射对称弯月墨风弧、深渊空间撕裂爪痕与暗曜火屑风暴。 */
   public void emitDragonWingStormTick(
      DraconicWingMesh wingMesh,
      Vec3 anchorCamPos,
      float sideSign,
      float flapDownImpulse01,
      float form01,
      boolean surge
   ) {
      if (anchorCamPos == null) {
         return;
      }
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      this.dominantSurge = surge;
      float goldScale = formGoldScale(form01);

      Vector3f shoulder = wingMesh.shoulderRel();
      Vector3f wrist = wingMesh.wristRel();
      Vector3f flank = wingMesh.flankRel();
      Vector3f tip0 = wingMesh.fingerTipRel(0);
      Vector3f tip1 = wingMesh.fingerTipRel(1);
      Vector3f tip2 = wingMesh.fingerTipRel(2);

      // 由真实龙翼骨骼推导外展、翼后缘下垂与翼背法向正交基（左右翼对称镜像）
      this.tmpOut.set(tip0).sub(shoulder);
      safeNormalize(this.tmpOut, sideSign, 0.15F, -0.15F);
      this.tmpDown.set(flank).sub(wrist);
      safeNormalize(this.tmpDown, 0.0F, -1.0F, 0.0F);
      this.tmpBack.set(this.tmpOut).cross(this.tmpDown).mul(-sideSign);
      safeNormalize(this.tmpBack, 0.0F, 0.0F, 1.0F);
      // 重正交化 tmpDown，确保 (tmpOut, tmpDown, tmpBack) 构成正交标架
      this.tmpDown.set(this.tmpBack).cross(this.tmpOut).mul(-sideSign);
      safeNormalize(this.tmpDown, 0.0F, -1.0F, 0.0F);

      // 1. 层 1：双翼对称弯月裂空墨风弧（爆发态错位拉开外/中/内三层立体斩浪，避免同点叠白）
      int lastGust = sideSign < 0.0F ? this.lastGustTickL : this.lastGustTickR;
      int gustCd = surge ? 7 : 11;
      float gustThresh = surge ? 0.48F : 0.72F;
      if (flapDownImpulse01 > gustThresh && this.tickCounter - lastGust >= gustCd) {
         if (sideSign < 0.0F) {
            this.lastGustTickL = this.tickCounter;
         } else {
            this.lastGustTickR = this.tickCounter;
         }
         // 中层竖斜主弧：贴翼展中段外扩
         double gx = anchorCamPos.x + Mth.lerp(0.65F, wrist.x, tip0.x) + this.tmpOut.x * 0.25D;
         double gy = anchorCamPos.y + Mth.lerp(0.65F, wrist.y, tip0.y) - 0.08D;
         double gz = anchorCamPos.z + Mth.lerp(0.65F, wrist.z, tip0.z) + this.tmpBack.z * 0.18D;

         this.tmpA.set(this.tmpOut).mul(0.84F).fma(0.36F, this.tmpDown).fma(0.40F, this.tmpBack);
         safeNormalize(this.tmpA, sideSign, -0.35F, 0.30F);
         this.tmpB.set(this.tmpDown).mul(-0.88F).fma(0.46F, this.tmpBack);
         orthoAgainst(this.tmpB, this.tmpA);
         spawnCrescentGust(
            gx, gy, gz,
            this.tmpA.x * (surge ? 0.16F : 0.10F), this.tmpA.y * (surge ? 0.13F : 0.09F) - 0.03F, this.tmpA.z * (surge ? 0.15F : 0.09F),
            this.tmpA, this.tmpB,
            surge ? 1.10F : 0.85F, surge ? 3.25F : 2.35F,
            0.94F * goldScale, surge ? 0.94F : 0.82F, surge ? 17 : 14
         );

         if (surge) {
            // 外层低斜铺屏巨弧：向外下方错开 1.1m 并倾转 48°，在正/俯视角撑开超大外圈画幅且不叠死主弧
            this.tmpA.set(this.tmpOut).mul(0.82F).fma(0.46F, this.tmpDown).fma(0.34F, this.tmpBack);
            safeNormalize(this.tmpA, sideSign, -0.45F, 0.30F);
            this.tmpB.set(this.tmpBack).mul(0.84F).fma(-0.54F, this.tmpDown);
            orthoAgainst(this.tmpB, this.tmpA);
            spawnCrescentGust(
               anchorCamPos.x + tip1.x + this.tmpOut.x * 1.05D,
               anchorCamPos.y + tip1.y - 0.58D,
               anchorCamPos.z + tip1.z + this.tmpOut.z * 1.05D + this.tmpBack.z * 0.40D,
               this.tmpA.x * 0.20F, this.tmpA.y * 0.16F - 0.04F, this.tmpA.z * 0.18F,
               this.tmpA, this.tmpB,
               1.45F, 4.35F,
               0.62F * goldScale, 0.84F, 19
            );

            // 内上侧锐刃弧：紧贴腕部上方朝外上斜劈，丰富天穹上半区层次
            this.tmpA.set(this.tmpOut).mul(0.86F).fma(-0.34F, this.tmpDown).fma(-0.36F, this.tmpBack);
            safeNormalize(this.tmpA, sideSign, 0.35F, -0.30F);
            this.tmpB.set(this.tmpDown).mul(-0.88F).fma(-0.44F, this.tmpBack);
            orthoAgainst(this.tmpB, this.tmpA);
            spawnCrescentGust(
               anchorCamPos.x + wrist.x + this.tmpOut.x * 0.25D,
               anchorCamPos.y + wrist.y + 0.52D,
               anchorCamPos.z + wrist.z - this.tmpBack.z * 0.25D,
               this.tmpA.x * 0.13F, this.tmpA.y * 0.11F + 0.02F, this.tmpA.z * 0.12F,
               this.tmpA, this.tmpB,
               0.78F, 2.30F,
               0.98F * goldScale, 0.88F, 13
            );
         }
      }

      // 2. 层 2：深渊空间撕裂爪痕（按上外空域与下外扫掠区错落撕开，保留漆黑虚空裂芯）
      int lastRift = sideSign < 0.0F ? this.lastRiftTickL : this.lastRiftTickR;
      int riftCd = surge ? 6 : 13;
      float riftThresh = surge ? 0.38F : 0.72F;
      if (flapDownImpulse01 > riftThresh && this.tickCounter - lastRift >= riftCd) {
         if (sideSign < 0.0F) {
            this.lastRiftTickL = this.tickCounter;
         } else {
            this.lastRiftTickR = this.tickCounter;
         }
         int riftCount = surge ? 2 : 1;
         for (int k = 0; k < riftCount; k++) {
            Vector3f basePt = (k == 0) ? tip0 : tip2;
            float outOff = surge
               ? ((k == 0 ? 0.56F : 0.92F) + nextFloat() * 0.36F)
               : (0.32F + nextFloat() * 0.24F);
            float backOff = (k == 0 ? 0.16F : 0.44F) + (nextFloat() - 0.5F) * 0.32F;
            float yOff = surge
               ? ((k == 0 ? 0.32F : -0.46F) + (nextFloat() - 0.5F) * 0.26F)
               : (0.06F + (nextFloat() - 0.5F) * 0.24F);
            double rx = anchorCamPos.x + basePt.x + this.tmpOut.x * outOff + this.tmpBack.x * backOff;
            double ry = anchorCamPos.y + basePt.y + this.tmpOut.y * outOff + yOff;
            double rz = anchorCamPos.z + basePt.z + this.tmpOut.z * outOff + this.tmpBack.z * backOff;

            // 贴合图集内 45° 斜向爪裂的原始构图，保持主轴微外倾而非横倒
            this.tmpC.set(this.tmpOut).mul(0.18F + nextFloat() * 0.18F)
               .fma(0.95F * (k == 0 ? 1.0F : -0.92F), this.tmpDown)
               .fma((nextFloat() - 0.5F) * 0.24F, this.tmpBack);
            safeNormalize(this.tmpC, sideSign * 0.20F, -0.96F, 0.08F);

            int cell = pickRiftCell(k);
            float hw = surge ? (0.86F + nextFloat() * 0.38F) : (0.56F + nextFloat() * 0.20F);
            float hh = surge ? (1.04F + nextFloat() * 0.48F) : (0.68F + nextFloat() * 0.22F);
            spawnVoidRift(
               rx, ry, rz,
               this.tmpOut.x * 0.028F, (k == 0 ? 0.006F : -0.014F), this.tmpOut.z * 0.028F,
               this.tmpC, hw, hh, cell, sideSign > 0.0F,
               (0.72F + 0.26F * nextFloat()) * goldScale,
               surge ? 0.96F : 0.84F,
               surge ? (18 + (int)(nextFloat() * 7.0F)) : 13
            );
         }
      }

      // 3. 层 3：2x2 暗曜龙鳞/焦焰残膜碎屑满屏抛洒风暴（强化主次尺度层次与前景色深）
      int shardCount = surge
         ? (7 + (flapDownImpulse01 > 0.45F ? 3 : 0))
         : (2 + (flapDownImpulse01 > 0.65F ? 1 : 0));
      for (int i = 0; i < shardCount; i++) {
         int fIdx = (this.tickCounter + i) % wingMesh.fingerCount();
         Vector3f srcPt = ((i & 1) == 0) ? wingMesh.fingerTipRel(fIdx) : wingMesh.scallopMidRel(fIdx);
         double sx = anchorCamPos.x + srcPt.x + (nextFloat() - 0.5F) * 0.38D;
         double sy = anchorCamPos.y + srcPt.y + (nextFloat() - 0.5F) * 0.32D;
         double sz = anchorCamPos.z + srcPt.z + (nextFloat() - 0.5F) * 0.38D;

         float outSpd = (surge ? 0.12F : 0.06F) + nextFloat() * (surge ? 0.18F : 0.08F);
         float downSpd = (0.03F + flapDownImpulse01 * 0.10F) + (nextFloat() - 0.25F) * 0.09F;
         float fbSpread = (nextFloat() - 0.42F) * (surge ? 0.24F : 0.10F);
         float vx = this.tmpOut.x * outSpd + this.tmpBack.x * fbSpread + (nextFloat() - 0.5F) * 0.05F;
         float vy = this.tmpOut.y * outSpd - downSpd + (nextFloat() - 0.30F) * 0.07F;
         float vz = this.tmpOut.z * outSpd + this.tmpBack.z * fbSpread + (nextFloat() - 0.5F) * 0.05F;

         boolean heroBlade = surge && i < 2 && nextFloat() > 0.38F;
         float size = heroBlade
            ? (0.34F + nextFloat() * 0.18F)
            : (surge ? (0.15F + nextFloat() * 0.21F) : (0.11F + nextFloat() * 0.14F));
         int cell = heroBlade ? (nextFloat() > 0.40F ? 2 : 0) : (int)(nextFloat() * 3.999F);
         spawnWingShard(
            sx, sy, sz, vx, vy, vz,
            size, cell,
            (0.68F + 0.32F * nextFloat()) * goldScale,
            surge ? 0.98F : 0.86F,
            20 + (int)(nextFloat() * 18.0F)
         );
      }
   }

   /** 每 tick 复用暗曜鳞片碎屑与深渊爪痕空间裂口至游动龙躯（沿龙肋抛洒黑曜碎甲，龙爪与尾尖撕开空间裂隙）。 */
   public void emitDragonSpineStormTick(
      DraconicSpineBuilder builder,
      Vec3 anchorCamPos,
      float form01,
      boolean surge
   ) {
      int n = builder.frameCount();
      if (n < 4 || anchorCamPos == null) {
         return;
      }
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      this.dominantSurge = surge;
      float goldScale = formGoldScale(form01);
      int clawCnt = builder.clawCount();

      // 1. 沿龙躯侧肋与四只龙爪抛洒 2x2 黑曜鳞片与焦焰碎屑
      int shardCount = surge ? 6 : 2;
      for (int i = 0; i < shardCount; i++) {
         double sx, sy, sz;
         float vx, vy, vz;
         if (clawCnt > 0 && i == 0) {
            int cIdx = (this.tickCounter + i) % clawCnt;
            Vector3f cp = builder.clawRel(cIdx);
            int refSeg = cIdx < 2 ? Math.min(n - 2, Math.max(1, n / 5)) : Math.min(n - 2, Math.max(2, (n * 3) / 5));
            Vector3f tang = builder.tangentAt(refSeg);
            sx = anchorCamPos.x + cp.x + (nextFloat() - 0.5F) * 0.24D;
            sy = anchorCamPos.y + cp.y + (nextFloat() - 0.5F) * 0.22D;
            sz = anchorCamPos.z + cp.z + (nextFloat() - 0.5F) * 0.24D;
            float trailSpd = surge ? 0.14F : 0.08F;
            vx = tang.x * trailSpd + (nextFloat() - 0.5F) * 0.09F;
            vy = tang.y * trailSpd - 0.03F + (nextFloat() - 0.5F) * 0.07F;
            vz = tang.z * trailSpd + (nextFloat() - 0.5F) * 0.09F;
         } else {
            int seg = Math.min(n - 2, 1 + (int)(nextFloat() * Math.max(1, n - 3)));
            Vector3f p = builder.pointAt(seg);
            Vector3f norm = builder.normalAt(seg);
            Vector3f binorm = builder.binormalAt(seg);
            Vector3f tang = builder.tangentAt(seg);
            float ang = nextFloat() * 6.283185F;
            float ca = Mth.cos(ang);
            float sa = Mth.sin(ang);
            float offR = 0.34F + nextFloat() * 0.28F;
            float radX = binorm.x * ca + norm.x * sa;
            float radY = binorm.y * ca + norm.y * sa;
            float radZ = binorm.z * ca + norm.z * sa;
            sx = anchorCamPos.x + p.x + radX * offR;
            sy = anchorCamPos.y + p.y + radY * offR;
            sz = anchorCamPos.z + p.z + radZ * offR;
            float outSpd = (surge ? 0.075F : 0.040F) + nextFloat() * (surge ? 0.085F : 0.045F);
            float backSpd = (surge ? 0.115F : 0.065F) + nextFloat() * 0.065F;
            vx = radX * outSpd + tang.x * backSpd;
            vy = radY * outSpd + tang.y * backSpd - 0.02F;
            vz = radZ * outSpd + tang.z * backSpd;
         }

         boolean heroScale = surge && i == 0 && nextFloat() > 0.35F;
         float size = heroScale
            ? (0.26F + nextFloat() * 0.14F)
            : (surge ? (0.14F + nextFloat() * 0.17F) : (0.10F + nextFloat() * 0.12F));
         int cell = heroScale ? (nextFloat() > 0.45F ? 2 : 0) : (int)(nextFloat() * 3.999F);
         spawnWingShard(
            sx, sy, sz, vx, vy, vz,
            size, cell,
            (0.66F + 0.34F * nextFloat()) * goldScale,
            surge ? 0.96F : 0.84F,
            18 + (int)(nextFloat() * 16.0F)
         );
      }

      // 2. 龙爪抓空与尾尖横扫周期性撕开深渊空间裂口（含黑洞裂芯与自动电弧）
      int riftCd = surge ? 9 : 20;
      if (this.tickCounter - this.lastSpineRiftTick >= riftCd) {
         this.lastSpineRiftTick = this.tickCounter;
         int cycleIdx = this.tickCounter / Math.max(1, riftCd);
         double rx, ry, rz;
         float driftX, driftY, driftZ;
         boolean mirrorU;
         if (clawCnt > 0 && (cycleIdx % 3) != 2) {
            int cIdx = cycleIdx % clawCnt;
            Vector3f cp = builder.clawRel(cIdx);
            int refSeg = cIdx < 2 ? Math.min(n - 2, Math.max(1, n / 5)) : Math.min(n - 2, Math.max(2, (n * 3) / 5));
            Vector3f tang = builder.tangentAt(refSeg);
            Vector3f up = builder.normalAt(refSeg);
            Vector3f right = builder.binormalAt(refSeg);
            float sideSign = (cIdx & 1) == 0 ? -1.0F : 1.0F;
            mirrorU = sideSign > 0.0F;
            rx = anchorCamPos.x + cp.x + right.x * (sideSign * 0.34F) - tang.x * 0.24F;
            ry = anchorCamPos.y + cp.y - 0.14D;
            rz = anchorCamPos.z + cp.z + right.z * (sideSign * 0.34F) - tang.z * 0.24F;
            this.tmpC.set(up).mul(-0.82F).fma(sideSign * 0.34F, right).fma(-0.46F, tang);
            safeNormalize(this.tmpC, sideSign * 0.30F, -0.88F, 0.25F);
            driftX = tang.x * 0.032F;
            driftY = -0.012F;
            driftZ = tang.z * 0.032F;
         } else {
            Vector3f tip = builder.tailTipRel();
            Vector3f tang = builder.tangentAt(n - 1);
            Vector3f up = builder.normalAt(n - 1);
            mirrorU = (cycleIdx & 1) == 0;
            rx = anchorCamPos.x + tip.x + tang.x * 0.28D;
            ry = anchorCamPos.y + tip.y;
            rz = anchorCamPos.z + tip.z + tang.z * 0.28D;
            this.tmpC.set(up).mul(-0.76F).fma(0.65F, tang);
            safeNormalize(this.tmpC, 0.25F, -0.86F, 0.35F);
            driftX = tang.x * 0.045F;
            driftY = 0.0F;
            driftZ = tang.z * 0.045F;
         }

         float hw = surge ? (0.68F + nextFloat() * 0.26F) : (0.48F + nextFloat() * 0.18F);
         float hh = surge ? (0.86F + nextFloat() * 0.34F) : (0.60F + nextFloat() * 0.22F);
         spawnVoidRift(
            rx, ry, rz,
            driftX, driftY, driftZ,
            this.tmpC, hw, hh, pickRiftCell(cycleIdx & 1), mirrorU,
            (0.74F + 0.26F * nextFloat()) * goldScale,
            surge ? 0.95F : 0.84F,
            surge ? (16 + (int)(nextFloat() * 6.0F)) : (12 + (int)(nextFloat() * 4.0F))
         );
      }
   }

   public boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = NightfallShaders.inkVfxBody;
      if (shader == null || !hasActiveWork()) {
         return false;
      }
      int seq = ctx.frameCounter();
      if (this.renderedBodySeq == seq) {
         return false;
      }
      this.renderedBodySeq = seq;
      rebuildVbosIfNeeded(frame, seq);
      boolean drew = false;
      if (this.gustVerts > 0 && this.gustVbo != null) {
         NightfallInkVfxRenderer.drawOverlayVbo(this.gustVbo, shader, frame, ctx, true, 3.0F, this.dominantForm01, 1.04F, NightfallShaders.vfxWingGustTexId());
         drew = true;
      }
      if (this.riftVerts > 0 && this.riftVbo != null) {
         NightfallInkVfxRenderer.drawOverlayVbo(this.riftVbo, shader, frame, ctx, true, 4.0F, this.dominantForm01, 1.05F, NightfallShaders.vfxVoidClawRiftTexId());
         drew = true;
      }
      if (this.shardVerts > 0 && this.shardVbo != null) {
         NightfallInkVfxRenderer.drawOverlayVbo(this.shardVbo, shader, frame, ctx, true, 5.0F, this.dominantForm01, 1.00F, NightfallShaders.vfxWingShardsTexId());
         drew = true;
      }
      return drew;
   }

   public boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = NightfallShaders.inkVfxHdr;
      if (shader == null || !hasActiveWork()) {
         return false;
      }
      int seq = ctx.frameCounter();
      if (this.renderedHdrSeq == seq) {
         return false;
      }
      this.renderedHdrSeq = seq;
      rebuildVbosIfNeeded(frame, seq);
      boolean drew = false;
      float hdrBoost = this.dominantSurge ? 1.24F : 1.08F;
      if (this.gustVerts > 0 && this.gustVbo != null) {
         NightfallInkVfxRenderer.drawOverlayVbo(this.gustVbo, shader, frame, ctx, false, 3.0F, this.dominantForm01, hdrBoost * 1.02F, NightfallShaders.vfxWingGustTexId());
         drew = true;
      }
      if (this.riftVerts > 0 && this.riftVbo != null) {
         NightfallInkVfxRenderer.drawOverlayVbo(this.riftVbo, shader, frame, ctx, false, 4.0F, this.dominantForm01, hdrBoost * 1.12F, NightfallShaders.vfxVoidClawRiftTexId());
         drew = true;
      }
      if (this.shardVerts > 0 && this.shardVbo != null) {
         NightfallInkVfxRenderer.drawOverlayVbo(this.shardVbo, shader, frame, ctx, false, 5.0F, this.dominantForm01, hdrBoost * 1.08F, NightfallShaders.vfxWingShardsTexId());
         drew = true;
      }
      return drew;
   }

   private void rebuildVbosIfNeeded(FxFrame frame, int frameSeq) {
      if (this.builtFrameSeq == frameSeq) {
         return;
      }
      this.builtFrameSeq = frameSeq;
      this.gustVerts = 0;
      this.riftVerts = 0;
      this.shardVerts = 0;
      float pt = frame.partialTick;

      // 1. Mode 3: 弯月裂空墨风弧
      this.gustBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      try {
         for (CrescentGustSlot g : this.gusts) {
            if (!g.active) continue;
            float t = (g.age + pt) / (float)Math.max(1, g.maxAge);
            if (t >= 1.0F) continue;
            float ease = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
            float rad = Mth.lerp(ease, g.rStart, g.rEnd);
            float fadeIn = Mth.clamp(t * 7.0F, 0.0F, 1.0F);
            float fadeOut = 1.0F - Mth.clamp((t - 0.30F) / 0.70F, 0.0F, 1.0F);
            float a = g.alpha * fadeIn * fadeOut;
            if (a <= 0.015F) continue;

            float cx = (float)(g.cx + g.vx * pt - frame.camera.x);
            float cy = (float)(g.cy + g.vy * pt - frame.camera.y);
            float cz = (float)(g.cz + g.vz * pt - frame.camera.z);
            float ox = g.outX * rad, oy = g.outY * rad, oz = g.outZ * rad;
            float sx = g.sweepX * rad, sy = g.sweepY * rad, sz = g.sweepZ * rad;
            // u=0 位于贴图左侧外凸熔金锋刃，映射到 +outAxis 使锋芒朝外劈出
            NightfallInkVfxRenderer.putQuad(
               this.gustBuffer,
               cx + ox - sx, cy + oy - sy, cz + oz - sz, 0.0F, 0.0F,
               cx - ox - sx, cy - oy - sy, cz - oz - sz, 1.0F, 0.0F,
               cx - ox + sx, cy - oy + sy, cz - oz + sz, 1.0F, 1.0F,
               cx + ox + sx, cy + oy + sy, cz + oz + sz, 0.0F, 1.0F,
               g.goldBias, 1.0F - t, g.seed01, a
            );
            this.gustVerts += 6;
         }
      } finally {
         this.gustVbo = uploadDynamicVbo(this.gustBuffer, this.gustVbo, this.gustVerts);
      }

      // 2. Mode 4: 2x2 深渊空间撕裂爪痕
      this.riftBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      try {
         for (VoidRiftSlot r : this.rifts) {
            if (!r.active) continue;
            float t = (r.age + pt) / (float)Math.max(1, r.maxAge);
            if (t >= 1.0F) continue;
            float openScale = Mth.clamp(t * 6.5F, 0.35F, 1.06F);
            float closeScale = 1.0F - 0.30F * Mth.clamp((t - 0.65F) / 0.35F, 0.0F, 1.0F);
            float scale = openScale * closeScale;
            float fadeIn = Mth.clamp(t * 8.0F, 0.0F, 1.0F);
            float fadeOut = 1.0F - Mth.clamp((t - 0.50F) / 0.50F, 0.0F, 1.0F);
            float a = r.alpha * fadeIn * fadeOut;
            if (a <= 0.015F) continue;

            float cx = (float)(r.cx + r.vx * pt - frame.camera.x);
            float cy = (float)(r.cy + r.vy * pt - frame.camera.y);
            float cz = (float)(r.cz + r.vz * pt - frame.camera.z);

            // 沿裂口主轴定纵向，横轴自动面向相机垂直展开，保持 3D 斜切透视且避免侧视角压扁
            this.tmpU.set(r.axisX, r.axisY, r.axisZ);
            this.tmpV.set(-cx, -cy, -cz).cross(this.tmpU);
            if (this.tmpV.lengthSquared() < 1.0E-6F) {
               this.tmpV.set(frame.left);
            } else {
               this.tmpV.normalize();
            }
            float hw = r.halfW * scale;
            float hh = r.halfH * scale;
            float wx = this.tmpV.x * hw, wy = this.tmpV.y * hw, wz = this.tmpV.z * hw;
            float hx = this.tmpU.x * hh, hy = this.tmpU.y * hh, hz = this.tmpU.z * hh;

            int col = r.cellIndex & 1;
            int row = (r.cellIndex >> 1) & 1;
            float uMin = col * 0.5F + 0.01F;
            float uMax = col * 0.5F + 0.49F;
            float vMin = row * 0.5F + 0.01F;
            float vMax = row * 0.5F + 0.49F;
            float uL = r.mirrorU ? uMax : uMin;
            float uR = r.mirrorU ? uMin : uMax;

            NightfallInkVfxRenderer.putQuad(
               this.riftBuffer,
               cx - wx - hx, cy - wy - hy, cz - wz - hz, uL, vMin,
               cx + wx - hx, cy + wy - hy, cz + wz - hz, uR, vMin,
               cx + wx + hx, cy + wy + hy, cz + wz + hz, uR, vMax,
               cx - wx + hx, cy - wy + hy, cz - wz + hz, uL, vMax,
               r.goldBias, 1.0F - t, r.seed01, a
            );
            this.riftVerts += 6;
         }
      } finally {
         this.riftVbo = uploadDynamicVbo(this.riftBuffer, this.riftVbo, this.riftVerts);
      }

      // 3. Mode 5: 2x2 暗曜龙鳞与焦焰残膜碎屑
      this.shardBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      try {
         for (WingShardSlot s : this.shards) {
            if (!s.active) continue;
            float t = (s.age + pt) / (float)Math.max(1, s.maxAge);
            if (t >= 1.0F) continue;
            float fadeIn = Mth.clamp(t * 7.0F, 0.0F, 1.0F);
            float fadeOut = 1.0F - Mth.clamp((t - 0.55F) / 0.45F, 0.0F, 1.0F);
            float a = s.alpha * fadeIn * fadeOut;
            if (a <= 0.015F) continue;

            float cx = (float)(s.x + s.vx * pt - frame.camera.x);
            float cy = (float)(s.y + s.vy * pt - frame.camera.y);
            float cz = (float)(s.z + s.vz * pt - frame.camera.z);
            float r = s.size * (0.85F + 0.25F * (1.0F - t));
            float ang = s.angle + s.angVel * pt;
            float cs = Mth.cos(ang);
            float sn = Mth.sin(ang);

            this.tmpU.set(frame.left).mul(r * cs).fma(r * sn, frame.up);
            this.tmpV.set(frame.up).mul(r * cs).fma(-r * sn, frame.left);
            float ux = this.tmpU.x, uy = this.tmpU.y, uz = this.tmpU.z;
            float vx = this.tmpV.x, vy = this.tmpV.y, vz = this.tmpV.z;

            int col = s.cellIndex & 1;
            int row = (s.cellIndex >> 1) & 1;
            float u0 = col * 0.5F + 0.01F;
            float u1 = col * 0.5F + 0.49F;
            float v0 = row * 0.5F + 0.01F;
            float v1 = row * 0.5F + 0.49F;

            NightfallInkVfxRenderer.putQuad(
               this.shardBuffer,
               cx - ux - vx, cy - uy - vy, cz - uz - vz, u0, v0,
               cx + ux - vx, cy + uy - vy, cz + uz - vz, u1, v0,
               cx + ux + vx, cy + uy + vy, cz + uz + vz, u1, v1,
               cx - ux + vx, cy - uy + vy, cz - uz + vz, u0, v1,
               s.goldBias, 1.0F - t, s.seed01, a
            );
            this.shardVerts += 6;
         }
      } finally {
         this.shardVbo = uploadDynamicVbo(this.shardBuffer, this.shardVbo, this.shardVerts);
      }
   }

   @Nullable
   private static VertexBuffer uploadDynamicVbo(BufferBuilder buf, @Nullable VertexBuffer vbo, int verts) {
      BufferBuilder.RenderedBuffer rendered = buf.endOrDiscardIfEmpty();
      if (rendered != null && verts > 0) {
         if (vbo == null) {
            vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         }
         vbo.bind();
         vbo.upload(rendered);
         VertexBuffer.unbind();
      } else if (rendered != null) {
         rendered.release();
      }
      return vbo;
   }

   void setDominantContext(float form01, boolean surge) {
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      this.dominantSurge = surge;
   }

   /** 供常驻奇观同步风暴层形态与爆发上下文。 */
   public void setPresenceDominantContext(float form01, boolean surge) {
      setDominantContext(form01, surge);
   }

   /** 供常驻奇观提交弯月墨风弧（自动应用形态金色缩放，一态不含暖金）。 */
   public void spawnPresenceCrescentGust(
      double cx, double cy, double cz,
      float vx, float vy, float vz,
      Vector3f outAxis, Vector3f sweepAxis,
      float rStart, float rEnd, float form01, float goldBias, float alpha, int maxAge
   ) {
      spawnCrescentGust(cx, cy, cz, vx, vy, vz, outAxis, sweepAxis, rStart, rEnd,
         goldBias * formGoldScale(form01), alpha, maxAge);
   }

   /** 供常驻奇观提交深渊空间撕裂爪痕（一态关闭暖金通道）。 */
   public void spawnPresenceVoidRift(
      double cx, double cy, double cz,
      float vx, float vy, float vz,
      Vector3f axis, float halfW, float halfH, int cellIndex, boolean mirrorU,
      float form01, float goldBias, float alpha, int maxAge
   ) {
      spawnVoidRift(cx, cy, cz, vx, vy, vz, axis, halfW, halfH, cellIndex, mirrorU,
         goldBias * formGoldScale(form01), alpha, maxAge);
   }

   /** 供常驻奇观提交翻滚暗曜龙鳞碎屑（一态关闭暖金通道）。 */
   public void spawnPresenceObsidianShard(
      double x, double y, double z,
      float vx, float vy, float vz,
      float gravity, float size, int cellIndex, float form01, float goldBias, float alpha, int maxAge
   ) {
      spawnObsidianShard(x, y, z, vx, vy, vz, gravity, size, cellIndex,
         goldBias * formGoldScale(form01), alpha, maxAge);
   }

   void spawnCrescentGust(
      double cx, double cy, double cz,
      float vx, float vy, float vz,
      Vector3f outAxis, Vector3f sweepAxis,
      float rStart, float rEnd, float goldBias, float alpha, int maxAge
   ) {
      CrescentGustSlot target = null;
      int oldest = -1;
      for (CrescentGustSlot g : this.gusts) {
         if (!g.active) {
            target = g;
            break;
         }
         if (g.age > oldest) {
            oldest = g.age;
            target = g;
         }
      }
      if (target == null) return;
      target.active = true;
      target.cx = cx; target.cy = cy; target.cz = cz;
      target.vx = vx; target.vy = vy; target.vz = vz;
      target.outX = outAxis.x; target.outY = outAxis.y; target.outZ = outAxis.z;
      target.sweepX = sweepAxis.x; target.sweepY = sweepAxis.y; target.sweepZ = sweepAxis.z;
      target.rStart = rStart;
      target.rEnd = rEnd;
      target.goldBias = Mth.clamp(goldBias, 0.0F, 1.0F);
      target.alpha = Mth.clamp(alpha, 0.10F, 1.0F);
      target.seed01 = nextFloat();
      target.age = 0;
      target.maxAge = Mth.clamp(maxAge, 8, 28);
   }

   void spawnVoidRift(
      double cx, double cy, double cz,
      float vx, float vy, float vz,
      Vector3f axis, float halfW, float halfH, int cellIndex, boolean mirrorU,
      float goldBias, float alpha, int maxAge
   ) {
      VoidRiftSlot target = null;
      int oldest = -1;
      for (VoidRiftSlot r : this.rifts) {
         if (!r.active) {
            target = r;
            break;
         }
         if (r.age > oldest) {
            oldest = r.age;
            target = r;
         }
      }
      if (target == null) return;
      target.active = true;
      target.cx = cx; target.cy = cy; target.cz = cz;
      target.vx = vx; target.vy = vy; target.vz = vz;
      target.axisX = axis.x; target.axisY = axis.y; target.axisZ = axis.z;
      target.halfW = halfW;
      target.halfH = halfH;
      target.cellIndex = cellIndex & 3;
      target.mirrorU = mirrorU;
      target.goldBias = Mth.clamp(goldBias, 0.0F, 1.0F);
      target.alpha = Mth.clamp(alpha, 0.10F, 1.0F);
      target.seed01 = nextFloat();
      target.age = 0;
      target.maxAge = Mth.clamp(maxAge, 8, 32);
   }

   private void spawnWingShard(
      double x, double y, double z,
      float vx, float vy, float vz,
      float size, int cellIndex, float goldBias, float alpha, int maxAge
   ) {
      spawnObsidianShard(x, y, z, vx, vy, vz, 0.0042F, size, cellIndex, goldBias, alpha, maxAge);
   }

   void spawnObsidianShard(
      double x, double y, double z,
      float vx, float vy, float vz,
      float gravity, float size, int cellIndex, float goldBias, float alpha, int maxAge
   ) {
      WingShardSlot target = null;
      int oldest = -1;
      for (WingShardSlot s : this.shards) {
         if (!s.active) {
            target = s;
            break;
         }
         if (s.age > oldest) {
            oldest = s.age;
            target = s;
         }
      }
      if (target == null) return;
      target.active = true;
      target.x = x; target.y = y; target.z = z;
      target.vx = vx; target.vy = vy; target.vz = vz;
      target.swirlX = (nextFloat() - 0.5F) * 2.0F;
      target.swirlZ = (nextFloat() - 0.5F) * 2.0F;
      target.gravity = gravity;
      target.size = size;
      target.angle = nextFloat() * 6.283185F;
      target.angVel = (nextFloat() - 0.5F) * 0.46F;
      target.cellIndex = cellIndex & 3;
      target.goldBias = Mth.clamp(goldBias, 0.0F, 1.0F);
      target.alpha = Mth.clamp(alpha, 0.10F, 1.0F);
      target.seed01 = nextFloat();
      target.age = 0;
      target.maxAge = Mth.clamp(maxAge, 10, 48);
   }

   private int pickRiftCell(int order) {
      float r = nextFloat();
      if (order == 0) {
         return r < 0.45F ? 1 : (r < 0.78F ? 0 : 3);
      }
      return r < 0.42F ? 3 : (r < 0.74F ? 2 : 1);
   }

   private static void orthoAgainst(Vector3f v, Vector3f refUnit) {
      float d = v.dot(refUnit);
      v.fma(-d, refUnit);
      safeNormalize(v, 0.0F, 1.0F, 0.0F);
   }

   private static void safeNormalize(Vector3f v, float fx, float fy, float fz) {
      float l2 = v.lengthSquared();
      if (l2 > 1.0E-8F) {
         v.mul(1.0F / Mth.sqrt(l2));
      } else {
         v.set(fx, fy, fz);
      }
   }

   private static float formGoldScale(float form01) {
      if (form01 < 0.28F) {
         return 0.0F;
      }
      if (form01 < 0.72F) {
         return 1.0F;
      }
      return 0.86F;
   }

   private float nextFloat() {
      int x = this.rngState;
      x ^= x << 13;
      x ^= x >>> 17;
      x ^= x << 5;
      this.rngState = x;
      return (x & 0x7FFFFFFF) / (float)0x7FFFFFFF;
   }
}
