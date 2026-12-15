package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃「多层空间破裂」五层高层几何组装器（Step T2.3 五层全量重铸版）。
 * <p>
 * 继承 {@link TerminusPresencePrimitives}，按硬件 D24 深度与双面物理折射分层组装五层奇观：
 * <ol>
 *   <li><b>中心三维空间裂口</b>：21 节点非对称折线（中段宽阔张开、两端针尖收束）、真 3D 楔形深黑凹谷腔（写 D24）、
 *       一侧向外翻卷的立体晶体折唇 + 另一侧压暗坍陷折唇 + 后方错位折面 + 3 条不等长非对称折角分叉；</li>
 *   <li><b>外围三层异面断裂轨道</b>：倾斜视觉标志宽主弧（含近 10cm 宽厚晶弧与 45° 斜断口）、偏心反向交叉弧与近/深景接力短弧；</li>
 *   <li><b>8 片非凸厚晶主碎镜（含 2 片双生微裂错位镜）</b>：星形核隆起多面体折晶 + 清晰宽斜倒角侧壁 + 非凸 V 形凹缺；</li>
 *   <li><b>16 枚立体菱锥小碎晶 + 裂口后方 3 片透明折射薄片</b>：三组动态小碎晶与供 Warp 施加刚性块状现实错位的后景玻璃幕；</li>
 *   <li><b>拔/纳刀瞬态演出几何</b>：双层斜向空间切痕、微倾空间波纹环与纳刀极锐合缝冷白封刃线。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresenceMeshBuilder extends TerminusPresencePrimitives {
   public static final float RIFT_BASE_UP = TerminusPresencePhysics.RIFT_CENTER_UP;
   public static final float RIFT_BASE_BACK = TerminusPresencePhysics.RIFT_CENTER_BACK;
   /** 主势能斜轴倾角 ~16.5°（上部偏左、下部偏右，与整体斜构图呼应）。 */
   private static final float RIFT_TILT_RAD = 0.288F;

   // 中心裂口 21 节点非对称锯齿骨架（t ∈ [0=下尖端 .. 1=上尖端]）：中段显著张开、两端锐利收束、三处非对称折角
   private static final float[] RIFT_T = new float[]{
      0.00F, 0.04F, 0.09F, 0.14F, 0.20F, 0.26F, 0.32F, 0.38F, 0.44F, 0.50F,
      0.56F, 0.62F, 0.68F, 0.74F, 0.80F, 0.85F, 0.90F, 0.94F, 0.97F, 0.99F, 1.00F
   };
   private static final float[] RIFT_SPINE_X = new float[]{
      -0.026F, -0.020F, -0.011F, +0.002F, +0.018F, +0.036F, +0.046F, +0.024F, +0.006F, -0.008F,
      -0.022F, -0.038F, -0.048F, -0.026F, -0.006F, +0.012F, +0.022F, +0.028F, +0.032F, +0.034F, +0.036F
   };
   // 左侧压暗坍陷唇宽（偏收敛）与右侧向外翻折唇宽（中段显著外扩）
   private static final float[] RIFT_W_LEFT = new float[]{
      0.00F, 0.04F, 0.11F, 0.22F, 0.38F, 0.58F, 0.82F, 0.68F, 0.92F, 0.96F,
      0.86F, 0.74F, 0.90F, 0.62F, 0.42F, 0.26F, 0.14F, 0.07F, 0.03F, 0.01F, 0.00F
   };
   private static final float[] RIFT_W_RIGHT = new float[]{
      0.00F, 0.05F, 0.14F, 0.28F, 0.48F, 0.72F, 0.64F, 0.94F, 1.00F, 0.92F,
      1.04F, 0.88F, 0.64F, 0.56F, 0.38F, 0.22F, 0.12F, 0.06F, 0.025F, 0.008F, 0.00F
   };

   /**
    * 单个厚晶碎镜（或双生微裂碎镜中的一瓣）的星形核非凸多边形规格：
    * 所有轮廓的星形核点 (kernelX, kernelY) 均经数学校验严格位于每一条逆时针边的正左侧，保证水密无交叉。
    */
   private static final class FacetPoly {
      final float[][] verts;
      final float kernelX;
      final float kernelY;
      final int splitEdgeIdx; // >=0 表示此边为双生微裂内切缝边

      FacetPoly(float[][] verts, float kernelX, float kernelY, int splitEdgeIdx) {
         this.verts = verts;
         this.kernelX = kernelX;
         this.kernelY = kernelY;
         this.splitEdgeIdx = splitEdgeIdx;
      }
   }

   // 8 片厚晶主碎镜主瓣轮廓（#1/#4/#5 含真实内凹崩缺！）
   private static final FacetPoly[] SHARD_MAIN_POLYS = new FacetPoly[]{
      // #0 左上标志长锐双生大镜（主瓣，斜裂边 = edge 1）
      new FacetPoly(new float[][]{
         { -0.54F, -1.00F }, { +0.36F, -0.22F }, { +0.54F, +0.66F }, { -0.14F, +1.00F }, { -0.88F, +0.12F }
      }, -0.14F, +0.08F, 1),
      // #1 右下不规则厚折片（6 顶点非凸 V 形崩缺：v2 为内凹尖口）
      new FacetPoly(new float[][]{
         { -0.48F, -1.00F }, { +0.78F, -0.62F }, { +0.22F, -0.04F }, { +0.94F, +0.38F }, { -0.04F, +1.00F }, { -0.84F, +0.06F }
      }, -0.22F, -0.02F, -1),
      // #2 右上近裂口双生楔片（主瓣，斜裂边 = edge 1）
      new FacetPoly(new float[][]{
         { -0.24F, -1.00F }, { +0.44F, -0.10F }, { -0.08F, +1.00F }, { -0.88F, +0.14F }
      }, -0.18F, +0.02F, 1),
      // #3 左下近裂口扁薄偏三角锋片（极尖锐 4 顶点斜菱针）
      new FacetPoly(new float[][]{
         { -0.18F, -1.00F }, { +0.86F, -0.36F }, { +0.14F, +1.00F }, { -0.62F, +0.22F }
      }, +0.04F, -0.04F, -1),
      // #4 右外侧中远偏三角锐刃（5 顶点非凸侧面锐阶凹缺：v2 为凹口）
      new FacetPoly(new float[][]{
         { -0.34F, -1.00F }, { +0.82F, -0.42F }, { +0.14F, +0.12F }, { +0.56F, +0.86F }, { -0.74F, +0.28F }
      }, -0.18F, -0.10F, -1),
      // #5 左外侧远景厚折晶（6 顶点非凸阶梯斜缺：v3 为凹口）
      new FacetPoly(new float[][]{
         { -0.66F, -0.88F }, { +0.58F, -0.94F }, { +0.92F, +0.02F }, { +0.20F, +0.24F }, { +0.48F, +0.96F }, { -0.84F, +0.44F }
      }, -0.18F, -0.16F, -1),
      // #6 顶高偏左锋利短刃（尖锐偏三角楔片）
      new FacetPoly(new float[][]{
         { -0.30F, -0.98F }, { +0.84F, -0.16F }, { -0.08F, +1.00F }, { -0.74F, +0.30F }
      }, -0.06F, +0.04F, -1),
      // #7 极右高位孤立狭长锋梭（锐长 5 顶点刀锋）
      new FacetPoly(new float[][]{
         { -0.22F, -1.00F }, { +0.56F, -0.48F }, { +0.78F, +0.26F }, { -0.14F, +1.00F }, { -0.68F, -0.08F }
      }, +0.04F, -0.04F, -1)
   };

   // 双生微裂镜副瓣（仅 #0 与 #2 有副瓣，沿斜裂法向动态拉开缝隙）
   private static final FacetPoly TWIN_SUB_0 = new FacetPoly(new float[][]{
      { +0.42F, -0.16F }, { +0.92F, -0.58F }, { +0.96F, +0.34F }, { +0.60F, +0.70F }
   }, +0.72F, +0.06F, 3);
   private static final FacetPoly TWIN_SUB_2 = new FacetPoly(new float[][]{
      { +0.50F, -0.04F }, { +0.96F, -0.46F }, { +0.78F, +0.58F }, { -0.02F, +0.96F }
   }, +0.56F, +0.22F, 3);

   // 大背轮「精密神构 × 断界厚晶」立体巨构专用构网器
   private final TerminusPresenceHaloBuilder haloBuilder = new TerminusPresenceHaloBuilder();
   // 方案 C 主碎镜拖尾累计 3D 弧长零 GC 复用缓存
   private final float[] trailCumLen = new float[TerminusPresenceTrailHistory.SHARD_NODES];

   // ── 裂口后方 3 片不完整透明折射薄片（狭长锋利碎玻璃楔形，绝无 90° 直角，仅靠清透玻璃折光 + 内部短裂纹 + Warp 刚性错位显形） ──
   private static final float[][][] SHEAR_PANE_POLYS = new float[][][]{
      // 幕 0：左上中后景狭长斜切碎玻璃幕（切过背景左石柱/棕柱）
      { { -0.56F, -0.98F }, { +0.42F, -0.52F }, { +0.76F, +0.62F }, { -0.26F, +0.96F }, { -0.82F, -0.06F } },
      // 幕 1：右下外侧中后景锐角斜切幕（切过右侧地平线与建筑）
      { { -0.44F, -0.96F }, { +0.86F, -0.22F }, { +0.24F, +0.96F }, { -0.74F, +0.18F } },
      // 幕 2：右上高空深景尖楔玻璃幕（切过背景右绿/灰柱）
      { { -0.72F, -0.58F }, { +0.48F, -0.90F }, { +0.86F, +0.34F }, { -0.22F, +0.94F } }
   };
   // 每片仅单顶点极淡渐隐发丝，绝不跨折角形成 L 形直角框！
   private static final float[][] SHEAR_PANE_RIM_MASK = new float[][]{
      { 0.00F, 0.00F, 0.65F, 0.00F, 0.00F },
      { 0.62F, 0.00F, 0.00F, 0.00F },
      { 0.00F, 0.00F, 0.60F, 0.00F }
   };
   // {baseL, baseU, baseB, halfW, halfH, yaw, pitch, roll, warpAngleNorm}
   private static final float[][] SHEAR_PANE_LAYOUT = new float[][]{
      { +0.86F, 1.82F, 1.12F, 0.26F, 0.38F, +0.20F, -0.08F, +0.22F, 0.14F },
      { -0.84F, 1.16F, 1.18F, 0.24F, 0.32F, -0.22F, +0.10F, -0.28F, 0.62F },
      { -0.32F, 2.24F, 1.28F, 0.24F, 0.26F, +0.14F, -0.14F, +0.34F, 0.84F }
   };

   // 单瓣多边形顶点暂存（最多 8 边，零 GC）
   private final float[] polyFrontX = new float[8];
   private final float[] polyFrontY = new float[8];
   private final float[] polyFrontZ = new float[8];
   private final float[] polyBackX = new float[8];
   private final float[] polyBackY = new float[8];
   private final float[] polyBackZ = new float[8];
   private final float[] polyU = new float[8];
   private final float[] polyV = new float[8];
   private final float[] polyDirRim = new float[8];

   /** 向四通道动态缓冲追加一位玩家的完整五层空间破裂奇观。 */
   public void appendPresence(
      FxFrame frame,
      Vec3 feetPos,
      float bodyYawDeg,
      TerminusPresencePhysics phys,
      float alphaScale,
      int shardBudget,
      int microBudget,
      @Nullable ShadowProxy.PlayerSlot shadowSlot,
      @Nullable Vec3[] outShardWorldAnchors,
      @Nullable Vec3[] outRiftCenterHolder,
      @Nullable Vec3[] outMicroWorldAnchors,
      @Nullable Vec3[] outMicroPrevWorldAnchors
   ) {
      float deploy = Mth.clamp(phys.deploySpring.value, 0.0F, 1.18F);
      float vis = phys.effectiveAlpha() * alphaScale;
      float waveP = phys.unsheatheWaveProgress();
      float sealStr = phys.sheatheSealStrength();
      if (vis <= 0.005F && waveP < 0.0F && sealStr <= 0.01F) {
         phys.trailHistory.clearAll();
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
      float charge = Mth.clamp(phys.chargeSpring.value, 0.0F, 1.0F);
      float open = Mth.clamp(phys.slitOpenness, 0.10F, 1.32F);
      float tear = phys.unsheatheTearFlash();
      float afterglow = phys.unsheatheAfterglow();

      float riftCx = (float)baseX + backX * RIFT_BASE_BACK;
      float riftCy = (float)baseY + RIFT_BASE_UP;
      float riftCz = (float)baseZ + backZ * RIFT_BASE_BACK;
      if (outRiftCenterHolder != null && outRiftCenterHolder.length > 0) {
         outRiftCenterHolder[0] = new Vec3(riftCx + frame.camera.x, riftCy + frame.camera.y, riftCz + frame.camera.z);
      }

      if (vis > 0.005F) {
         float scale = 0.28F + 0.72F * Math.min(deploy, 1.12F);
         // Layer 1: 中心三维不对称空间裂口（含 3D 凹谷腔 + 一侧外折锋唇 + 一侧坍陷暗唇 + 后错位折面 + 3 条不等长分叉）
         this.buildCenterSpatialRift(
            riftCx, riftCy, riftCz, leftX, leftZ, backX, backZ,
            scale, open, combat, charge, tear, afterglow, vis, phys.simTimeSec
         );
         // Layer 2: 外围三层不同平面/大小的断裂轨道（视觉标志宽主弧 + 偏心交叉弧 + 近/深景接力短弧）
         this.buildMultiPlaneOrbitalArcs(baseX, baseY, baseZ, leftX, leftZ, backX, backZ, scale, vis, phys, shadowSlot);
         // Layer 3: 8 片非凸厚晶主碎镜（含 2 片双生微裂镜）+ 方案 C 主碎镜 3D 扭转断界墨影锋刃拖尾带
         this.buildDriftingThickShards(
            frame, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            riftCx, riftCy, riftCz, phys, deploy, scale, combat, charge, vis, shardBudget, shadowSlot, outShardWorldAnchors
         );
         this.buildShardTrailRibbons(frame, phys, shardBudget, combat, vis);
         // Layer 4a: 12~16 枚小型尖锐 3D 碎晶
         this.buildMicroCrystals(
            frame, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            phys, scale, combat, vis, microBudget, outMicroWorldAnchors, outMicroPrevWorldAnchors
         );
         // Layer 4b: 裂口后方 3 片透明折射薄片（Warp 刚性块状现实错位 + 发丝级断裂锋边）
         this.buildBackShearPanes(baseX, baseY, baseZ, leftX, leftZ, backX, backZ, phys, scale, combat, vis);
      }

      // Layer 5: 拔刀斜向空间切痕（先掠过）+ 空间波纹环（后掠过）
      float slashP = phys.unsheatheSlashProgress();
      if (slashP >= 0.0F) {
         float fade = (1.0F - slashP) * (1.0F - slashP);
         float slashLen = 0.65F + 1.55F * (float)Math.sin(Math.min(1.0F, slashP * 1.85F) * Math.PI * 0.5);
         // 主斜切痕（沿大斜轴劈开）
         this.emitTransientStrip(
            riftCx + backX * 0.10F - leftX * 0.08F, riftCy + 0.08F, riftCz + backZ * 0.10F - leftZ * 0.08F,
            leftX * 0.78F, 0.62F, leftZ * 0.78F,
            -leftX * 0.62F, 0.78F, -leftZ * 0.62F,
            backX, 0.0F, backZ,
            0.072F * (0.35F + 0.65F * fade), slashLen, 0, 0.63F, 3.10F, fade * alphaScale
         );
         // 副交叉短切痕（晚 0.12 拍交叉掠过）
         if (slashP > 0.10F) {
            float sp2 = Mth.clamp((slashP - 0.10F) / 0.90F, 0.0F, 1.0F);
            float f2 = (1.0F - sp2) * (1.0F - sp2);
            this.emitTransientStrip(
               riftCx + backX * 0.18F + leftX * 0.18F, riftCy - 0.10F, riftCz + backZ * 0.18F + leftZ * 0.18F,
               leftX * 0.54F, -0.84F, leftZ * 0.54F,
               leftX * 0.84F, 0.54F, leftZ * 0.84F,
               backX, 0.0F, backZ,
               0.044F * f2, 0.48F + 0.95F * sp2, 0, 0.27F, 2.35F, f2 * alphaScale * 0.85F
            );
         }
      }

      float rippleP = phys.unsheatheRippleProgress();
      if (rippleP >= 0.0F) {
         float fade = (1.0F - rippleP) * (1.0F - rippleP);
         // 微倾与主弧一致的空间波纹环
         this.emitTiltedRippleRing(
            riftCx, riftCy - 0.04F, riftCz + backZ * 0.04F,
            leftX * 0.94F, 0.34F, leftZ * 0.94F,
            backX * 0.85F - leftX * 0.18F, 0.48F, backZ * 0.85F - leftZ * 0.18F,
            0.0F, 1.0F, 0.0F,
            0.46F + rippleP * 2.05F, 0.13F * (1.0F - rippleP * 0.42F), 0.31F, 2.65F, fade * alphaScale * 0.92F
         );
      }

      // 纳刀收尾：窄而极锐利的冷白合缝终结光（像素级可读且伴随水平变形星芒）
      if (sealStr > 0.01F) {
         float cosT = Mth.cos(RIFT_TILT_RAD);
         float sinT = Mth.sin(RIFT_TILT_RAD);
         this.emitTransientStrip(
            riftCx + backX * 0.036F, riftCy, riftCz + backZ * 0.036F,
            leftX * cosT, -sinT, leftZ * cosT,
            leftX * sinT, cosT, leftZ * sinT,
            backX, 0.0F, backZ,
            0.092F * (0.42F + 0.58F * sealStr), 1.08F * (0.65F + 0.35F * sealStr),
            1, 0.91F, 3.85F, sealStr * alphaScale
         );
      }
   }

   // ═══════════════════════════════════════════════════════════════════════════════════════════
   // Layer 1：中心不对称三维空间裂口（真深楔形凹谷 + 一侧外折锋唇 + 一侧压暗坍唇 + 3 条不等长分叉）
   // ═══════════════════════════════════════════════════════════════════════════════════════════
   private void buildCenterSpatialRift(
      float cx, float cy, float cz,
      float leftX, float leftZ, float backX, float backZ,
      float scale, float openness, float combat, float charge, float tear, float afterglow, float alpha, float simTime
   ) {
      float cosT = Mth.cos(RIFT_TILT_RAD), sinT = Mth.sin(RIFT_TILT_RAD);
      float rUx = leftX * cosT, rUy = -sinT, rUz = leftZ * cosT;
      float rVx = leftX * sinT, rVy = cosT, rVz = leftZ * sinT;
      float rNx = backX, rNy = 0.0F, rNz = backZ;

      // 明显张开的中段 + 两端长锐针尖收束 + 真实三维纵深（保持凌厉刀伤裂谷比例，不张成胖菱形）
      float halfH = (0.65F + 0.16F * openness) * scale;
      float maxHalfW = (0.070F + 0.072F * openness) * scale;
      float cavityDepth = (0.145F + 0.070F * openness) * scale;
      float lipEnergy = 1.65F + 0.90F * combat + 0.55F * charge + 1.65F * tear + 0.60F * afterglow;
      float breathe = Mth.sin(simTime * 1.65F) * 0.004F * scale;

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
         float dep0 = cavityDepth * (0.20F + 0.80F * env0);
         float dep1 = cavityDepth * (0.20F + 0.80F * env1);

         // 深凹中脊（向角色方向凹入 -rN * dep，制造真实三维空间裂谷！）
         float m0x = cx + rUx * sx0 + rVx * y0 - rNx * dep0;
         float m0y = cy + rUy * sx0 + rVy * y0 - rNy * dep0;
         float m0z = cz + rUz * sx0 + rVz * y0 - rNz * dep0;
         float m1x = cx + rUx * sx1 + rVx * y1 - rNx * dep1;
         float m1y = cy + rUy * sx1 + rVy * y1 - rNy * dep1;
         float m1z = cz + rUz * sx1 + rVz * y1 - rNz * dep1;

         // 左唇向暗处微压 (-rN * 0.024)，右唇向外错折凸出 (+rN * 0.036)
         float lOut0 = -0.024F * scale * env0, lOut1 = -0.024F * scale * env1;
         float rOut0 = +0.038F * scale * env0, rOut1 = +0.038F * scale * env1;

         float l0x = cx + rUx * (sx0 - wl0) + rVx * y0 + rNx * lOut0;
         float l0y = cy + rUy * (sx0 - wl0) + rVy * y0 + rNy * lOut0;
         float l0z = cz + rUz * (sx0 - wl0) + rVz * y0 + rNz * lOut0;
         float l1x = cx + rUx * (sx1 - wl1) + rVx * y1 + rNx * lOut1;
         float l1y = cy + rUy * (sx1 - wl1) + rVy * y1 + rNy * lOut1;
         float l1z = cz + rUz * (sx1 - wl1) + rVz * y1 + rNz * lOut1;

         float rt0x = cx + rUx * (sx0 + wr0) + rVx * y0 + rNx * rOut0;
         float rt0y = cy + rUy * (sx0 + wr0) + rVy * y0 + rNy * rOut0;
         float rt0z = cz + rUz * (sx0 + wr0) + rVz * y0 + rNz * rOut0;
         float rt1x = cx + rUx * (sx1 + wr1) + rVx * y1 + rNx * rOut1;
         float rt1y = cy + rUy * (sx1 + wr1) + rVy * y1 + rNy * rOut1;
         float rt1z = cz + rUz * (sx1 + wr1) + rVz * y1 + rNz * rOut1;

         // 立体楔形左右凹谷腔壁（左壁微朝右倾、右壁微朝左倾，侧面观察也有饱满 3D 体积）
         this.emitDoubleSidedCavityQuad(
            l0x, l0y, l0z, 0.0F, t0, m0x, m0y, m0z, 0.5F, t0,
            m1x, m1y, m1z, 0.5F, t1, l1x, l1y, l1z, 0.0F, t1,
            rNx * 0.85F + rUx * 0.52F, rUy * 0.52F, rNz * 0.85F + rUz * 0.52F,
            lipEnergy, alpha, openness
         );
         this.emitDoubleSidedCavityQuad(
            m0x, m0y, m0z, 0.5F, t0, rt0x, rt0y, rt0z, 1.0F, t0,
            rt1x, rt1y, rt1z, 1.0F, t1, m1x, m1y, m1z, 0.5F, t1,
            rNx * 0.85F - rUx * 0.52F, -rUy * 0.52F, rNz * 0.85F - rUz * 0.52F,
            lipEnergy, alpha, openness
         );

         // ── 前层外翻立体折面（右唇显著外卷成锋锐晶体切面，左唇收敛压暗） ──
         float rimW0 = (0.044F + 0.024F * openness) * scale * (0.08F + 0.92F * Mth.sqrt(env0));
         float rimW1 = (0.044F + 0.024F * openness) * scale * (0.08F + 0.92F * Mth.sqrt(env1));
         float foldOut0 = 0.026F * scale * env0, foldOut1 = 0.026F * scale * env1;

         // 右唇主锋折面（向外翻折 +rN * foldOut，承接最强冰青×铂银切锋）
         this.emitRiftLipQuad(
            rt0x - rUx * (wr0 * 0.16F), rt0y - rUy * (wr0 * 0.16F), rt0z - rUz * (wr0 * 0.16F),
            rt0x + rUx * rimW0 + rNx * foldOut0, rt0y + rUy * rimW0 + rNy * foldOut0, rt0z + rUz * rimW0 + rNz * foldOut0,
            rt1x + rUx * rimW1 + rNx * foldOut1, rt1y + rUy * rimW1 + rNy * foldOut1, rt1z + rUz * rimW1 + rNz * foldOut1,
            rt1x - rUx * (wr1 * 0.16F), rt1y - rUy * (wr1 * 0.16F), rt1z - rUz * (wr1 * 0.16F),
            t0, t1, rNx, rNy, rNz, 0, 1.00F, lipEnergy, alpha, openness
         );
         // 左唇压暗折面（向内微卷，克制深靛暗光衬托右唇反差）
         this.emitRiftLipQuad(
            l0x + rUx * (wl0 * 0.14F), l0y + rUy * (wl0 * 0.14F), l0z + rUz * (wl0 * 0.14F),
            l0x - rUx * (rimW0 * 0.72F) - rNx * (foldOut0 * 0.55F), l0y - rUy * (rimW0 * 0.72F) - rNy * (foldOut0 * 0.55F), l0z - rUz * (rimW0 * 0.72F) - rNz * (foldOut0 * 0.55F),
            l1x - rUx * (rimW1 * 0.72F) - rNx * (foldOut1 * 0.55F), l1y - rUy * (rimW1 * 0.72F) - rNy * (foldOut1 * 0.55F), l1z - rUz * (rimW1 * 0.72F) - rNz * (foldOut1 * 0.55F),
            l1x + rUx * (wl1 * 0.14F), l1y + rUy * (wl1 * 0.14F), l1z + rUz * (wl1 * 0.14F),
            t0, t1, rNx, rNy, rNz, 0, 0.34F, lipEnergy * 0.78F, alpha, openness
         );

         // ── 后层错开立体折面（严丝合缝咬合主腔内沿，纵深错落 -0.056m + 纵向错位 -0.026m，彻底杜绝脱节悬空缝！） ──
         float bDepthX = -rVx * (0.026F * scale) - rNx * (0.056F * scale);
         float bDepthY = -rVy * (0.026F * scale) - rNy * (0.056F * scale);
         float bDepthZ = -rVz * (0.026F * scale) - rNz * (0.056F * scale);
         float backRim0 = rimW0 * 1.18F, backRim1 = rimW1 * 1.18F;
         // 画面右侧后错位暗折面：内边深嵌主腔内侧 +wl*0.28，无缝向外伸出深空蓝黑折层
         this.emitRiftLipQuad(
            l0x + rUx * (wl0 * 0.28F) + bDepthX, l0y + rUy * (wl0 * 0.28F) + bDepthY, l0z + rUz * (wl0 * 0.28F) + bDepthZ,
            l0x - rUx * (backRim0 * 0.95F) + bDepthX, l0y - rUy * (backRim0 * 0.95F) + bDepthY, l0z - rUz * (backRim0 * 0.95F) + bDepthZ,
            l1x - rUx * (backRim1 * 0.95F) + bDepthX, l1y - rUy * (backRim1 * 0.95F) + bDepthY, l1z - rUz * (backRim1 * 0.95F) + bDepthZ,
            l1x + rUx * (wl1 * 0.28F) + bDepthX, l1y + rUy * (wl1 * 0.28F) + bDepthY, l1z + rUz * (wl1 * 0.28F) + bDepthZ,
            t0, t1, rNx, rNy, rNz, 1, 0.62F, lipEnergy * 0.82F, alpha, openness
         );
         // 画面左侧后错位折面：同样无缝嵌接主腔内沿，拉出 3/4 侧面双层立体裂谷厚感
         this.emitRiftLipQuad(
            rt0x - rUx * (wr0 * 0.26F) - bDepthX * 0.25F - rNx * (0.062F * scale), rt0y - rUy * (wr0 * 0.26F) - bDepthY * 0.25F - rNy * (0.062F * scale), rt0z - rUz * (wr0 * 0.26F) - bDepthZ * 0.25F - rNz * (0.062F * scale),
            rt0x + rUx * (backRim0 * 0.82F) - bDepthX * 0.25F - rNx * (0.062F * scale), rt0y + rUy * (backRim0 * 0.82F) - bDepthY * 0.25F - rNy * (0.062F * scale), rt0z + rUz * (backRim0 * 0.82F) - bDepthZ * 0.25F - rNz * (0.062F * scale),
            rt1x + rUx * (backRim1 * 0.82F) - bDepthX * 0.25F - rNx * (0.062F * scale), rt1y + rUy * (backRim1 * 0.82F) - bDepthY * 0.25F - rNy * (0.062F * scale), rt1z + rUz * (backRim1 * 0.82F) - bDepthZ * 0.25F - rNz * (0.062F * scale),
            rt1x - rUx * (wr1 * 0.26F) - bDepthX * 0.25F - rNx * (0.062F * scale), rt1y - rUy * (wr1 * 0.26F) - bDepthY * 0.25F - rNy * (0.062F * scale), rt1z - rUz * (wr1 * 0.26F) - bDepthZ * 0.25F - rNz * (0.062F * scale),
            t0, t1, rNx, rNy, rNz, 1, 0.44F, lipEnergy * 0.78F, alpha, openness
         );
      }

      // ── 3 条不等长、带折角与饱满楔形暗腔的非对称分叉裂痕（绝不细如铅笔毛刺，绝不对称树枝纹） ──
      // 分叉 A（左上长主叉：从折角 t=0.68 斜裂向上左，指向双生大镜 #0）
      this.emitRiftBranch(
         cx + rUx * (RIFT_SPINE_X[12] * scale + RIFT_W_RIGHT[12] * maxHalfW * 0.62F) + rVx * ((RIFT_T[12] * 2.0F - 1.0F) * halfH) + rNx * (0.022F * scale),
         cy + rUy * (RIFT_SPINE_X[12] * scale + RIFT_W_RIGHT[12] * maxHalfW * 0.62F) + rVy * ((RIFT_T[12] * 2.0F - 1.0F) * halfH) + rNy * (0.022F * scale),
         cz + rUz * (RIFT_SPINE_X[12] * scale + RIFT_W_RIGHT[12] * maxHalfW * 0.62F) + rVz * ((RIFT_T[12] * 2.0F - 1.0F) * halfH) + rNz * (0.022F * scale),
         rUx * 0.82F + rVx * 0.52F + rNx * 0.22F, rUy * 0.82F + rVy * 0.52F, rUz * 0.82F + rVz * 0.52F + rNz * 0.22F,
         rNx, rNy, rNz, 0.415F * scale * (0.85F + 0.30F * openness), 0.048F * scale * (0.82F + 0.34F * openness),
         +1.0F, 2, 1.00F, lipEnergy * 1.15F, alpha, openness
      );
      // 分叉 B（右下中叉：从折角 t=0.32 斜裂向右下，楔形黑缝立体清晰）
      this.emitRiftBranch(
         cx + rUx * (RIFT_SPINE_X[6] * scale - RIFT_W_LEFT[6] * maxHalfW * 0.60F) + rVx * ((RIFT_T[6] * 2.0F - 1.0F) * halfH) - rNx * (0.012F * scale),
         cy + rUy * (RIFT_SPINE_X[6] * scale - RIFT_W_LEFT[6] * maxHalfW * 0.60F) + rVy * ((RIFT_T[6] * 2.0F - 1.0F) * halfH) - rNy * (0.012F * scale),
         cz + rUz * (RIFT_SPINE_X[6] * scale - RIFT_W_LEFT[6] * maxHalfW * 0.60F) + rVz * ((RIFT_T[6] * 2.0F - 1.0F) * halfH) - rNz * (0.012F * scale),
         -rUx * 0.88F - rVx * 0.40F - rNx * 0.18F, -rUy * 0.88F - rVy * 0.40F, -rUz * 0.88F - rVz * 0.40F - rNz * 0.18F,
         rNx, rNy, rNz, 0.325F * scale * (0.85F + 0.30F * openness), 0.040F * scale * (0.82F + 0.34F * openness),
         -1.0F, 2, 0.92F, lipEnergy * 1.05F, alpha, openness
      );
      // 分叉 C（中上偏右短锐刺叉：短促楔裂，拔刀峰值燃起冷青/洋红过载）
      this.emitRiftBranch(
         cx + rUx * (RIFT_SPINE_X[10] * scale - RIFT_W_LEFT[10] * maxHalfW * 0.56F) + rVx * ((RIFT_T[10] * 2.0F - 1.0F) * halfH) + rNx * (0.008F * scale),
         cy + rUy * (RIFT_SPINE_X[10] * scale - RIFT_W_LEFT[10] * maxHalfW * 0.56F) + rVy * ((RIFT_T[10] * 2.0F - 1.0F) * halfH) + rNy * (0.008F * scale),
         cz + rUz * (RIFT_SPINE_X[10] * scale - RIFT_W_LEFT[10] * maxHalfW * 0.56F) + rVz * ((RIFT_T[10] * 2.0F - 1.0F) * halfH) + rNz * (0.008F * scale),
         -rUx * 0.74F + rVx * 0.66F + rNx * 0.14F, -rUy * 0.74F + rVy * 0.66F, -rUz * 0.74F + rVz * 0.66F + rNz * 0.14F,
         rNx, rNy, rNz, 0.215F * scale * (0.82F + 0.36F * openness), 0.032F * scale * (0.80F + 0.36F * openness),
         +0.7F, 2, 0.88F, lipEnergy * (1.00F + 0.42F * tear), alpha * 0.96F, openness
      );
   }

   private void emitRiftBranch(
      float ox, float oy, float oz,
      float dirX, float dirY, float dirZ,
      float nX, float nY, float nZ,
      float length, float baseW, float kinkSign,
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

      float[] sArr = new float[]{ 0.00F, 0.28F, 0.56F, 0.82F, 1.00F };
      float[] kArr = new float[]{ 0.00F, +0.024F * kinkSign, -0.014F * kinkSign, +0.020F * kinkSign, +0.008F * kinkSign };
      float[] wArr = new float[]{ 1.00F, 0.78F, 0.50F, 0.22F, 0.00F };

      for (int i = 0; i < 4; i++) {
         float p0x = ox + dirX * (sArr[i] * length) + latX * kArr[i];
         float p0y = oy + dirY * (sArr[i] * length) + latY * kArr[i];
         float p0z = oz + dirZ * (sArr[i] * length) + latZ * kArr[i];
         float p1x = ox + dirX * (sArr[i + 1] * length) + latX * kArr[i + 1];
         float p1y = oy + dirY * (sArr[i + 1] * length) + latY * kArr[i + 1];
         float p1z = oz + dirZ * (sArr[i + 1] * length) + latZ * kArr[i + 1];
         float w0 = baseW * wArr[i], w1 = baseW * wArr[i + 1];

         // 分叉独立深黑暗缝
         this.emitDoubleSidedCavityQuad(
            p0x - latX * (w0 * 0.52F) - nX * 0.016F, p0y - latY * (w0 * 0.52F) - nY * 0.016F, p0z - latZ * (w0 * 0.52F) - nZ * 0.016F, 0.10F, 0.20F + sArr[i] * 0.60F,
            p0x + latX * (w0 * 0.52F) - nX * 0.016F, p0y + latY * (w0 * 0.52F) - nY * 0.016F, p0z + latZ * (w0 * 0.52F) - nZ * 0.016F, 0.90F, 0.20F + sArr[i] * 0.60F,
            p1x + latX * (w1 * 0.52F) - nX * 0.016F, p1y + latY * (w1 * 0.52F) - nY * 0.016F, p1z + latZ * (w1 * 0.52F) - nZ * 0.016F, 0.90F, 0.20F + sArr[i + 1] * 0.60F,
            p1x - latX * (w1 * 0.52F) - nX * 0.016F, p1y - latY * (w1 * 0.52F) - nY * 0.016F, p1z - latZ * (w1 * 0.52F) - nZ * 0.016F, 0.10F, 0.20F + sArr[i + 1] * 0.60F,
            nX, nY, nZ, energy * 0.92F, alpha * 0.96F, openness
         );
         // 分叉单侧锋锐折刃
         this.emitRiftLipQuad(
            p0x - latX * (w0 * 0.22F), p0y - latY * (w0 * 0.22F), p0z - latZ * (w0 * 0.22F),
            p0x + latX * (w0 * 1.18F), p0y + latY * (w0 * 1.18F), p0z + latZ * (w0 * 1.18F),
            p1x + latX * (w1 * 1.18F), p1y + latY * (w1 * 1.18F), p1z + latZ * (w1 * 1.18F),
            p1x - latX * (w1 * 0.22F), p1y - latY * (w1 * 0.22F), p1z - latZ * (w1 * 0.22F),
            0.14F + sArr[i] * 0.74F, 0.14F + sArr[i + 1] * 0.74F,
            nX, nY, nZ, layerIdx, rimBright, energy, alpha * 0.98F, openness
         );
      }
   }

   // ═══════════════════════════════════════════════════════════════════════════════════════════
   // Layer 2：外围「精密神构 × 断界厚晶」大背轮主圣环 × 反倾交叉副环 × 近裂口引信短弧
   // ═══════════════════════════════════════════════════════════════════════════════════════════
   private void buildMultiPlaneOrbitalArcs(
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float scale, float alpha, TerminusPresencePhysics phys,
      @Nullable ShadowProxy.PlayerSlot shadowSlot
   ) {
      this.haloBuilder.buildAllRings(this, baseX, baseY, baseZ, leftX, leftZ, backX, backZ, scale, alpha, phys, shadowSlot);
   }

   // ═══════════════════════════════════════════════════════════════════════════════════════════
   // Layer 3：8 片非凸厚晶主碎镜（含 2 片双生微裂错位镜 + 真多面体隆起折晶 + 宽斜倒角侧壁）
   // ═══════════════════════════════════════════════════════════════════════════════════════════
   private void buildDriftingThickShards(
      FxFrame frame,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float riftCx, float riftCy, float riftCz,
      TerminusPresencePhysics phys, float deploy, float scale, float combat, float charge, float vis, int shardBudget,
      @Nullable ShadowProxy.PlayerSlot shadowSlot, @Nullable Vec3[] outShardWorldAnchors
   ) {
      int count = Math.max(4, Math.min(TerminusPresencePhysics.MAX_SHARDS, shardBudget));
      for (int i = 0; i < count; i++) {
         TerminusPresenceSpecs.ShardSpec spec = TerminusPresenceSpecs.SHARD_SPECS[i];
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

         this.tmpV0.set(1.0F, 0.0F, 0.0F); this.tmpRot.transform(this.tmpV0);
         float uX = this.tmpV0.x * leftX + this.tmpV0.z * backX, uY = this.tmpV0.y, uZ = this.tmpV0.x * leftZ + this.tmpV0.z * backZ;
         this.tmpV1.set(0.0F, 1.0F, 0.0F); this.tmpRot.transform(this.tmpV1);
         float vX = this.tmpV1.x * leftX + this.tmpV1.z * backX, vY = this.tmpV1.y, vZ = this.tmpV1.x * leftZ + this.tmpV1.z * backZ;
         this.tmpV2.set(0.0F, 0.0F, 1.0F); this.tmpRot.transform(this.tmpV2);
         float nX = this.tmpV2.x * leftX + this.tmpV2.z * backX, nY = this.tmpV2.y, nZ = this.tmpV2.x * leftZ + this.tmpV2.z * backZ;

         // 指向中心裂口的受光方向，驱动“每片只突出迎裂局部切锋与少数尖角，其余沉入深渊暗部”
         float toRx = riftCx - cx, toRy = riftCy - cy, toRz = riftCz - cz;
         float toRiftU = toRx * uX + toRy * uY + toRz * uZ;
         float toRiftV = toRx * vX + toRy * vY + toRz * vZ;
         float toRiftLen = Mth.sqrt(toRiftU * toRiftU + toRiftV * toRiftV);
         if (toRiftLen > 1.0E-4F) {
            toRiftU /= toRiftLen; toRiftV /= toRiftLen;
         } else {
            toRiftU = 0.7F; toRiftV = 0.7F;
         }
         float biasAng = (spec.seed - 0.5F) * 0.65F;
         float cb = Mth.cos(biasAng), sb = Mth.sin(biasAng);
         float rimDirU = toRiftU * cb - toRiftV * sb;
         float rimDirV = toRiftU * sb + toRiftV * cb;

         float hw = spec.halfW * scale;
         float hh = spec.halfH * scale;
         float halfThick = spec.thickness * 0.5F * Math.min(deploy, 1.05F);
         float affinity = Mth.clamp(phys.shardRiftAffinity[i] + phys.shardTetherFlash[i] * 0.75F, 0.0F, 1.0F);
         float energy = 1.05F + 0.85F * combat + 0.45F * charge + 0.95F * phys.shardTetherFlash[i] + 0.30F * affinity;

         FacetPoly mainPoly = SHARD_MAIN_POLYS[spec.polyProfile];
         this.emitFacetedThickShard(
            i, cx, cy, cz, uX, uY, uZ, vX, vY, vZ, nX, nY, nZ,
            hw, hh, halfThick, mainPoly, rimDirU, rimDirV, spec.seed, affinity, energy, vis
         );

         // 精准采样该碎镜真实上下主锋尖的世界坐标，驱动零脱节的 3D 扭转墨影锋刃拖尾带
         this.sampleShardTipsToTrail(
            frame, phys, i, cx, cy, cz, uX, uY, uZ, vX, vY, vZ, hw, hh, mainPoly
         );

         // 双生微裂镜副瓣（沿斜裂缝法向精锐拉开 1.2~2.8cm，绝不臃肿发白）
         if (spec.twinSplit) {
            FacetPoly subPoly = (spec.polyProfile == 0) ? TWIN_SUB_0 : TWIN_SUB_2;
            float gapDist = 0.013F * phys.shardSplitGap[i] * scale;
            float subCx = cx + uX * gapDist + vX * (-gapDist * 0.28F) + nX * (0.007F * scale);
            float subCy = cy + uY * gapDist + vY * (-gapDist * 0.28F) + nY * (0.007F * scale);
            float subCz = cz + uZ * gapDist + vZ * (-gapDist * 0.28F) + nZ * (0.007F * scale);
            this.emitFacetedThickShard(
               i, subCx, subCy, subCz, uX, uY, uZ, vX, vY, vZ, nX, nY, nZ,
               hw, hh, halfThick * 0.90F, subPoly, rimDirU, rimDirV, Mth.frac(spec.seed + 0.13F), affinity, energy * 1.06F, vis
            );
         }

         if (shadowSlot != null) {
            float srW = hw * 0.84F, srH = hh * 0.84F;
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

   /** 从主多边形轮廓提取真实最高与最低锋尖世界坐标写入历史环表（与实体尖端 0mm 贴合）。 */
   private void sampleShardTipsToTrail(
      FxFrame frame, TerminusPresencePhysics phys, int idx,
      float cx, float cy, float cz,
      float uX, float uY, float uZ, float vX, float vY, float vZ,
      float hw, float hh, FacetPoly poly
   ) {
      float[][] vs = poly.verts;
      int topI = 0, botI = 0;
      for (int k = 1; k < vs.length; k++) {
         if (vs[k][1] > vs[topI][1]) topI = k;
         if (vs[k][1] < vs[botI][1]) botI = k;
      }
      float kx = poly.kernelX * hw, ky = poly.kernelY * hh;
      float tLx = kx + (vs[topI][0] * hw - kx) * 0.915F;
      float tLy = ky + (vs[topI][1] * hh - ky) * 0.915F;
      float bLx = kx + (vs[botI][0] * hw - kx) * 0.915F;
      float bLy = ky + (vs[botI][1] * hh - ky) * 0.915F;

      double topWx = frame.camera.x + cx + uX * tLx + vX * tLy;
      double topWy = frame.camera.y + cy + uY * tLx + vY * tLy;
      double topWz = frame.camera.z + cz + uZ * tLx + vZ * tLy;
      double botWx = frame.camera.x + cx + uX * bLx + vX * bLy;
      double botWy = frame.camera.y + cy + uY * bLx + vY * bLy;
      double botWz = frame.camera.z + cz + uZ * bLx + vZ * bLy;

      phys.trailHistory.sampleShard(
         idx, phys.simTimeSec, topWx, topWy, topWz, botWx, botWy, botWz,
         phys.shardKickStrength(idx), phys.unsheatheTearFlash(), phys.shardFlipRate(idx), phys.shardTetherFlash[idx]
      );
   }

   /**
    * 方案 C 主碎镜「断界墨影 × 锋尖双细丝」3D 扭转切痕带构建器：
    * 采用 Catmull-Rom 2× 弧线细分 + 尾端刀锋收拢 + 速度门控（待机 0 杂乱，奔跑/急转/拔刀丝滑绽放）。
    */
   private void buildShardTrailRibbons(FxFrame frame, TerminusPresencePhysics phys, int shardBudget, float combat, float vis) {
      if (vis <= 0.04F) {
         return;
      }
      int count = Math.max(4, Math.min(TerminusPresencePhysics.MAX_SHARDS, shardBudget));
      TerminusPresenceTrailHistory hist = phys.trailHistory;
      float now = phys.simTimeSec;
      float tear = phys.unsheatheTearFlash();
      double camX = frame.camera.x, camY = frame.camera.y, camZ = frame.camera.z;

      for (int i = 0; i < count; i++) {
         float gain = hist.shardGain(i);
         int nCnt = hist.shardNodeCount(i);
         if (gain < 0.015F || nCnt < 2) {
            continue;
         }
         TerminusPresenceSpecs.ShardSpec spec = TerminusPresenceSpecs.SHARD_SPECS[i];
         boolean isOuter = !spec.nearRiftCluster;
         float maxLife = (isOuter ? 0.28F : 0.19F) + 0.08F * tear + 0.04F * combat;
         int uv1x = PART_SHARD_TRAIL | ((i & 15) << 4);
         int uv2yOuter = packUnit16(isOuter ? 1.0F : 0.25F);

         // 1) 按时间窗口截断，再计算真实 3D 累计弧长：彻底消除“静止待机后瞬间拔刀/起跑”时尾部堆叠节点造成的方幕布平截！
         int lastValid = 1;
         for (int k = 1; k < nCnt; k++) {
            lastValid = k;
            if ((now - hist.shardNodeTime(i, k)) >= maxLife) {
               break;
            }
         }
         double prevMx = 0.5 * (hist.shardTopX(i, 0) + hist.shardBotX(i, 0));
         double prevMy = 0.5 * (hist.shardTopY(i, 0) + hist.shardBotY(i, 0));
         double prevMz = 0.5 * (hist.shardTopZ(i, 0) + hist.shardBotZ(i, 0));
         this.trailCumLen[0] = 0.0F;
         int geomLast = 0;
         for (int k = 1; k <= lastValid; k++) {
            double mx = 0.5 * (hist.shardTopX(i, k) + hist.shardBotX(i, k));
            double my = 0.5 * (hist.shardTopY(i, k) + hist.shardBotY(i, k));
            double mz = 0.5 * (hist.shardTopZ(i, k) + hist.shardBotZ(i, k));
            float seg = (float)Math.sqrt((mx - prevMx) * (mx - prevMx) + (my - prevMy) * (my - prevMy) + (mz - prevMz) * (mz - prevMz));
            this.trailCumLen[k] = this.trailCumLen[k - 1] + seg;
            if (seg > 1.0E-4F) {
               geomLast = k;
            }
            prevMx = mx; prevMy = my; prevMz = mz;
         }
         float totalLen = this.trailCumLen[geomLast];
         if (geomLast < 1 || totalLen < 0.045F) {
            continue;
         }
         float lenT = Mth.clamp((totalLen - 0.045F) / 0.20F, 0.0F, 1.0F);
         float lenGate = lenT * lenT * (3.0F - 2.0F * lenT);
         // 短距瞬爆用更凌厉的内凹楔形收束 (exp=0.66)，长距冲刺/急转用修长刀锋燕尾收束 (exp=0.90)
         float aspectMix = Mth.clamp(totalLen / 0.90F, 0.0F, 1.0F);
         float taperExp = Mth.lerp(aspectMix, 0.66F, 0.90F);
         float taperAmp = Mth.lerp(aspectMix, 0.96F, 0.90F + 0.06F * tear);

         // 逐段进行 Catmull-Rom 2× 平滑细分，急转弯 280°/s 亦成丝滑空间弧线
         float pBx = 0.0F, pBy = 0.0F, pBz = 0.0F, pTx = 0.0F, pTy = 0.0F, pTz = 0.0F;
         float pU = 0.0F, pOvc = 0.0F, pEng = 0.0F, pAlp = 0.0F;
         int pSpd = 0;
         boolean hasPrev = false;

         for (int k = 0; k < geomLast; k++) {
            float age0 = (now - hist.shardNodeTime(i, k)) / maxLife;
            float age1 = (now - hist.shardNodeTime(i, k + 1)) / maxLife;
            if (age0 >= 1.0F) {
               break;
            }
            int i0 = Math.max(0, k - 1);
            int i1 = k;
            int i2 = k + 1;
            int i3 = Math.min(geomLast, k + 2);

            int subSteps = (k < geomLast - 1) ? 2 : 1;
            int startSub = hasPrev ? 1 : 0;
            for (int sub = startSub; sub <= subSteps; sub++) {
               float f = (float)sub / (float)subSteps;
               float uArc = Mth.lerp(f, this.trailCumLen[k], this.trailCumLen[k + 1]) / totalLen;
               float uAge = Mth.clamp(Math.max(Mth.lerp(f, age0, age1), uArc), 0.0F, 1.0F);
               double rTx = catmullRom(hist.shardTopX(i, i0), hist.shardTopX(i, i1), hist.shardTopX(i, i2), hist.shardTopX(i, i3), f) - camX;
               double rTy = catmullRom(hist.shardTopY(i, i0), hist.shardTopY(i, i1), hist.shardTopY(i, i2), hist.shardTopY(i, i3), f) - camY;
               double rTz = catmullRom(hist.shardTopZ(i, i0), hist.shardTopZ(i, i1), hist.shardTopZ(i, i2), hist.shardTopZ(i, i3), f) - camZ;
               double rBx = catmullRom(hist.shardBotX(i, i0), hist.shardBotX(i, i1), hist.shardBotX(i, i2), hist.shardBotX(i, i3), f) - camX;
               double rBy = catmullRom(hist.shardBotY(i, i0), hist.shardBotY(i, i1), hist.shardBotY(i, i2), hist.shardBotY(i, i3), f) - camY;
               double rBz = catmullRom(hist.shardBotZ(i, i0), hist.shardBotZ(i, i1), hist.shardBotZ(i, i2), hist.shardBotZ(i, i3), f) - camZ;

               // 内凹刀锋锥形收拢（头端 100% 焊死上下尖端，尾端永远按真实 3D 弧长收尖归零！）
               float taper = Math.max(0.03F, 1.0F - taperAmp * (float)Math.pow(uAge, taperExp));
               double mX = 0.5 * (rTx + rBx), mY = 0.5 * (rTy + rBy), mZ = 0.5 * (rTz + rBz);
               float cTx = (float)(mX + (rTx - mX) * taper);
               float cTy = (float)(mY + (rTy - mY) * taper);
               float cTz = (float)(mZ + (rTz - mZ) * taper);
               float cBx = (float)(mX + (rBx - mX) * taper);
               float cBy = (float)(mY + (rBy - mY) * taper);
               float cBz = (float)(mZ + (rBz - mZ) * taper);

               float spd = Mth.lerp(f, hist.shardNodeSpeed(i, i1), hist.shardNodeSpeed(i, i2));
               float ovc = Mth.lerp(f, hist.shardNodeOvercharge(i, i1), hist.shardNodeOvercharge(i, i2));
               float tailEnv = (1.0F - uAge) * (1.0F - uAge * 0.45F);
               float alp = Mth.clamp(vis * gain * lenGate * tailEnv * (isOuter ? 0.98F : 0.86F), 0.0F, 1.0F);
               float eng = 0.85F + spd * 1.10F + ovc * 1.25F + combat * 0.38F;
               int spdPack = packUnit16(spd);

               if (hasPrev && (pAlp > 0.008F || alp > 0.008F)) {
                  this.emitTrailSegmentQuad(
                     pBx, pBy, pBz, pTx, pTy, pTz, pU, pOvc, pEng, pAlp, pSpd,
                     cBx, cBy, cBz, cTx, cTy, cTz, uAge, ovc, eng, alp, spdPack,
                     spec.seed, uv1x, uv2yOuter
                  );
               }
               pBx = cBx; pBy = cBy; pBz = cBz; pTx = cTx; pTy = cTy; pTz = cTz;
               pU = uAge; pOvc = ovc; pEng = eng; pAlp = alp; pSpd = spdPack;
               hasPrev = true;
               if (uAge >= 1.0F || uArc >= 0.999F) {
                  break;
               }
            }
         }
      }
   }

   private static double catmullRom(double p0, double p1, double p2, double p3, float t) {
      double t2 = t * t;
      double t3 = t2 * t;
      return 0.5 * ((2.0 * p1) + (-p0 + p2) * t + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2 + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3);
   }

   /**
    * 发射一块水密封闭的非凸多面体厚晶碎镜：
    * 星形核向外微隆起 (+0.38*halfThick) 形成真实钻石多折面法线 + 清晰宽斜倒角侧壁 (bevelShrink = 0.86)。
    */
   private void emitFacetedThickShard(
      int shardIdx, float cx, float cy, float cz,
      float uX, float uY, float uZ, float vX, float vY, float vZ, float nX, float nY, float nZ,
      float halfW, float halfH, float halfThick, FacetPoly fp,
      float rimDirU, float rimDirV, float seed, float affinity, float energy, float alpha
   ) {
      float[][] poly = fp.verts;
      int n = poly.length;
      // 立体厚晶斜倒角缩放：正面 0.915、背面 0.955，3/4 视角可清晰读出沉稳蓝曜厚晶侧壁且绝不发白臃肿！
      float frontBevel = 0.915F;
      float backBevel = 0.955F;
      float kx = fp.kernelX * halfW;
      float ky = fp.kernelY * halfH;

      for (int i = 0; i < n; i++) {
         float px = poly[i][0], py = poly[i][1];
         float lx = px * halfW, ly = py * halfH;
         float rx = lx - kx, ry = ly - ky;
         this.polyFrontX[i] = cx + uX * (kx + rx * frontBevel) + vX * (ky + ry * frontBevel) + nX * halfThick;
         this.polyFrontY[i] = cy + uY * (kx + rx * frontBevel) + vY * (ky + ry * frontBevel) + nY * halfThick;
         this.polyFrontZ[i] = cz + uZ * (kx + rx * frontBevel) + vZ * (ky + ry * frontBevel) + nZ * halfThick;

         this.polyBackX[i] = cx + uX * (kx + rx * backBevel) + vX * (ky + ry * backBevel) - nX * halfThick;
         this.polyBackY[i] = cy + uY * (kx + rx * backBevel) + vY * (ky + ry * backBevel) - nY * halfThick;
         this.polyBackZ[i] = cz + uZ * (kx + rx * backBevel) + vZ * (ky + ry * backBevel) - nZ * halfThick;

         this.polyU[i] = 0.5F + px * 0.48F;
         this.polyV[i] = 0.5F + py * 0.48F;

         float pLen = Mth.sqrt(px * px + py * py);
         float dirDot = (pLen > 1.0E-4F) ? ((px / pLen) * rimDirU + (py / pLen) * rimDirV) : 0.0F;
         float dirW = Mth.clamp((dirDot + 0.14F) * 0.95F, 0.0F, 1.0F);
         this.polyDirRim[i] = dirW * dirW;
      }

      int faceUv1x = PART_SHARD_FACE | ((shardIdx & 15) << 4);
      int wallUv1x = PART_SHARD_WALL | ((shardIdx & 15) << 4);
      int uv2yAff = packUnit16(affinity);
      int edgeCenter = packUnit16(0.0F);
      int edgeBorder = packUnit16(1.0F);

      // 保持水密微弧立体厚晶，正面/背面统一平滑主法线，彻底消除星形三角扇辐射折线穿帮（真实宝石斜切脊由片元着色器按连续 UV 空间解析）！
      float ridgeLift = halfThick * 0.10F;
      float fCx = cx + uX * kx + vX * ky + nX * (halfThick + ridgeLift);
      float fCy = cy + uY * kx + vY * ky + nY * (halfThick + ridgeLift);
      float fCz = cz + uZ * kx + vZ * ky + nZ * (halfThick + ridgeLift);
      float bCx = cx + uX * kx + vX * ky - nX * (halfThick + ridgeLift * 0.85F);
      float bCy = cy + uY * kx + vY * ky - nY * (halfThick + ridgeLift * 0.85F);
      float bCz = cz + uZ * kx + vZ * ky - nZ * (halfThick + ridgeLift * 0.85F);
      float ku = 0.5F + fp.kernelX * 0.48F;
      float kv = 0.5F + fp.kernelY * 0.48F;

      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         boolean isSplitEdge = (i == fp.splitEdgeIdx);

         float rimI = isSplitEdge ? 1.0F : this.polyDirRim[i];
         float rimJ = isSplitEdge ? 1.0F : this.polyDirRim[j];

         emitTriOutwardPerVertexMeta(this.shardBuf,
            fCx, fCy, fCz, ku, kv, edgeCenter, packUnit16(0.08F),
            this.polyFrontX[i], this.polyFrontY[i], this.polyFrontZ[i], this.polyU[i], this.polyV[i], edgeBorder, packUnit16(rimI),
            this.polyFrontX[j], this.polyFrontY[j], this.polyFrontZ[j], this.polyU[j], this.polyV[j], edgeBorder, packUnit16(rimJ),
            nX, nY, nZ, seed, isSplitEdge ? 1.0F : 0.72F, energy, alpha, faceUv1x, uv2yAff
         );

         emitTriOutwardPerVertexMeta(this.shardBuf,
            bCx, bCy, bCz, ku, kv, edgeCenter, packUnit16(0.06F),
            this.polyBackX[j], this.polyBackY[j], this.polyBackZ[j], this.polyU[j], this.polyV[j], edgeBorder, packUnit16(rimJ * 0.88F),
            this.polyBackX[i], this.polyBackY[i], this.polyBackZ[i], this.polyU[i], this.polyV[i], edgeBorder, packUnit16(rimI * 0.88F),
            -nX, -nY, -nZ, seed, isSplitEdge ? 0.92F : 0.56F, energy * 0.92F, alpha, faceUv1x, uv2yAff
         );

         // 宽斜倒角厚晶侧壁（精确外法线：CCW 逆时针边 i->j 的右侧为外）
         float ex = poly[j][0] - poly[i][0], ey = poly[j][1] - poly[i][1];
         float oLen = Mth.sqrt(ex * ex + ey * ey);
         float outLx = (oLen > 1.0E-4F) ? (ey / oLen) : 0.0F;
         float outLy = (oLen > 1.0E-4F) ? (-ex / oLen) : 1.0F;
         float edgeNX = (uX * outLx + vX * outLy) * 0.84F + nX * 0.54F;
         float edgeNY = (uY * outLx + vY * outLy) * 0.84F + nY * 0.54F;
         float edgeNZ = (uZ * outLx + vZ * outLy) * 0.84F + nZ * 0.54F;
         float eLen = Mth.sqrt(edgeNX * edgeNX + edgeNY * edgeNY + edgeNZ * edgeNZ);
         if (eLen > 1.0E-4F) {
            edgeNX /= eLen; edgeNY /= eLen; edgeNZ /= eLen;
         }
         float t0 = (float)i / (float)n, t1 = (float)(i + 1) / (float)n;
         float wallRim = isSplitEdge ? 1.0F : (0.5F * (this.polyDirRim[i] + this.polyDirRim[j]));
         // auxG >= 0.92 通知着色器此侧壁为“双生微裂缝隙内切面”，点亮缝隙冷青电光！
         float wallRole = isSplitEdge ? 0.98F : Mth.clamp(wallRim * 0.82F, 0.0F, 0.82F);
         emitQuadOutward(this.shardBuf,
            this.polyFrontX[i], this.polyFrontY[i], this.polyFrontZ[i], t0, 0.0F, edgeBorder,
            this.polyBackX[i], this.polyBackY[i], this.polyBackZ[i], t0, 1.0F, edgeBorder,
            this.polyBackX[j], this.polyBackY[j], this.polyBackZ[j], t1, 1.0F, edgeBorder,
            this.polyFrontX[j], this.polyFrontY[j], this.polyFrontZ[j], t1, 0.0F, edgeBorder,
            edgeNX, edgeNY, edgeNZ, seed, wallRole, isSplitEdge ? energy * 1.40F : energy, alpha,
            wallUv1x, packUnit16(wallRim), uv2yAff
         );
      }
      this.hasShards = true;
   }

   // ═══════════════════════════════════════════════════════════════════════════════════════════
   // Layer 4a：12~16 枚小型尖锐 3D 碎晶（更亮、更锐、沿轨流动 / 裂口剥离 / 外围肩侧）
   // ═══════════════════════════════════════════════════════════════════════════════════════════
   private void buildMicroCrystals(
      FxFrame frame,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      TerminusPresencePhysics phys, float scale, float combat, float vis, int microBudget,
      @Nullable Vec3[] outMicroWorldAnchors, @Nullable Vec3[] outMicroPrevWorldAnchors
   ) {
      int count = Math.max(4, Math.min(TerminusPresencePhysics.MAX_MICRO_SHARDS, microBudget));
      for (int i = 0; i < count; i++) {
         TerminusPresenceSpecs.MicroShardSpec ms = TerminusPresenceSpecs.MICRO_SPECS[i];
         float ma = phys.microAlpha[i] * vis;
         float locL = phys.microLocalLeft[i];
         float locU = phys.microLocalUp[i];
         float locB = phys.microLocalBack[i];
         float cx = (float)baseX + leftX * locL + backX * locB;
         float cy = (float)baseY + locU;
         float cz = (float)baseZ + leftZ * locL + backZ * locB;

         double wx = cx + frame.camera.x, wy = cy + frame.camera.y, wz = cz + frame.camera.z;
         phys.trailHistory.sampleMicro(i, phys.simTimeSec, wx, wy, wz, phys.microFlash[i], phys.microAlpha[i]);

         if (outMicroWorldAnchors != null && i < outMicroWorldAnchors.length) {
            outMicroWorldAnchors[i] = ma > 0.05F ? new Vec3(wx, wy, wz) : null;
         }
         if (outMicroPrevWorldAnchors != null && i < outMicroPrevWorldAnchors.length) {
            float pL = phys.microPrevLeft[i], pU = phys.microPrevUp[i], pB = phys.microPrevBack[i];
            double px = baseX + leftX * pL + backX * pB + frame.camera.x;
            double py = baseY + pU + frame.camera.y;
            double pz = baseZ + leftZ * pL + backZ * pB + frame.camera.z;
            outMicroPrevWorldAnchors[i] = ma > 0.05F ? new Vec3(px, py, pz) : null;
         }
         if (ma <= 0.01F) {
            continue;
         }

         this.tmpRot.identity()
            .rotateY(phys.microYawRad[i])
            .rotateX(phys.microPitchRad[i])
            .rotateZ(phys.microRollRad[i]);
         this.tmpV0.set(1.0F, 0.0F, 0.0F); this.tmpRot.transform(this.tmpV0);
         float uX = this.tmpV0.x * leftX + this.tmpV0.z * backX, uY = this.tmpV0.y, uZ = this.tmpV0.x * leftZ + this.tmpV0.z * backZ;
         this.tmpV1.set(0.0F, 1.0F, 0.0F); this.tmpRot.transform(this.tmpV1);
         float vX = this.tmpV1.x * leftX + this.tmpV1.z * backX, vY = this.tmpV1.y, vZ = this.tmpV1.x * leftZ + this.tmpV1.z * backZ;
         this.tmpV2.set(0.0F, 0.0F, 1.0F); this.tmpRot.transform(this.tmpV2);
         float nX = this.tmpV2.x * leftX + this.tmpV2.z * backX, nY = this.tmpV2.y, nZ = this.tmpV2.x * leftZ + this.tmpV2.z * backZ;

         float flash = phys.microFlash[i];
         float energy = 1.45F + combat * 0.90F + flash * 1.45F;
         this.emitMicroCrystal(
            i, ms.group, cx, cy, cz,
            uX, uY, uZ, vX, vY, vZ, nX, nY, nZ,
            ms.length * 0.55F * scale, ms.width * 0.50F * scale, ms.width * 0.34F * scale,
            ms.seed, flash, energy, ma
         );
      }
      if (outMicroWorldAnchors != null) {
         for (int i = count; i < outMicroWorldAnchors.length; i++) {
            outMicroWorldAnchors[i] = null;
         }
      }
   }

   // ═══════════════════════════════════════════════════════════════════════════════════════════
   // Layer 4b：裂口后方 3 片不完整透明折射薄片（Warp 强刚性错位 + 极克制发丝锋边与短裂纹）
   // ═══════════════════════════════════════════════════════════════════════════════════════════
   private void buildBackShearPanes(
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      TerminusPresencePhysics phys, float scale, float combat, float vis
   ) {
      for (int p = 0; p < TerminusPresencePhysics.MAX_SHEAR_PANES; p++) {
         float[] lo = SHEAR_PANE_LAYOUT[p];
         float locL = lo[0] + phys.paneOffsetLeft[p];
         float locU = lo[1] + phys.paneOffsetUp[p];
         float locB = lo[2] + phys.paneOffsetBack[p];
         float cx = (float)baseX + leftX * locL + backX * locB;
         float cy = (float)baseY + locU;
         float cz = (float)baseZ + leftZ * locL + backZ * locB;

         this.tmpRot.identity()
            .rotateY(lo[5])
            .rotateX(lo[6])
            .rotateZ(lo[7] + phys.paneTiltRoll[p]);
         this.tmpV0.set(1.0F, 0.0F, 0.0F); this.tmpRot.transform(this.tmpV0);
         float uX = this.tmpV0.x * leftX + this.tmpV0.z * backX, uY = this.tmpV0.y, uZ = this.tmpV0.x * leftZ + this.tmpV0.z * backZ;
         this.tmpV1.set(0.0F, 1.0F, 0.0F); this.tmpRot.transform(this.tmpV1);
         float vX = this.tmpV1.x * leftX + this.tmpV1.z * backX, vY = this.tmpV1.y, vZ = this.tmpV1.x * leftZ + this.tmpV1.z * backZ;
         this.tmpV2.set(0.0F, 0.0F, 1.0F); this.tmpRot.transform(this.tmpV2);
         float nX = this.tmpV2.x * leftX + this.tmpV2.z * backX, nY = this.tmpV2.y, nZ = this.tmpV2.x * leftZ + this.tmpV2.z * backZ;

         this.emitTransparentShearPane(
            p, cx, cy, cz, uX, uY, uZ, vX, vY, vZ, nX, nY, nZ,
            lo[3] * scale, lo[4] * scale,
            SHEAR_PANE_POLYS[p], SHEAR_PANE_RIM_MASK[p],
            lo[8], phys.paneWarpStrength, 0.19F + p * 0.29F,
            0.90F + combat * 0.65F, vis
         );
      }
   }
}
