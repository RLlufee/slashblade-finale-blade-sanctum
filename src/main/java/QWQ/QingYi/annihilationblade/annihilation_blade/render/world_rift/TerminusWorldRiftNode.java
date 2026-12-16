package QWQ.QingYi.annihilationblade.annihilation_blade.render.world_rift;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.WorldRiftPattern;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import QWQ.QingYi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationblade.render_engine.mesh.MeshPlaneSlicer;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SE 2「裂界·因果伤痕（神威）」单奇点节点状态、物理半径包络与 TBO 螺旋粒子发射器。
 * <p>
 * 自 {@link TerminusWorldRiftFx} 拆出以保持全部类严格 {@code < 1,000} 行、职责清晰内聚。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusWorldRiftNode {
   final int entityId;
   Vec3 foot;
   Vec3 center;
   float width;
   float height;
   final Vector3f axisN;
   final Vector3f axisU;
   final Vector3f axisV;
   final boolean linkageMode;
   final float spinSign;
   final int seedByte;
   int startAge;
   int snapAge;
   boolean snapped;
   boolean causalityHandoff;
   boolean openCueFired;
   boolean snapFeedbackFired;
   boolean implodeCueFired;
   boolean snapRippleEmitted;
   boolean sealRippleEmitted;

   @Nullable EntityMeshCapture.CapturedMesh capturedMesh;
   @Nullable MeshPlaneSlicer.SplitMesh splitMesh;
   @Nullable ResourceLocation splitSkin;
   @Nullable Vector3f slashNormal;
   @Nullable Vector3f slideDir;
   float initialSplitProg;

   TerminusWorldRiftNode(
      int entityId, Vec3 foot, Vec3 center, float width, float height,
      Vector3f axisN, Vector3f axisU, Vector3f axisV, boolean linkageMode, float spinSign,
      int startAge, int snapAge,
      @Nullable EntityMeshCapture.CapturedMesh capturedMesh,
      @Nullable MeshPlaneSlicer.SplitMesh splitMesh,
      @Nullable ResourceLocation splitSkin,
      @Nullable Vector3f slashNormal,
      @Nullable Vector3f slideDir,
      float initialSplitProg,
      int seedByte
   ) {
      this.entityId = entityId;
      this.foot = foot;
      this.center = center;
      this.width = width;
      this.height = height;
      this.axisN = axisN;
      this.axisU = axisU;
      this.axisV = axisV;
      this.linkageMode = linkageMode;
      this.spinSign = spinSign;
      this.startAge = startAge;
      this.snapAge = snapAge;
      this.capturedMesh = capturedMesh;
      this.splitMesh = splitMesh;
      this.splitSkin = splitSkin;
      this.slashNormal = slashNormal;
      this.slideDir = slideDir;
      this.initialSplitProg = initialSplitProg;
      this.seedByte = seedByte & 0xFF;
   }

   /** 按提示方向或相机朝向构造奇点固定 3D 局部正交架 (axisN, axisU, axisV)，绝不使用面向相机的平面纸片。 */
   static TerminusWorldRiftNode create(
      int entityId, Vec3 foot, Vec3 center, float width, float height, @Nullable Vec3 hintDir,
      boolean linkage, int index, int startAge, int snapAge,
      @Nullable EntityMeshCapture.CapturedMesh captured,
      @Nullable MeshPlaneSlicer.SplitMesh splitMesh,
      @Nullable ResourceLocation splitSkin,
      @Nullable Vector3f slashNormal,
      @Nullable Vector3f slideDir,
      float initialSplitProg,
      RandomSource random
   ) {
      Vector3f axisN;
      if (hintDir != null && hintDir.lengthSqr() > 1.0E-4) {
         axisN = new Vector3f((float)hintDir.x, (float)hintDir.y * 0.35F, (float)hintDir.z).normalize();
      } else {
         Minecraft mc = Minecraft.getInstance();
         if (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null) {
            Vec3 toCam = mc.gameRenderer.getMainCamera().getPosition().subtract(center);
            axisN = toCam.lengthSqr() > 0.01
               ? new Vector3f((float)toCam.x, (float)toCam.y * 0.30F, (float)toCam.z).normalize()
               : FxMath.randomUnit(random);
         } else {
            axisN = FxMath.randomUnit(random);
         }
      }
      if (Math.abs(axisN.y) > 0.84F) {
         axisN.set(Mth.cos(index * 1.7F + random.nextFloat()), 0.24F, Mth.sin(index * 1.7F + random.nextFloat())).normalize();
      }
      Vector3f axisU = FxMath.perpendicular(axisN);
      Vector3f axisV = new Vector3f(axisN).cross(axisU).normalize();
      float spinSign = ((index & 1) == 0) ? 1.0F : -1.0F;
      return new TerminusWorldRiftNode(
         entityId, foot, center, width, height, axisN, axisU, axisV, linkage, spinSign,
         startAge, snapAge, captured, splitMesh, splitSkin, slashNormal, slideDir, initialSplitProg, random.nextInt(256)
      );
   }

   void attachDankongSplit(TerminusDankongRiftBridge.HandoffCorpse h) {
      this.foot = h.feetPos();
      this.center = h.centerPos();
      this.splitMesh = h.splitMesh();
      this.splitSkin = h.skinTexture();
      this.slashNormal = new Vector3f(h.slashNormal());
      this.slideDir = new Vector3f(h.slideDir());
      this.initialSplitProg = h.splitProgress();
   }

   int lifetime() {
      return this.linkageMode ? WorldRiftPattern.LINKAGE_NODE_LIFETIME : WorldRiftPattern.NODE_LIFETIME;
   }

   int endAge() {
      return this.startAge < 0 ? 0 : (this.startAge + this.lifetime());
   }

   float suckDuration() {
      return this.linkageMode
         ? (float)(WorldRiftPattern.LINKAGE_SUCK_END - WorldRiftPattern.LINKAGE_SNAP_OFFSET)
         : (float)(WorldRiftPattern.SUCK_END_TICK - WorldRiftPattern.SNAP_TICK);
   }

   boolean isVisibleAt(float ageF) {
      return this.startAge >= 0 && ageF >= this.startAge && ageF <= this.endAge();
   }

   float sinceSnap(float ageF) {
      return this.snapAge < 0 ? -1.0F : (ageF - this.snapAge);
   }

   float openFactor(float ageF) {
      float local = ageF - this.startAge;
      return FxMath.easeOutCubic(FxMath.window(local, 0.0F, (float)WorldRiftPattern.OPEN_END_TICK));
   }

   float vortexEnvelope(float ageF) {
      float local = ageF - this.startAge;
      float in = FxMath.window(local, 0.0F, 2.5F);
      float out = 1.0F - FxMath.window(local, this.lifetime() - 6.0F, (float)this.lifetime());
      return Mth.clamp(in * out, 0.0F, 1.0F);
   }

   float effectRadius(float globalScale) {
      // 拓宽潮汐吸积外径（僵尸≈2.30m），令相对论哈勃星云盘与引力透镜拥有宏大构图空间
      return Math.max(2.10F, Math.max(this.width * 1.80F, this.height * 1.18F)) * globalScale;
   }

   float blackHoleRadius(float ageF, float globalScale) {
      float open = this.openFactor(ageF);
      float sinceSnap = this.sinceSnap(ageF);
      // 严控事件视界阴影半径比例（holeR/outerR ≈ 0.14~0.17），彻底杜绝硕大黑球挤占吸积盘与爱因斯坦双拱！
      float base = Math.max(0.24F, Math.min(0.54F, Math.max(this.width * 0.28F, this.height * 0.175F))) * globalScale;
      if (sinceSnap < 0.0F) {
         float twist = WorldRiftPattern.liveTwistProgress(ageF - this.startAge);
         return base * (0.34F + 0.52F * open + 0.18F * twist);
      }
      float suckDur = this.suckDuration();
      if (sinceSnap < suckDur) {
         float k = sinceSnap / suckDur;
         float swell = 1.0F + 0.24F * Mth.sin(k * (float)Math.PI);
         return base * swell;
      }
      float closeK = FxMath.window(sinceSnap, suckDur, suckDur + 5.5F);
      return base * Math.max(0.0F, 1.0F - closeK * closeK);
   }

   /**
    * 为单个活跃奇点向 GPU TBO 粒子池注入极度克制的外围顺流向心微尘与沿裂轴爆发星丝：
    * <ul>
    *   <li>严禁在奇点中心纯黑视界核（{@code r < 1.35 * holeR}）生成或穿行任何高亮粒子，100% 守住深邃负空间；</li>
    *   <li>大幅削减 75% 无序外围长条（告别「满屏撒牙签」与「粉色海胆黑洞」），只用稀疏细锐冷靛微尘引导视线流向奇点。</li>
    * </ul>
    */
   void emitParticlesForTick(
      GpuParticles particles, RandomSource random, int currentAge, float scale,
      int colCyan, int colIndigo, int colMag, int colSilver
   ) {
      int local = currentAge - this.startAge;
      float outerR = this.effectRadius(scale);
      float holeR = this.blackHoleRadius(currentAge, scale);
      float sinceSnap = this.sinceSnap(currentAge);
      boolean isSnapBurst = (sinceSnap >= 0.0F && sinceSnap < 1.5F);

      // 蓄压期每 2 tick 才发射 2 根极细外围引导微尘，爆裂瞬间 6 根外围加速入涡流丝（严禁贴黑核发射！）
      if (!isSnapBurst && (local & 1) != 0) {
         return;
      }
      int streakCount = isSnapBurst ? 6 : (this.linkageMode ? 1 : 2);
      float minSpawnR = Math.max(holeR * 2.15F, outerR * 0.74F);
      float maxSpawnR = outerR * 1.18F;

      for (int p = 0; p < streakCount; p++) {
         float ang = random.nextFloat() * ((float)Math.PI * 2.0F);
         float rad = Mth.lerp(random.nextFloat(), minSpawnR, maxSpawnR);
         // 严格贴合吸积盘赤道附近平面，不漂在镜头与黑核正前方遮挡纯黑视界！
         float axOff = (random.nextFloat() - 0.5F) * outerR * 0.22F;
         float ca = Mth.cos(ang), sa = Mth.sin(ang);
         double px = this.center.x + this.axisU.x * (rad * ca) + this.axisV.x * (rad * sa) + this.axisN.x * axOff;
         double py = this.center.y + this.axisU.y * (rad * ca) + this.axisV.y * (rad * sa) + this.axisN.y * axOff;
         double pz = this.center.z + this.axisU.z * (rad * ca) + this.axisV.z * (rad * sa) + this.axisN.z * axOff;

         float tx = (-this.axisU.x * sa + this.axisV.x * ca) * this.spinSign;
         float ty = (-this.axisU.y * sa + this.axisV.y * ca) * this.spinSign;
         float tz = (-this.axisU.z * sa + this.axisV.z * ca) * this.spinSign;
         float inX = (float)(this.center.x - px), inY = (float)(this.center.y - py), inZ = (float)(this.center.z - pz);
         float invLen = 1.0F / Math.max(0.35F, (float)Math.sqrt(inX * inX + inY * inY + inZ * inZ));
         float speed = isSnapBurst ? 0.36F : 0.20F;
         // 严格冷靛深蓝 × 空间冰青为主，仅极稀疏 1/6 裂界品红点缀
         int col = (p == 5) ? colMag : ((p & 1) == 0 ? colCyan : colIndigo);

         particles.spawn(
            px, py, pz,
            tx * speed + inX * invLen * (speed * 0.42F),
            ty * speed + inY * invLen * (speed * 0.42F),
            tz * speed + inZ * invLen * (speed * 0.42F),
            this.center.x, this.center.y, this.center.z,
            this.axisN.x * this.spinSign, this.axisN.y * this.spinSign, this.axisN.z * this.spinSign,
            0.10F, isSnapBurst ? 0.026F : 0.018F, isSnapBurst ? 2.6F : 2.1F,
            col, isSnapBurst ? 2.4F : 1.55F, isSnapBurst ? 8 : 7,
            GpuParticles.Operator.KEPLER_VORTEX,
            GpuParticles.Shape.VELOCITY_STREAK
         );
      }

      // 临界裂界斩断：仅从奇点外沿（严禁从 center 炸出！）沿斜裂轴向左右迸发 4 枚纤锐星屑，呼应「线破圆」动势
      if (isSnapBurst) {
         float tearTilt = (0.28F + 0.14F * ((this.seedByte & 0x3F) / 63.0F)) * this.spinSign;
         float cT = Mth.cos(tearTilt), sT = Mth.sin(tearTilt);
         float dirX = this.axisU.x * cT + this.axisV.x * sT;
         float dirY = this.axisU.y * cT + this.axisV.y * sT;
         float dirZ = this.axisU.z * cT + this.axisV.z * sT;
         float rimR = Math.max(holeR * 1.95F, 0.72F);
         for (int c = 0; c < 4; c++) {
            float sign = (c & 1) == 0 ? 1.0F : -1.0F;
            float spread = (random.nextFloat() - 0.5F) * 0.24F;
            float vx = (dirX * sign + this.axisN.x * spread) * (0.26F + 0.18F * random.nextFloat());
            float vy = (dirY * sign + this.axisN.y * spread) * (0.26F + 0.18F * random.nextFloat());
            float vz = (dirZ * sign + this.axisN.z * spread) * (0.26F + 0.18F * random.nextFloat());
            double sx = this.center.x + dirX * (sign * rimR);
            double sy = this.center.y + dirY * (sign * rimR);
            double sz = this.center.z + dirZ * (sign * rimR);
            particles.spawn(
               sx, sy, sz, vx, vy, vz,
               this.center.x, this.center.y, this.center.z,
               this.axisN.x, this.axisN.y, this.axisN.z,
               0.08F, 0.028F, 2.2F,
               (c == 3) ? colMag : ((c & 1) == 0 ? colSilver : colCyan), 2.8F, 8,
               GpuParticles.Operator.GRAVITY_PULL, GpuParticles.Shape.DIAMOND_CRYSTAL
            );
         }
      }
   }
}
