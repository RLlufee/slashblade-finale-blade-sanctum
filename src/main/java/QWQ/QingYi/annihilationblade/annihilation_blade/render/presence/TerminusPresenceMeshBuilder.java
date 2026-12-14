package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃「裂隙牵引的游动碎镜群 × 倾斜破缺断轨」高层几何组装器（Step T2.2 重铸版）。
 * <p>
 * 继承 {@link TerminusPresencePrimitives}，按硬件 D24 深度自遮挡分层组装：
 * <ol>
 *   <li>中心空间撕裂口（纵向微倾 13.5°、非对称折线 + 2 条带暗缝短分叉 + 深黑凹槽腔写 D24 + 前/后不重合双层切面）；</li>
 *   <li>倾斜椭圆主断轨（3 段大气错落厚弧片）+ 3 段不同深度掠过裂口背后的修长交错短弧；</li>
 *   <li>8 片形态/尺度差异显著的不规则游动碎镜（精确多边形边缘距离 + 方向性局部切边权重 + 极薄暗晶侧壁）。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresenceMeshBuilder extends TerminusPresencePrimitives {
   // 中心裂口定位基准（与 TerminusPresencePhysics 严格一致）
   public static final float RIFT_BASE_UP = 1.30F;
   public static final float RIFT_BASE_BACK = 0.56F;
   private static final float RIFT_TILT_RAD = 0.235F;

   // 中心裂口非对称 17 节点骨架：t ∈ [0=下尖端 .. 1=上尖端]，含两处清晰错折且左右唇宽不对称
   private static final float[] RIFT_T = new float[]{
      0.00F, 0.06F, 0.13F, 0.20F, 0.26F, 0.31F, 0.37F, 0.44F,
      0.50F, 0.56F, 0.62F, 0.68F, 0.74F, 0.80F, 0.87F, 0.94F, 1.00F
   };
   private static final float[] RIFT_SPINE_X = new float[]{
      -0.018F, -0.011F, -0.004F, +0.009F, +0.022F, +0.030F, +0.014F, +0.003F,
      -0.005F, -0.014F, -0.024F, -0.032F, -0.014F, -0.003F, +0.008F, +0.016F, +0.022F
   };
   private static final float[] RIFT_W_LEFT = new float[]{
      0.00F, 0.09F, 0.22F, 0.42F, 0.62F, 0.88F, 0.74F, 0.96F,
      1.00F, 0.86F, 0.72F, 0.90F, 0.58F, 0.38F, 0.20F, 0.08F, 0.00F
   };
   private static final float[] RIFT_W_RIGHT = new float[]{
      0.00F, 0.06F, 0.18F, 0.34F, 0.56F, 0.64F, 0.84F, 0.92F,
      0.88F, 0.98F, 0.80F, 0.58F, 0.48F, 0.30F, 0.16F, 0.06F, 0.00F
   };

   // 8 片碎镜高度差异化的锐利不规则多边形顶点表（归一化 [-1, 1] 局部坐标，CCW 逆时针）
   private static final float[][][] SHARD_POLYS = new float[][][]{
      { { -0.62F, -0.84F }, { +0.44F, -0.96F }, { +0.92F, -0.18F }, { +0.58F, +0.86F }, { -0.34F, +1.00F }, { -0.88F, +0.16F } },
      { { -0.46F, -1.00F }, { +0.74F, -0.58F }, { +0.86F, +0.34F }, { +0.06F, +1.00F }, { -0.78F, +0.12F } },
      { { -0.18F, -0.98F }, { +0.88F, -0.26F }, { +0.54F, +0.76F }, { -0.52F, +0.96F }, { -0.82F, -0.14F } },
      { { -0.74F, -0.68F }, { +0.32F, -0.94F }, { +0.96F, -0.10F }, { +0.62F, +0.78F }, { -0.48F, +0.92F }, { -0.94F, +0.28F } },
      { { -0.28F, -1.00F }, { +0.66F, -0.44F }, { +0.78F, +0.26F }, { -0.08F, +1.00F }, { -0.74F, -0.10F } },
      { { -0.12F, -1.00F }, { +0.82F, -0.12F }, { +0.14F, +0.98F }, { -0.76F, +0.26F } },
      { { -0.58F, -0.90F }, { +0.52F, -0.82F }, { +0.94F, +0.06F }, { +0.38F, +0.96F }, { -0.62F, +0.74F }, { -0.86F, -0.18F } },
      { { -0.34F, -0.94F }, { +0.86F, -0.22F }, { +0.22F, +1.00F }, { -0.72F, +0.34F } }
   };

   // 倾斜主椭圆断轨 3 段大气错落弧片规格：{起始角(deg), 跨度(deg), 宽(m), 厚(m), 局部起点u0, 局部终点u1}
   private static final float[][] MAIN_ARC_SEGMENTS = new float[][]{
      {   8.0F, 88.0F, 0.019F, 0.009F, 0.00F, 0.30F },
      { 142.0F, 54.0F, 0.016F, 0.008F, 0.42F, 0.63F },
      { 252.0F, 34.0F, 0.014F, 0.007F, 0.76F, 0.92F }
   };

   // 背后深景掠过裂口的 3 段修长交错残弧：{rotX, rotY, rotZ(rad), rx, ry, backOff, upOff, startDeg, spanDeg, hw, th, speedSign}
   private static final float[][] SUB_ARC_SPECS = new float[][]{
      { -0.44F, +0.54F, -0.34F, 0.78F, 0.56F, 0.76F, 1.34F, 198.0F, 58.0F, 0.011F, 0.006F, +1.0F },
      { +0.56F, -0.46F, +0.62F, 0.96F, 0.64F, 0.88F, 1.38F,  28.0F, 50.0F, 0.010F, 0.005F, -1.0F },
      { -0.24F, -0.62F, -0.82F, 0.68F, 0.50F, 0.72F, 1.24F, 108.0F, 44.0F, 0.009F, 0.005F, +0.8F }
   };

   // 碎片顶点暂存（最多 6 边，零 GC）
   private final float[] polyFrontX = new float[6];
   private final float[] polyFrontY = new float[6];
   private final float[] polyFrontZ = new float[6];
   private final float[] polyBackX = new float[6];
   private final float[] polyBackY = new float[6];
   private final float[] polyBackZ = new float[6];
   private final float[] polyU = new float[6];
   private final float[] polyV = new float[6];
   private final float[] polyDirRim = new float[6];

   /** 向动态缓冲追加一位玩家的「中心空间撕口 × 游动碎镜群 × 倾斜断轨弧片 × 拔/纳刀演出」。 */
   public void appendPresence(
      FxFrame frame,
      Vec3 feetPos,
      float bodyYawDeg,
      TerminusPresencePhysics phys,
      float alphaScale,
      int shardBudget,
      @Nullable ShadowProxy.PlayerSlot shadowSlot,
      @Nullable Vec3[] outShardWorldAnchors,
      @Nullable Vec3[] outRiftCenterHolder
   ) {
      float deploy = Mth.clamp(phys.deploySpring.value, 0.0F, 1.15F);
      float vis = phys.effectiveAlpha() * alphaScale;
      float waveP = phys.unsheatheWaveProgress();
      float sealStr = phys.sheatheSealStrength();
      if (vis <= 0.005F && waveP < 0.0F && sealStr <= 0.01F) {
         return;
      }

      float yawRad = (float)Math.toRadians(bodyYawDeg);
      float fwdX = -Mth.sin(yawRad);
      float fwdZ = Mth.cos(yawRad);
      float backX = -fwdX;
      float backZ = -fwdZ;
      float leftX = Mth.cos(yawRad);
      float leftZ = Mth.sin(yawRad);

      double baseX = feetPos.x - frame.camera.x;
      double baseY = feetPos.y - frame.camera.y;
      double baseZ = feetPos.z - frame.camera.z;
      float combat = Mth.clamp(phys.combatSpring.value, 0.0F, 1.0F);
      float open = Mth.clamp(phys.slitOpenness, 0.12F, 1.15F);

      float riftCx = (float)baseX + backX * RIFT_BASE_BACK;
      float riftCy = (float)baseY + RIFT_BASE_UP;
      float riftCz = (float)baseZ + backZ * RIFT_BASE_BACK;
      if (outRiftCenterHolder != null && outRiftCenterHolder.length > 0) {
         outRiftCenterHolder[0] = new Vec3(riftCx + frame.camera.x, riftCy + frame.camera.y, riftCz + frame.camera.z);
      }

      if (vis > 0.005F) {
         float scale = 0.28F + 0.72F * Math.min(deploy, 1.10F);
         this.buildCenterSpatialRift(riftCx, riftCy, riftCz, leftX, leftZ, backX, backZ, scale, open, combat, vis, phys.simTimeSec);
         this.buildBrokenOrbitalArcs(baseX, baseY, baseZ, leftX, leftZ, backX, backZ, scale, combat, vis, phys);
         this.buildDriftingShards(
            frame, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            riftCx, riftCy, riftCz, phys, deploy, scale, combat, vis, shardBudget, shadowSlot, outShardWorldAnchors
         );
      }

      // 拔刀短促空间震荡波（极克制细锐双轨涟漪 + 短斜刀痕）
      if (waveP >= 0.0F && waveP < 0.72F) {
         float wNorm = waveP / 0.72F;
         float fade = (1.0F - wNorm) * (1.0F - wNorm);
         this.emitHorizontalRippleRing(
            (float)baseX, (float)baseY + 1.08F, (float)baseZ,
            0.52F + wNorm * 1.75F, 0.10F * (1.0F - wNorm * 0.45F), 0.31F, 1.25F, fade * alphaScale * 0.85F
         );
         float slashLen = 0.42F + 1.10F * (float)Math.sin(Math.min(1.0F, wNorm * 1.7F) * Math.PI * 0.5);
         this.emitTransientStrip(
            (float)baseX + fwdX * 0.44F - leftX * 0.14F, (float)baseY + 1.24F, (float)baseZ + fwdZ * 0.44F - leftZ * 0.14F,
            leftX * 0.82F, 0.57F, leftZ * 0.82F,
            -leftX * 0.57F, 0.82F, -leftZ * 0.57F,
            fwdX, 0.0F, fwdZ,
            0.052F * fade, slashLen, 0, 0.63F, 1.45F, fade * alphaScale
         );
      }

      // 纳刀合缝极细冷白封刃线（与中心裂口保持同倾角 13.5° 贴合压闭）
      if (sealStr > 0.01F) {
         float cosT = Mth.cos(RIFT_TILT_RAD);
         float sinT = Mth.sin(RIFT_TILT_RAD);
         this.emitTransientStrip(
            riftCx + backX * 0.025F, riftCy, riftCz + backZ * 0.025F,
            leftX * cosT, -sinT, leftZ * cosT,
            leftX * sinT, cosT, leftZ * sinT,
            backX, 0.0F, backZ,
            0.028F * (0.35F + 0.65F * sealStr), 0.72F * (0.55F + 0.45F * sealStr),
            1, 0.91F, 1.55F, sealStr * alphaScale
         );
      }
   }

   private void buildDriftingShards(
      FxFrame frame,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float riftCx, float riftCy, float riftCz,
      TerminusPresencePhysics phys, float deploy, float scale, float combat, float vis, int shardBudget,
      @Nullable ShadowProxy.PlayerSlot shadowSlot, @Nullable Vec3[] outShardWorldAnchors
   ) {
      int count = Math.max(4, Math.min(TerminusPresencePhysics.MAX_SHARDS, shardBudget));
      for (int i = 0; i < count; i++) {
         TerminusPresencePhysics.ShardSpec spec = TerminusPresencePhysics.SHARD_SPECS[i];
         float locL = phys.shardLocalLeft[i];
         float locU = phys.shardLocalUp[i];
         float locB = phys.shardLocalBack[i];

         float cx = (float)baseX + leftX * locL + backX * locB;
         float cy = (float)baseY + locU;
         float cz = (float)baseZ + leftZ * locL + backZ * locB;

         if (outShardWorldAnchors != null && i < outShardWorldAnchors.length) {
            outShardWorldAnchors[i] = new Vec3(cx + frame.camera.x, cy + frame.camera.y, cz + frame.camera.z);
         }

         this.tmpRot.identity()
            .rotateY(phys.shardYawRad[i])
            .rotateX(phys.shardPitchRad[i])
            .rotateZ(phys.shardRollRad[i]);

         this.tmpV0.set(1.0F, 0.0F, 0.0F);
         this.tmpRot.transform(this.tmpV0);
         float uX = this.tmpV0.x * leftX + this.tmpV0.z * backX;
         float uY = this.tmpV0.y;
         float uZ = this.tmpV0.x * leftZ + this.tmpV0.z * backZ;

         this.tmpV1.set(0.0F, 1.0F, 0.0F);
         this.tmpRot.transform(this.tmpV1);
         float vX = this.tmpV1.x * leftX + this.tmpV1.z * backX;
         float vY = this.tmpV1.y;
         float vZ = this.tmpV1.x * leftZ + this.tmpV1.z * backZ;

         this.tmpV2.set(0.0F, 0.0F, 1.0F);
         this.tmpRot.transform(this.tmpV2);
         float nX = this.tmpV2.x * leftX + this.tmpV2.z * backX;
         float nY = this.tmpV2.y;
         float nZ = this.tmpV2.x * leftZ + this.tmpV2.z * backZ;

         // 指向中心裂口的局部切光方向，驱动“每片只突出一部分切边、其余边沉入暗部”
         float toRx = riftCx - cx, toRy = riftCy - cy, toRz = riftCz - cz;
         float toRiftU = toRx * uX + toRy * uY + toRz * uZ;
         float toRiftV = toRx * vX + toRy * vY + toRz * vZ;
         float toRiftLen = Mth.sqrt(toRiftU * toRiftU + toRiftV * toRiftV);
         if (toRiftLen > 1.0E-4F) {
            toRiftU /= toRiftLen;
            toRiftV /= toRiftLen;
         } else {
            toRiftU = 0.7F;
            toRiftV = 0.7F;
         }
         float biasAng = (spec.seed - 0.5F) * 0.75F;
         float cb = Mth.cos(biasAng), sb = Mth.sin(biasAng);
         float rimDirU = toRiftU * cb - toRiftV * sb;
         float rimDirV = toRiftU * sb + toRiftV * cb;

         float hw = spec.halfW * scale;
         float hh = spec.halfH * scale;
         float halfThick = spec.thickness * 0.5F * Math.min(deploy, 1.0F);
         float affinity = phys.shardRiftAffinity[i];

         this.emitDriftingShard(
            i, cx, cy, cz, uX, uY, uZ, vX, vY, vZ, nX, nY, nZ,
            hw, hh, halfThick, SHARD_POLYS[spec.polyProfile],
            rimDirU, rimDirV, spec.seed, affinity,
            0.62F + 0.55F * combat + 0.25F * affinity, vis
         );

         if (shadowSlot != null) {
            float srW = hw * 0.82F, srH = hh * 0.82F;
            ShadowProxy.INSTANCE.addQuadBodyLocal(
               shadowSlot,
               locL - srW, locU - srH * 0.85F, locB,
               locL + srW, locU - srH * 0.65F, locB + 0.03F,
               locL + srW * 0.85F, locU + srH, locB + 0.02F,
               locL - srW * 0.75F, locU + srH * 0.88F, locB - 0.02F
            );
         }
      }
      if (outShardWorldAnchors != null) {
         for (int i = count; i < outShardWorldAnchors.length; i++) {
            outShardWorldAnchors[i] = null;
         }
      }
   }

   private void buildCenterSpatialRift(
      float cx, float cy, float cz,
      float leftX, float leftZ, float backX, float backZ,
      float scale, float openness, float combat, float alpha, float simTime
   ) {
      float cosT = Mth.cos(RIFT_TILT_RAD), sinT = Mth.sin(RIFT_TILT_RAD);
      float rUx = leftX * cosT, rUy = -sinT, rUz = leftZ * cosT;
      float rVx = leftX * sinT, rVy = cosT, rVz = leftZ * sinT;
      float rNx = backX, rNy = 0.0F, rNz = backZ;

      float halfH = (0.44F + 0.13F * openness) * scale;
      float maxHalfW = (0.042F + 0.056F * openness) * scale;
      float cavityDepth = (0.018F + 0.010F * openness) * scale;
      float energy = 0.85F + 0.60F * combat + 0.30F * openness;
      float breathe = Mth.sin(simTime * 1.9F) * 0.0025F * scale;

      int n = RIFT_T.length;
      for (int i = 0; i < n - 1; i++) {
         float t0 = RIFT_T[i], t1 = RIFT_T[i + 1];
         float y0 = (t0 * 2.0F - 1.0F) * halfH, y1 = (t1 * 2.0F - 1.0F) * halfH;
         float sx0 = RIFT_SPINE_X[i] * scale + breathe * Mth.sin(t0 * 6.28F);
         float sx1 = RIFT_SPINE_X[i + 1] * scale + breathe * Mth.sin(t1 * 6.28F);

         float wl0 = RIFT_W_LEFT[i] * maxHalfW, wr0 = RIFT_W_RIGHT[i] * maxHalfW;
         float wl1 = RIFT_W_LEFT[i + 1] * maxHalfW, wr1 = RIFT_W_RIGHT[i + 1] * maxHalfW;
         float env0 = Math.max(RIFT_W_LEFT[i], RIFT_W_RIGHT[i]);
         float env1 = Math.max(RIFT_W_LEFT[i + 1], RIFT_W_RIGHT[i + 1]);
         float dep0 = cavityDepth * env0, dep1 = cavityDepth * env1;

         float m0x = cx + rUx * sx0 + rVx * y0 - rNx * dep0;
         float m0y = cy + rUy * sx0 + rVy * y0 - rNy * dep0;
         float m0z = cz + rUz * sx0 + rVz * y0 - rNz * dep0;
         float m1x = cx + rUx * sx1 + rVx * y1 - rNx * dep1;
         float m1y = cy + rUy * sx1 + rVy * y1 - rNy * dep1;
         float m1z = cz + rUz * sx1 + rVz * y1 - rNz * dep1;

         float l0x = cx + rUx * (sx0 - wl0) + rVx * y0, l0y = cy + rUy * (sx0 - wl0) + rVy * y0, l0z = cz + rUz * (sx0 - wl0) + rVz * y0;
         float l1x = cx + rUx * (sx1 - wl1) + rVx * y1, l1y = cy + rUy * (sx1 - wl1) + rVy * y1, l1z = cz + rUz * (sx1 - wl1) + rVz * y1;
         float rt0x = cx + rUx * (sx0 + wr0) + rVx * y0, rt0y = cy + rUy * (sx0 + wr0) + rVy * y0, rt0z = cz + rUz * (sx0 + wr0) + rVz * y0;
         float rt1x = cx + rUx * (sx1 + wr1) + rVx * y1, rt1y = cy + rUy * (sx1 + wr1) + rVy * y1, rt1z = cz + rUz * (sx1 + wr1) + rVz * y1;

         this.emitDoubleSidedCavityQuad(l0x, l0y, l0z, 0.0F, t0, m0x, m0y, m0z, 0.5F, t0, m1x, m1y, m1z, 0.5F, t1, l1x, l1y, l1z, 0.0F, t1, rNx, rNy, rNz, energy, alpha, openness);
         this.emitDoubleSidedCavityQuad(m0x, m0y, m0z, 0.5F, t0, rt0x, rt0y, rt0z, 1.0F, t0, rt1x, rt1y, rt1z, 1.0F, t1, m1x, m1y, m1z, 0.5F, t1, rNx, rNy, rNz, energy, alpha, openness);

         // 前层切面 (+rN * 0.017m)：靠视角一侧勾勒极细冰青冷白锋刃，两端收尖
         float frontOff = 0.017F * scale;
         float rimW0 = (0.026F + 0.014F * openness) * scale * (0.08F + 0.92F * Mth.sqrt(env0));
         float rimW1 = (0.026F + 0.014F * openness) * scale * (0.08F + 0.92F * Mth.sqrt(env1));
         this.emitRiftLipQuad(
            rt0x - rUx * (wr0 * 0.20F) + rNx * frontOff, rt0y - rUy * (wr0 * 0.20F) + rNy * frontOff, rt0z - rUz * (wr0 * 0.20F) + rNz * frontOff,
            rt0x + rUx * rimW0 + rNx * frontOff, rt0y + rUy * rimW0 + rNy * frontOff, rt0z + rUz * rimW0 + rNz * frontOff,
            rt1x + rUx * rimW1 + rNx * frontOff, rt1y + rUy * rimW1 + rNy * frontOff, rt1z + rUz * rimW1 + rNz * frontOff,
            rt1x - rUx * (wr1 * 0.20F) + rNx * frontOff, rt1y - rUy * (wr1 * 0.20F) + rNy * frontOff, rt1z - rUz * (wr1 * 0.20F) + rNz * frontOff,
            t0, t1, rNx, rNy, rNz, 0, 1.0F, energy, alpha, openness
         );
         this.emitRiftLipQuad(
            l0x + rUx * (wl0 * 0.20F) + rNx * frontOff, l0y + rUy * (wl0 * 0.20F) + rNy * frontOff, l0z + rUz * (wl0 * 0.20F) + rNz * frontOff,
            l0x - rUx * (rimW0 * 0.85F) + rNx * frontOff, l0y - rUy * (rimW0 * 0.85F) + rNy * frontOff, l0z - rUz * (rimW0 * 0.85F) + rNz * frontOff,
            l1x - rUx * (rimW1 * 0.85F) + rNx * frontOff, l1y - rUy * (rimW1 * 0.85F) + rNy * frontOff, l1z - rUz * (rimW1 * 0.85F) + rNz * frontOff,
            l1x + rUx * (wl1 * 0.20F) + rNx * frontOff, l1y + rUy * (wl1 * 0.20F) + rNy * frontOff, l1z + rUz * (wl1 * 0.20F) + rNz * frontOff,
            t0, t1, rNx, rNy, rNz, 0, 0.38F, energy, alpha, openness
         );

         // 后层不重合错位切面 (-rN * 0.030m，横向错开 -0.022m，沉入深靛紫)
         float bShiftX = -rUx * (0.022F * scale) - rVx * (0.018F * scale) - rNx * (0.030F * scale);
         float bShiftY = -rUy * (0.022F * scale) - rVy * (0.018F * scale) - rNy * (0.030F * scale);
         float bShiftZ = -rUz * (0.022F * scale) - rVz * (0.018F * scale) - rNz * (0.030F * scale);
         float backRim0 = rimW0 * 1.15F, backRim1 = rimW1 * 1.15F;
         this.emitRiftLipQuad(
            l0x + bShiftX, l0y + bShiftY, l0z + bShiftZ,
            l0x - rUx * backRim0 + bShiftX, l0y - rUy * backRim0 + bShiftY, l0z - rUz * backRim0 + bShiftZ,
            l1x - rUx * backRim1 + bShiftX, l1y - rUy * backRim1 + bShiftY, l1z - rUz * backRim1 + bShiftZ,
            l1x + bShiftX, l1y + bShiftY, l1z + bShiftZ,
            t0, t1, rNx, rNy, rNz, 1, 0.85F, energy * 0.92F, alpha, openness
         );
         this.emitRiftLipQuad(
            rt0x - bShiftX * 0.45F - rNx * (0.032F * scale), rt0y - bShiftY * 0.45F - rNy * (0.032F * scale), rt0z - bShiftZ * 0.45F - rNz * (0.032F * scale),
            rt0x + rUx * (backRim0 * 0.75F) - bShiftX * 0.45F - rNx * (0.032F * scale), rt0y + rUy * (backRim0 * 0.75F) - bShiftY * 0.45F - rNy * (0.032F * scale), rt0z + rUz * (backRim0 * 0.75F) - bShiftZ * 0.45F - rNz * (0.032F * scale),
            rt1x + rUx * (backRim1 * 0.75F) - bShiftX * 0.45F - rNx * (0.032F * scale), rt1y + rUy * (backRim1 * 0.75F) - bShiftY * 0.45F - rNy * (0.032F * scale), rt1z + rUz * (backRim1 * 0.75F) - bShiftZ * 0.45F - rNz * (0.032F * scale),
            rt1x - bShiftX * 0.45F - rNx * (0.032F * scale), rt1y - bShiftY * 0.45F - rNy * (0.032F * scale), rt1z - bShiftZ * 0.45F - rNz * (0.032F * scale),
            t0, t1, rNx, rNy, rNz, 1, 0.45F, energy * 0.85F, alpha, openness
         );
      }

      // 两条明确短分叉裂痕（从主脊两个错折点 t=0.31 与 t=0.68 斜裂而出）
      this.emitRiftBranch(
         cx + rUx * (RIFT_SPINE_X[5] * scale + RIFT_W_RIGHT[5] * maxHalfW * 0.62F) + rVx * ((RIFT_T[5] * 2.0F - 1.0F) * halfH) + rNx * (0.016F * scale),
         cy + rUy * (RIFT_SPINE_X[5] * scale + RIFT_W_RIGHT[5] * maxHalfW * 0.62F) + rVy * ((RIFT_T[5] * 2.0F - 1.0F) * halfH) + rNy * (0.016F * scale),
         cz + rUz * (RIFT_SPINE_X[5] * scale + RIFT_W_RIGHT[5] * maxHalfW * 0.62F) + rVz * ((RIFT_T[5] * 2.0F - 1.0F) * halfH) + rNz * (0.016F * scale),
         rUx * 0.80F + rVx * 0.60F, rUy * 0.80F + rVy * 0.60F, rUz * 0.80F + rVz * 0.60F,
         rNx, rNy, rNz, 0.215F * scale * (0.85F + 0.30F * openness), 0.024F * scale * (0.80F + 0.40F * openness),
         0, 0.96F, energy * 1.05F, alpha, openness
      );
      this.emitRiftBranch(
         cx + rUx * (RIFT_SPINE_X[11] * scale - RIFT_W_LEFT[11] * maxHalfW * 0.62F) + rVx * ((RIFT_T[11] * 2.0F - 1.0F) * halfH) + rNx * (0.014F * scale),
         cy + rUy * (RIFT_SPINE_X[11] * scale - RIFT_W_LEFT[11] * maxHalfW * 0.62F) + rVy * ((RIFT_T[11] * 2.0F - 1.0F) * halfH) + rNy * (0.014F * scale),
         cz + rUz * (RIFT_SPINE_X[11] * scale - RIFT_W_LEFT[11] * maxHalfW * 0.62F) + rVz * ((RIFT_T[11] * 2.0F - 1.0F) * halfH) + rNz * (0.014F * scale),
         -rUx * 0.86F + rVx * 0.51F, -rUy * 0.86F + rVy * 0.51F, -rUz * 0.86F + rVz * 0.51F,
         rNx, rNy, rNz, 0.180F * scale * (0.85F + 0.30F * openness), 0.021F * scale * (0.80F + 0.40F * openness),
         1, 0.88F, energy * 0.95F, alpha, openness
      );
      this.hasOrbitCavity = true;
      this.hasRiftLip = true;
   }

   private void emitRiftBranch(
      float ox, float oy, float oz,
      float dirX, float dirY, float dirZ,
      float nX, float nY, float nZ,
      float length, float baseW,
      int layerIdx, float rimBright, float energy, float alpha, float openness
   ) {
      float dLen = Mth.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
      if (dLen < 1.0E-4F) {
         return;
      }
      dirX /= dLen; dirY /= dLen; dirZ /= dLen;
      float latX = nY * dirZ - nZ * dirY, latY = nZ * dirX - nX * dirZ, latZ = nX * dirY - nY * dirX;
      float lLen = Mth.sqrt(latX * latX + latY * latY + latZ * latZ);
      if (lLen < 1.0E-4F) {
         return;
      }
      latX /= lLen; latY /= lLen; latZ /= lLen;

      float[] sArr = new float[]{ 0.00F, 0.36F, 0.72F, 1.00F };
      float[] kArr = new float[]{ 0.00F, +0.016F, -0.008F, +0.012F };
      float[] wArr = new float[]{ 1.00F, 0.68F, 0.32F, 0.00F };
      for (int i = 0; i < 3; i++) {
         float p0x = ox + dirX * (sArr[i] * length) + latX * kArr[i];
         float p0y = oy + dirY * (sArr[i] * length) + latY * kArr[i];
         float p0z = oz + dirZ * (sArr[i] * length) + latZ * kArr[i];
         float p1x = ox + dirX * (sArr[i + 1] * length) + latX * kArr[i + 1];
         float p1y = oy + dirY * (sArr[i + 1] * length) + latY * kArr[i + 1];
         float p1z = oz + dirZ * (sArr[i + 1] * length) + latZ * kArr[i + 1];
         float w0 = baseW * wArr[i], w1 = baseW * wArr[i + 1];

         this.emitDoubleSidedCavityQuad(
            p0x - latX * (w0 * 0.45F) - nX * 0.008F, p0y - latY * (w0 * 0.45F) - nY * 0.008F, p0z - latZ * (w0 * 0.45F) - nZ * 0.008F, 0.1F, 0.25F + sArr[i] * 0.5F,
            p0x + latX * (w0 * 0.45F) - nX * 0.008F, p0y + latY * (w0 * 0.45F) - nY * 0.008F, p0z + latZ * (w0 * 0.45F) - nZ * 0.008F, 0.9F, 0.25F + sArr[i] * 0.5F,
            p1x + latX * (w1 * 0.45F) - nX * 0.008F, p1y + latY * (w1 * 0.45F) - nY * 0.008F, p1z + latZ * (w1 * 0.45F) - nZ * 0.008F, 0.9F, 0.25F + sArr[i + 1] * 0.5F,
            p1x - latX * (w1 * 0.45F) - nX * 0.008F, p1y - latY * (w1 * 0.45F) - nY * 0.008F, p1z - latZ * (w1 * 0.45F) - nZ * 0.008F, 0.1F, 0.25F + sArr[i + 1] * 0.5F,
            nX, nY, nZ, energy * 0.85F, alpha * 0.95F, openness
         );
         this.emitRiftLipQuad(
            p0x - latX * (w0 * 0.25F), p0y - latY * (w0 * 0.25F), p0z - latZ * (w0 * 0.25F),
            p0x + latX * w0, p0y + latY * w0, p0z + latZ * w0,
            p1x + latX * w1, p1y + latY * w1, p1z + latZ * w1,
            p1x - latX * (w1 * 0.25F), p1y - latY * (w1 * 0.25F), p1z - latZ * (w1 * 0.25F),
            0.18F + sArr[i] * 0.70F, 0.18F + sArr[i + 1] * 0.70F,
            nX, nY, nZ, layerIdx, rimBright, energy, alpha * 0.96F, openness
         );
      }
   }

   private void buildBrokenOrbitalArcs(
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float scale, float combat, float alpha, TerminusPresencePhysics phys
   ) {
      float pulsePos = phys.arcPulsePhase;
      float mainEnergy = 0.55F + 0.52F * combat + 0.45F * phys.arcSweepBoost;

      this.tmpRot.identity().rotateX(0.32F).rotateY(-0.30F).rotateZ(0.26F);
      for (int s = 0; s < MAIN_ARC_SEGMENTS.length; s++) {
         float[] seg = MAIN_ARC_SEGMENTS[s];
         this.emitClosedArcSegment(
            baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            0.02F, 1.32F, 0.68F,
            this.tmpRot, 0.90F * scale, 0.68F * scale,
            (float)Math.toRadians(seg[0]) + phys.mainArcAngle, (float)Math.toRadians(seg[1]),
            seg[2] * scale, seg[3] * scale, 18,
            s, true, seg[4], seg[5], pulsePos, mainEnergy, alpha
         );
      }

      for (int k = 0; k < SUB_ARC_SPECS.length; k++) {
         float[] sp = SUB_ARC_SPECS[k];
         this.tmpRot.identity().rotateX(sp[0]).rotateY(sp[1]).rotateZ(sp[2]);
         float spin = (k == 1) ? phys.subArcAngleB : (phys.subArcAngleA * sp[11]);
         float subU0 = (k * 0.33F + 0.08F) % 1.0F;
         this.emitClosedArcSegment(
            baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            0.0F, sp[6], sp[5],
            this.tmpRot, sp[3] * scale, sp[4] * scale,
            (float)Math.toRadians(sp[7]) + spin, (float)Math.toRadians(sp[8]),
            sp[9] * scale, sp[10] * scale, 12,
            4 + k, false, subU0, subU0 + 0.16F, (pulsePos + 0.37F * (k + 1)) % 1.0F,
            0.38F + 0.36F * combat, alpha * 0.90F
         );
      }
      this.hasOrbitCavity = true;
   }

   private void emitDriftingShard(
      int shardIdx, float cx, float cy, float cz,
      float uX, float uY, float uZ, float vX, float vY, float vZ, float nX, float nY, float nZ,
      float halfW, float halfH, float halfThick, float[][] poly,
      float rimDirU, float rimDirV, float seed, float affinity, float energy, float alpha
   ) {
      int n = poly.length;
      float bevelShrink = 0.965F;
      for (int i = 0; i < n; i++) {
         float px = poly[i][0], py = poly[i][1];
         float lx = px * halfW, ly = py * halfH;
         this.polyFrontX[i] = cx + uX * lx * bevelShrink + vX * ly * bevelShrink + nX * halfThick;
         this.polyFrontY[i] = cy + uY * lx * bevelShrink + vY * ly * bevelShrink + nY * halfThick;
         this.polyFrontZ[i] = cz + uZ * lx * bevelShrink + vZ * ly * bevelShrink + nZ * halfThick;
         this.polyBackX[i] = cx + uX * lx + vX * ly - nX * halfThick;
         this.polyBackY[i] = cy + uY * lx + vY * ly - nY * halfThick;
         this.polyBackZ[i] = cz + uZ * lx + vZ * ly - nZ * halfThick;
         this.polyU[i] = 0.5F + px * 0.48F;
         this.polyV[i] = 0.5F + py * 0.48F;

         float pLen = Mth.sqrt(px * px + py * py);
         float dirDot = (pLen > 1.0E-4F) ? ((px / pLen) * rimDirU + (py / pLen) * rimDirV) : 0.0F;
         float dirW = Mth.clamp((dirDot + 0.12F) * 0.95F, 0.0F, 1.0F);
         this.polyDirRim[i] = dirW * dirW;
      }

      int faceUv1x = PART_SHARD_FACE | ((shardIdx & 15) << 4);
      int wallUv1x = PART_SHARD_WALL | ((shardIdx & 15) << 4);
      int uv2yAff = packUnit16(affinity);
      int edgeCenter = packUnit16(0.0F);
      int edgeBorder = packUnit16(1.0F);

      float fCx = cx + nX * halfThick, fCy = cy + nY * halfThick, fCz = cz + nZ * halfThick;
      float bCx = cx - nX * halfThick, bCy = cy - nY * halfThick, bCz = cz - nZ * halfThick;
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         emitTriOutwardPerVertexMeta(this.shardBuf,
            fCx, fCy, fCz, 0.5F, 0.5F, edgeCenter, packUnit16(0.08F),
            this.polyFrontX[i], this.polyFrontY[i], this.polyFrontZ[i], this.polyU[i], this.polyV[i], edgeBorder, packUnit16(this.polyDirRim[i]),
            this.polyFrontX[j], this.polyFrontY[j], this.polyFrontZ[j], this.polyU[j], this.polyV[j], edgeBorder, packUnit16(this.polyDirRim[j]),
            nX, nY, nZ, seed, 1.0F, energy, alpha, faceUv1x, uv2yAff
         );
         emitTriOutwardPerVertexMeta(this.shardBuf,
            bCx, bCy, bCz, 0.5F, 0.5F, edgeCenter, packUnit16(0.06F),
            this.polyBackX[j], this.polyBackY[j], this.polyBackZ[j], this.polyU[j], this.polyV[j], edgeBorder, packUnit16(this.polyDirRim[j] * 0.85F),
            this.polyBackX[i], this.polyBackY[i], this.polyBackZ[i], this.polyU[i], this.polyV[i], edgeBorder, packUnit16(this.polyDirRim[i] * 0.85F),
            -nX, -nY, -nZ, seed, 0.65F, energy * 0.88F, alpha, faceUv1x, uv2yAff
         );

         float ex = poly[j][0] - poly[i][0], ey = poly[j][1] - poly[i][1];
         float oLen = Mth.sqrt(ex * ex + ey * ey);
         float outLx = (oLen > 1.0E-4F) ? (ey / oLen) : 0.0F;
         float outLy = (oLen > 1.0E-4F) ? (-ex / oLen) : 1.0F;
         float edgeNX = (uX * outLx + vX * outLy) * 0.94F + nX * 0.34F;
         float edgeNY = (uY * outLx + vY * outLy) * 0.94F + nY * 0.34F;
         float edgeNZ = (uZ * outLx + vZ * outLy) * 0.94F + nZ * 0.34F;
         float eLen = Mth.sqrt(edgeNX * edgeNX + edgeNY * edgeNY + edgeNZ * edgeNZ);
         if (eLen > 1.0E-4F) {
            edgeNX /= eLen; edgeNY /= eLen; edgeNZ /= eLen;
         }
         float t0 = (float)i / (float)n, t1 = (float)(i + 1) / (float)n;
         float wallRim = 0.5F * (this.polyDirRim[i] + this.polyDirRim[j]);
         emitQuadOutward(this.shardBuf,
            this.polyFrontX[i], this.polyFrontY[i], this.polyFrontZ[i], t0, 0.0F, edgeBorder,
            this.polyBackX[i], this.polyBackY[i], this.polyBackZ[i], t0, 1.0F, edgeBorder,
            this.polyBackX[j], this.polyBackY[j], this.polyBackZ[j], t1, 1.0F, edgeBorder,
            this.polyFrontX[j], this.polyFrontY[j], this.polyFrontZ[j], t1, 0.0F, edgeBorder,
            edgeNX, edgeNY, edgeNZ, seed, wallRim, energy, alpha, wallUv1x, packUnit16(wallRim), uv2yAff
         );
      }
      this.hasShards = true;
   }
}
