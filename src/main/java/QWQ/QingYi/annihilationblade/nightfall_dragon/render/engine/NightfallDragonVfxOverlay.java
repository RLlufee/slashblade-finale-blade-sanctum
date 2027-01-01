package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 永夜引擎国风水墨魔焰龙气绸带、古龙篆纹气环与 3D 紫金雷电弧覆盖层。
 * <p>
 * 面向 D1 活体龙躯/龙翼、D3 陨坑以及后续三态奇观与技能提供双通道合批特效：
 * <ul>
 *   <li>Mode 0（{@code nf_vfx_ink_flame.png}）：沿龙脊 3 股螺旋龙气绸带 + 24 帧眼尾/龙角/龙须/尾尖/翼尖水墨长尾迹；</li>
 *   <li>Mode 1（{@code nf_vfx_dragon_rune_ring.png}）：沿龙首破空、强下拍与砸地冲击扩散的旋转古龙篆纹气环；</li>
 *   <li>Mode 2（{@code nf_vfx_lightning_arc.png}）：10-12fps 顿挫刷新的 3D 锯齿分叉紫金雷电弧（角间冠电、绕躯脊雷、翼骨电弧与陨坑雷柱）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallDragonVfxOverlay {
   public static final NightfallDragonVfxOverlay INSTANCE = new NightfallDragonVfxOverlay();

   static final int MAX_TRAIL_SLOTS = 36;
   static final int TRAIL_HISTORY = 24;
   static final int MAX_QI_RINGS = 32;
   static final int MAX_BOLTS = 96;
   static final int BOLT_NODES = 7;
   static final int BRANCH_NODES = 4;
   static final int MAX_HELIX_STRANDS = 32;
   static final int MAX_HELIX_PTS = 100;

   static final class InkTrailSlot {
      int key = Integer.MIN_VALUE;
      int lastTouchedTick = -9999;
      int head;
      int filled;
      float headWidth = 0.14F;
      float tailWidth = 0.015F;
      float goldBias = 0.7F;
      float speedFactor = 0.55F;
      float alpha = 0.85F;
      float seed01 = 0.25F;
      float driftX;
      float driftY;
      float driftZ;
      final double[] x = new double[TRAIL_HISTORY];
      final double[] y = new double[TRAIL_HISTORY];
      final double[] z = new double[TRAIL_HISTORY];

      void reset(int newKey, int nowTick) {
         this.key = newKey;
         this.lastTouchedTick = nowTick;
         this.head = 0;
         this.filled = 0;
         this.driftX = 0.0F;
         this.driftY = 0.0F;
         this.driftZ = 0.0F;
      }

      void advectHistory() {
         if (this.filled <= 0 || (this.driftX == 0.0F && this.driftY == 0.0F && this.driftZ == 0.0F)) {
            return;
         }
         int oldestIdx = (this.head - this.filled + TRAIL_HISTORY) % TRAIL_HISTORY;
         for (int i = 0; i < this.filled; i++) {
            int idx = (oldestIdx + i) % TRAIL_HISTORY;
            this.x[idx] += this.driftX;
            this.y[idx] += this.driftY;
            this.z[idx] += this.driftZ;
         }
      }

      void push(double wx, double wy, double wz, int nowTick) {
         if (this.filled > 0) {
            int prev = (this.head - 1 + TRAIL_HISTORY) % TRAIL_HISTORY;
            double dx = wx - this.x[prev];
            double dy = wy - this.y[prev];
            double dz = wz - this.z[prev];
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > 25.0D) {
               this.head = 0;
               this.filled = 0;
            } else if (d2 < 1.0E-5D) {
               this.lastTouchedTick = nowTick;
               return;
            }
         }
         this.x[this.head] = wx;
         this.y[this.head] = wy;
         this.z[this.head] = wz;
         this.head = (this.head + 1) % TRAIL_HISTORY;
         if (this.filled < TRAIL_HISTORY) {
            this.filled++;
         }
         this.lastTouchedTick = nowTick;
      }
   }

   static final class QiRingSlot {
      boolean active;
      double cx, cy, cz;
      float nx, ny, nz;
      float rStart, rEnd;
      float form01;
      float goldBias;
      float alpha;
      float seed01;
      int age;
      int maxAge;
   }

   static final class BoltSlot {
      boolean active;
      boolean hasBranch;
      int age;
      int maxAge;
      int rowIndex;
      float width;
      float goldBias;
      float alpha;
      float seed01;
      final double[] mx = new double[BOLT_NODES];
      final double[] my = new double[BOLT_NODES];
      final double[] mz = new double[BOLT_NODES];
      final double[] bx = new double[BRANCH_NODES];
      final double[] by = new double[BRANCH_NODES];
      final double[] bz = new double[BRANCH_NODES];
   }

   static final class HelixStrand {
      int count;
      float halfWidth;
      float goldBias;
      float speedFactor;
      float alpha;
      float seed01;
      final float[] rx = new float[MAX_HELIX_PTS];
      final float[] ry = new float[MAX_HELIX_PTS];
      final float[] rz = new float[MAX_HELIX_PTS];
   }

   final InkTrailSlot[] trails = new InkTrailSlot[MAX_TRAIL_SLOTS];
   final QiRingSlot[] rings = new QiRingSlot[MAX_QI_RINGS];
   final BoltSlot[] bolts = new BoltSlot[MAX_BOLTS];
   final HelixStrand[] helices = new HelixStrand[MAX_HELIX_STRANDS];

   private final NightfallInkVfxRenderer renderer = new NightfallInkVfxRenderer();

   int helixCount;
   private int submissionFrameSeq = Integer.MIN_VALUE;
   private int tickCounter;
   float dominantForm01 = 1.0F;
   boolean dominantSurge;
   private int rngState = 0x7A4D91E3;

   private final Vector3f tmpTang = new Vector3f();
   private final Vector3f tmpU = new Vector3f();
   private final Vector3f tmpV = new Vector3f();

   private NightfallDragonVfxOverlay() {
      for (int i = 0; i < MAX_TRAIL_SLOTS; i++) this.trails[i] = new InkTrailSlot();
      for (int i = 0; i < MAX_QI_RINGS; i++) this.rings[i] = new QiRingSlot();
      for (int i = 0; i < MAX_BOLTS; i++) this.bolts[i] = new BoltSlot();
      for (int i = 0; i < MAX_HELIX_STRANDS; i++) this.helices[i] = new HelixStrand();
   }

   public boolean hasActiveWork() {
      if (this.helixCount > 0) return true;
      for (QiRingSlot r : this.rings) { if (r.active) return true; }
      for (BoltSlot b : this.bolts) { if (b.active) return true; }
      for (InkTrailSlot t : this.trails) { if (t.key != Integer.MIN_VALUE && t.filled >= 2) return true; }
      return false;
   }

   public int activeRingCount() {
      int c = 0;
      for (QiRingSlot r : this.rings) { if (r.active) c++; }
      return c;
   }

   public int activeBoltCount() {
      int c = 0;
      for (BoltSlot b : this.bolts) { if (b.active) c++; }
      return c;
   }

   /** 清理全部龙气、气环、雷弧与尾迹槽位。 */
   public void clear() {
      this.helixCount = 0;
      this.submissionFrameSeq = Integer.MIN_VALUE;
      for (InkTrailSlot t : this.trails) { t.key = Integer.MIN_VALUE; t.filled = 0; }
      for (QiRingSlot r : this.rings) { r.active = false; }
      for (BoltSlot b : this.bolts) { b.active = false; }
      this.renderer.clear();
   }

   /** 每客户端 tick 推进气环扩散、雷电弧寿命与水墨尾迹超时回收。 */
   public void tick() {
      this.tickCounter++;
      for (QiRingSlot r : this.rings) { if (r.active && ++r.age >= r.maxAge) r.active = false; }
      for (BoltSlot b : this.bolts) { if (b.active && ++b.age >= b.maxAge) b.active = false; }
      for (InkTrailSlot t : this.trails) {
         if (t.key != Integer.MIN_VALUE) {
            if (this.tickCounter - t.lastTouchedTick > 10) { t.key = Integer.MIN_VALUE; t.filled = 0; }
            else { t.advectHistory(); }
         }
      }
   }

   /** 每帧开始提交新的螺旋龙气绸带前调用，避免跨帧残留。 */
   public void beginFrameSubmissions() {
      this.helixCount = 0;
   }

   /** 按渲染帧序号去重重置螺旋龙气提交缓冲，支持沙盒与常驻奇观同帧并发提交。 */
   public void beginFrameSubmissions(int frameSeq) {
      if (this.submissionFrameSeq != frameSeq) {
         this.submissionFrameSeq = frameSeq;
         this.helixCount = 0;
      }
   }

   // 每行依次为 {turns, phaseOff, radMul, width, gold, alpha, seed}
   private static final float[][] D1_HELIX_CFG = {
      {2.85F, 0.0F, 2.25F, 0.16F, 0.92F, 0.92F, 0.14F},
      {-2.25F, 2.094395F, 1.85F, 0.13F, 0.24F, 0.84F, 0.53F},
      {3.55F, 4.188790F, 2.85F, 0.095F, 0.84F, 0.78F, 0.81F}
   };
   private static final float[][] PRESENCE_HELIX_CFG = {
      {2.65F, 0.0F, 2.35F, 0.165F, 0.96F, 0.90F, 0.19F},
      {-2.20F, 3.1415927F, 1.92F, 0.118F, 0.78F, 0.80F, 0.67F}
   };

   /** 为一条活跃龙躯生成 3 股环绕盘旋的水墨魔焰龙气绸带（相机相对坐标）。 */
   public void submitDragonSpineHelices(
      DraconicSpineBuilder builder, DraconicSpineBuilder.RadiusProfile profile, float form01, boolean surge, float timeSec
   ) {
      submitHelixStrands(builder, profile, form01, formGoldScale(form01), surge, timeSec, 96, 1.0F,
         D1_HELIX_CFG, surge ? 0.10F : 0.05F, surge ? 1.24F : 1.0F, surge ? 0.95F : 0.48F, 0.03F);
   }

   /** 为常驻奇观游龙提交 2 股水墨龙气绸带，紫龙与熔金龙按 goldMask 独立分色。 */
   public void submitPresenceDragonHelices(
      DraconicSpineBuilder builder, DraconicSpineBuilder.RadiusProfile profile,
      float form01, float goldMask, boolean surge, float timeSec, float alphaScale
   ) {
      if (alphaScale <= 0.04F) return;
      submitHelixStrands(builder, profile, form01, Mth.clamp(goldMask, 0.0F, 1.0F) * formGoldScale(form01), surge, timeSec,
         72, alphaScale, PRESENCE_HELIX_CFG, 0.085F, surge ? 1.26F : 1.0F, surge ? 0.95F : 0.60F, 0.050F);
   }

   /** 提交一条自定义相机相对坐标水墨龙云丝带（复用 Mode 0 双通道绸带池）。 */
   public void submitCustomRibbonRel(
      float[] rx, float[] ry, float[] rz, int count,
      float halfWidth, float form01, float goldBias, float speedFactor, float alpha, float seed01
   ) {
      if (count < 2 || alpha <= 0.02F || this.helixCount >= MAX_HELIX_STRANDS) return;
      int n = Math.min(count, MAX_HELIX_PTS);
      HelixStrand strand = this.helices[this.helixCount++];
      strand.count = n;
      strand.halfWidth = Mth.clamp(halfWidth, 0.020F, 0.68F);
      strand.goldBias = Mth.clamp(goldBias, 0.0F, 1.0F) * formGoldScale(form01);
      strand.speedFactor = Mth.clamp(speedFactor, 0.0F, 1.0F);
      strand.alpha = Mth.clamp(alpha, 0.02F, 0.95F);
      strand.seed01 = seed01;
      System.arraycopy(rx, 0, strand.rx, 0, n);
      System.arraycopy(ry, 0, strand.ry, 0, n);
      System.arraycopy(rz, 0, strand.rz, 0, n);
   }

   private void submitHelixStrands(
      DraconicSpineBuilder builder, DraconicSpineBuilder.RadiusProfile profile,
      float form01, float goldMul, boolean surge, float timeSec, int minOutN, float alphaScale,
      float[][] cfg, float orbitPad, float widthBoost, float speedBoost, float minBaseR
   ) {
      int srcN = builder.frameCount();
      if (srcN < 3) return;
      int outN = Math.min(MAX_HELIX_PTS, Math.max(srcN, minOutN));
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      this.dominantSurge = surge;
      for (int s = 0; s < cfg.length && this.helixCount < MAX_HELIX_STRANDS; s++) {
         float[] row = cfg[s];
         HelixStrand strand = this.helices[this.helixCount++];
         strand.count = outN;
         strand.halfWidth = row[3] * widthBoost;
         strand.goldBias = row[4] * goldMul;
         strand.speedFactor = speedBoost;
         strand.alpha = Mth.clamp(row[5] * alphaScale, 0.04F, 0.95F);
         strand.seed01 = row[6];
         float spinSpeed = (s == 1 ? -2.35F : 2.95F) * (surge ? 1.35F : 1.0F);
         for (int i = 0; i < outN; i++) {
            float fIdx = (float)i / (float)(outN - 1) * (float)(srcN - 1);
            int i0 = Math.min(srcN - 2, (int)fIdx), i1 = i0 + 1;
            float frac = fIdx - i0;
            float u = Mth.lerp(frac, builder.uCoordAt(i0), builder.uCoordAt(i1));
            float baseR = Math.max(minBaseR, profile.radiusAt(u));
            float env = 0.55F + 0.62F * Mth.sin(Mth.clamp(u, 0.02F, 0.98F) * (float)Math.PI);
            float orbitR = baseR * row[2] * env + orbitPad;
            float ang = u * row[0] * 6.283185F - timeSec * spinSpeed + row[1];
            float c = Mth.cos(ang), sn = Mth.sin(ang);
            Vector3f p0 = builder.pointAt(i0), p1 = builder.pointAt(i1);
            Vector3f u0 = builder.normalAt(i0), u1 = builder.normalAt(i1);
            Vector3f r0 = builder.binormalAt(i0), r1 = builder.binormalAt(i1);
            float ux = Mth.lerp(frac, u0.x, u1.x), uy = Mth.lerp(frac, u0.y, u1.y), uz = Mth.lerp(frac, u0.z, u1.z);
            float rx = Mth.lerp(frac, r0.x, r1.x), ry = Mth.lerp(frac, r0.y, r1.y), rz = Mth.lerp(frac, r0.z, r1.z);
            strand.rx[i] = Mth.lerp(frac, p0.x, p1.x) + (rx * c + ux * sn) * orbitR;
            strand.ry[i] = Mth.lerp(frac, p0.y, p1.y) + (ry * c + uy * sn) * orbitR;
            strand.rz[i] = Mth.lerp(frac, p0.z, p1.z) + (rz * c + uz * sn) * orbitR;
         }
      }
   }

   /** 同步当前活跃常驻形态，确保一态电弧使用 0% 暖金色板。 */
   public void setPresenceDominantForm(float form01, boolean surge) {
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      this.dominantSurge = surge;
   }

   /** 供常驻奇观写入游龙角尖、尾尖等水墨长尾迹点。 */
   public void recordPresenceTrail(
      int key, double wx, double wy, double wz,
      float headWidth, float tailWidth, float form01, float goldBias, float speedFactor, float alpha, float seed01
   ) {
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      recordTrail(key, wx, wy, wz, headWidth, tailWidth, goldBias * formGoldScale(form01), speedFactor, alpha, seed01);
   }

   /** 每 tick 采集 D1 活体龙躯的眼尾/角尖/龙须/尾尖水墨长尾迹、周期古龙气环与 10-12fps 雷电弧。 */
   public void emitDragonSpineVfxTick(
      DraconicSpineBuilder builder,
      Vec3 anchorCamPos,
      float form01,
      boolean surge,
      int instanceKey
   ) {
      int n = builder.frameCount();
      if (n < 3 || anchorCamPos == null) {
         return;
      }
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      this.dominantSurge = surge;
      float goldScale = formGoldScale(form01);
      float spd = surge ? 0.95F : 0.46F;
      float wScale = surge ? 1.24F : 1.0F;

      if (builder.hasHeadAnchors()) {
         Vector3f le = builder.leftEyeRel();
         Vector3f re = builder.rightEyeRel();
         Vector3f lh = builder.leftHornTipRel();
         Vector3f rh = builder.rightHornTipRel();
         Vector3f lw = builder.leftWhiskerTipRel();
         Vector3f rw = builder.rightWhiskerTipRel();

         recordTrail(instanceKey * 32 + 1, anchorCamPos.x + le.x, anchorCamPos.y + le.y, anchorCamPos.z + le.z,
            0.042F * wScale, 0.008F, 0.96F * goldScale, spd, 0.88F, 0.11F);
         recordTrail(instanceKey * 32 + 2, anchorCamPos.x + re.x, anchorCamPos.y + re.y, anchorCamPos.z + re.z,
            0.042F * wScale, 0.008F, 0.96F * goldScale, spd, 0.88F, 0.27F);
         recordTrail(instanceKey * 32 + 3, anchorCamPos.x + lh.x, anchorCamPos.y + lh.y, anchorCamPos.z + lh.z,
            0.095F * wScale, 0.014F, 0.88F * goldScale, spd, 0.86F, 0.43F);
         recordTrail(instanceKey * 32 + 4, anchorCamPos.x + rh.x, anchorCamPos.y + rh.y, anchorCamPos.z + rh.z,
            0.095F * wScale, 0.014F, 0.88F * goldScale, spd, 0.86F, 0.59F);
         recordTrail(instanceKey * 32 + 5, anchorCamPos.x + lw.x, anchorCamPos.y + lw.y, anchorCamPos.z + lw.z,
            0.064F * wScale, 0.010F, 0.76F * goldScale, spd, 0.80F, 0.73F);
         recordTrail(instanceKey * 32 + 6, anchorCamPos.x + rw.x, anchorCamPos.y + rw.y, anchorCamPos.z + rw.z,
            0.064F * wScale, 0.010F, 0.76F * goldScale, spd, 0.80F, 0.89F);

         // 10fps 顿挫刷新角间冠冕电弧与角尖逸散放电
         if ((this.tickCounter % 2) == 0) {
            spawnLightningBolt(
               anchorCamPos.x + lh.x, anchorCamPos.y + lh.y, anchorCamPos.z + lh.z,
               anchorCamPos.x + rh.x, anchorCamPos.y + rh.y, anchorCamPos.z + rh.z,
               0.12F, 0.068F * wScale, 0.92F * goldScale, surge ? 0.96F : 0.86F, 3, true
            );
            Vector3f pickHorn = ((this.tickCounter & 2) == 0) ? lh : rh;
            Vector3f back = builder.tangentAt(0);
            Vector3f up = builder.normalAt(0);
            spawnLightningBolt(
               anchorCamPos.x + pickHorn.x, anchorCamPos.y + pickHorn.y, anchorCamPos.z + pickHorn.z,
               anchorCamPos.x + pickHorn.x + back.x * 0.95D + up.x * 0.55D + (nextFloat() - 0.5F) * 0.65D,
               anchorCamPos.y + pickHorn.y + back.y * 0.95D + up.y * 0.55D + (nextFloat() - 0.5F) * 0.45D,
               anchorCamPos.z + pickHorn.z + back.z * 0.95D + up.z * 0.55D + (nextFloat() - 0.5F) * 0.65D,
               0.22F, 0.062F * wScale, 0.60F * goldScale, 0.80F, 3, false
            );
         }
      }

      // 尾尖宽幅水墨彗星大尾迹
      Vector3f tailTip = builder.tailTipRel();
      recordTrail(instanceKey * 32 + 7, anchorCamPos.x + tailTip.x, anchorCamPos.y + tailTip.y, anchorCamPos.z + tailTip.z,
         0.24F * wScale, 0.024F, 0.72F * goldScale, spd, 0.92F, 0.37F);

      // 复用暗曜鳞片碎屑与深渊爪痕空间裂口至龙躯，并为立体前爪补充轻盈腕尾流丝与爪间雷弧
      NightfallWingStormVfx.INSTANCE.emitDragonSpineStormTick(builder, anchorCamPos, form01, surge);
      int clawCnt = builder.clawCount();
      if (clawCnt >= 2) {
         Vector3f cL = builder.clawRel(0);
         Vector3f cR = builder.clawRel(1);
         Vector3f tFore = builder.tangentAt(Math.min(n - 2, Math.max(1, n / 5)));
         float clawDrift = surge ? 0.095F : 0.060F;
         recordTrailWithDrift(instanceKey * 32 + 8, anchorCamPos.x + cL.x, anchorCamPos.y + cL.y, anchorCamPos.z + cL.z,
            0.056F * wScale, 0.008F, 0.88F * goldScale, spd, 0.84F, 0.22F,
            tFore.x * clawDrift, tFore.y * clawDrift - 0.02F, tFore.z * clawDrift);
         recordTrailWithDrift(instanceKey * 32 + 9, anchorCamPos.x + cR.x, anchorCamPos.y + cR.y, anchorCamPos.z + cR.z,
            0.056F * wScale, 0.008F, 0.88F * goldScale, spd, 0.84F, 0.68F,
            tFore.x * clawDrift, tFore.y * clawDrift - 0.02F, tFore.z * clawDrift);

         if ((this.tickCounter % 2) == 0) {
            int pickC = (this.tickCounter / 2) % clawCnt;
            Vector3f cp = builder.clawRel(pickC);
            int segNear = pickC < 2 ? Math.min(n - 2, Math.max(1, n / 5)) : Math.min(n - 2, Math.max(2, (n * 3) / 5));
            Vector3f spinePt = builder.pointAt(segNear);
            spawnLightningBolt(
               anchorCamPos.x + cp.x, anchorCamPos.y + cp.y, anchorCamPos.z + cp.z,
               anchorCamPos.x + spinePt.x, anchorCamPos.y + spinePt.y, anchorCamPos.z + spinePt.z,
               0.18F, 0.066F * wScale, 0.90F * goldScale, surge ? 0.94F : 0.82F, 3, true
            );
            if (surge) {
               spawnLightningBolt(
                  anchorCamPos.x + cL.x, anchorCamPos.y + cL.y, anchorCamPos.z + cL.z,
                  anchorCamPos.x + cR.x, anchorCamPos.y + cR.y, anchorCamPos.z + cR.z,
                  0.22F, 0.072F * wScale, 0.48F * goldScale, 0.88F, 3, false
               );
            }
         }
      }

      // 沿游动龙躯周期脉冲古龙破空气环
      int ringInterval = surge ? 7 : 12;
      if ((this.tickCounter % ringInterval) == 0) {
         int seg = ((this.tickCounter / ringInterval) & 1) == 0 ? Math.min(4, n - 1) : Math.min(13, n - 1);
         Vector3f p = builder.pointAt(seg);
         Vector3f t = builder.tangentAt(seg);
         spawnQiRing(
            new Vec3(anchorCamPos.x + p.x, anchorCamPos.y + p.y, anchorCamPos.z + p.z),
            t,
            0.46F, surge ? 3.25F : 2.45F,
            form01, surge ? 20 : 24, surge ? 0.92F : 0.80F, 0.85F * goldScale
         );
      }

      // 沿龙躯蜿蜒跳跃与绕体放电的 3D 分叉雷暴弧（每 2 tick 刷新）
      if ((this.tickCounter % 2) == 0) {
         int boltsToSpawn = surge ? 7 : 4;
         for (int k = 0; k < boltsToSpawn; k++) {
            int i0 = Math.min(n - 5, 1 + (int)(nextFloat() * Math.max(1, n - 6)));
            int span = 3 + (int)(nextFloat() * 6.0F);
            int i1 = Math.min(n - 1, i0 + span);
            Vector3f p0 = builder.pointAt(i0);
            Vector3f n0 = builder.normalAt(i0);
            Vector3f b0 = builder.binormalAt(i0);
            Vector3f p1 = builder.pointAt(i1);
            Vector3f n1 = builder.normalAt(i1);
            Vector3f b1 = builder.binormalAt(i1);

            float ang0 = nextFloat() * 6.283185F;
            float ang1 = ang0 + (nextFloat() - 0.5F) * 2.4F;
            float rad0 = 0.28F + nextFloat() * 0.42F;
            float rad1 = 0.24F + nextFloat() * 0.45F;
            double sx = anchorCamPos.x + p0.x + (b0.x * Mth.cos(ang0) + n0.x * Mth.sin(ang0)) * rad0;
            double sy = anchorCamPos.y + p0.y + (b0.y * Mth.cos(ang0) + n0.y * Mth.sin(ang0)) * rad0;
            double sz = anchorCamPos.z + p0.z + (b0.z * Mth.cos(ang0) + n0.z * Mth.sin(ang0)) * rad0;
            double ex = anchorCamPos.x + p1.x + (b1.x * Mth.cos(ang1) + n1.x * Mth.sin(ang1)) * rad1;
            double ey = anchorCamPos.y + p1.y + (b1.y * Mth.cos(ang1) + n1.y * Mth.sin(ang1)) * rad1;
            double ez = anchorCamPos.z + p1.z + (b1.z * Mth.cos(ang1) + n1.z * Mth.sin(ang1)) * rad1;

            float gold = (k % 2 == 0 ? 0.94F : 0.34F) * goldScale;
            spawnLightningBolt(
               sx, sy, sz, ex, ey, ez,
               0.34F + nextFloat() * 0.22F,
               (0.068F + nextFloat() * 0.036F) * wScale,
               gold, surge ? 0.96F : 0.84F, 3, (k & 1) == 0
            );
         }
      }
   }

   /** 每 tick 采集 D1 三段龙翼的顺风冲刷水墨流光带、翼骨紫金雷暴与四层风暴特效（弯月风弧/空间裂口/暗曜火屑）。 */
   public void emitDragonWingVfxTick(
      DraconicWingMesh wingMesh,
      Vec3 anchorCamPos,
      float sideSign,
      float flapDownImpulse01,
      float form01,
      boolean surge,
      int instanceKey
   ) {
      if (anchorCamPos == null) {
         return;
      }
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      this.dominantSurge = surge;
      float goldScale = formGoldScale(form01);
      float spd = surge ? 0.96F : 0.50F;
      float wScale = (surge ? 1.38F : 1.04F) * (0.88F + 0.36F * flapDownImpulse01);
      int baseKey = instanceKey * 32 + (sideSign < 0.0F ? 10 : 18);

      Vector3f shoulder = wingMesh.shoulderRel();
      Vector3f wrist = wingMesh.wristRel();
      Vector3f elbow = wingMesh.elbowRel();
      Vector3f flank = wingMesh.flankRel();
      Vector3f tip0 = wingMesh.fingerTipRel(0);
      Vector3f tip1 = wingMesh.fingerTipRel(1);
      Vector3f tip2 = wingMesh.fingerTipRel(2);

      // 计算翼展外甩与翼背后下方下洗风漂移向量，使原地展翼时墨带也顺风向后下方翻卷拉长而不原地堆结
      this.tmpU.set(tip0).sub(shoulder);
      float outL = this.tmpU.length();
      if (outL > 1.0E-4F) {
         this.tmpU.mul(1.0F / outL);
      } else {
         this.tmpU.set(sideSign, 0.1F, -0.1F);
      }
      this.tmpV.set(flank).sub(wrist);
      float dnL = this.tmpV.length();
      if (dnL > 1.0E-4F) {
         this.tmpV.mul(1.0F / dnL);
      } else {
         this.tmpV.set(0.0F, -1.0F, 0.0F);
      }
      this.tmpTang.set(this.tmpU).cross(this.tmpV).mul(-sideSign);
      float bkL = this.tmpTang.length();
      if (bkL > 1.0E-4F) {
         this.tmpTang.mul(1.0F / bkL);
      } else {
         this.tmpTang.set(0.0F, 0.0F, 1.0F);
      }

      float windPow = (surge ? 0.155F : 0.105F) * (0.78F + 0.45F * flapDownImpulse01);
      float driftX = this.tmpU.x * (windPow * 0.65F) + this.tmpTang.x * (windPow * 0.92F);
      float driftY = -windPow * (0.58F + 0.35F * flapDownImpulse01);
      float driftZ = this.tmpU.z * (windPow * 0.65F) + this.tmpTang.z * (windPow * 0.92F);

      recordTrailWithDrift(baseKey, anchorCamPos.x + wrist.x, anchorCamPos.y + wrist.y, anchorCamPos.z + wrist.z,
         0.18F * wScale, 0.025F, 0.84F * goldScale, spd, 0.88F, 0.19F, driftX * 0.85F, driftY * 0.85F, driftZ * 0.85F);
      recordTrailWithDrift(baseKey + 1, anchorCamPos.x + tip0.x, anchorCamPos.y + tip0.y, anchorCamPos.z + tip0.z,
         0.24F * wScale, 0.024F, 0.94F * goldScale, spd, 0.94F, 0.41F, driftX * 1.15F, driftY * 1.08F, driftZ * 1.15F);
      recordTrailWithDrift(baseKey + 2, anchorCamPos.x + tip1.x, anchorCamPos.y + tip1.y, anchorCamPos.z + tip1.z,
         0.18F * wScale, 0.020F, 0.48F * goldScale, spd, 0.86F, 0.67F, driftX * 1.05F, driftY * 1.02F, driftZ * 1.05F);
      recordTrailWithDrift(baseKey + 3, anchorCamPos.x + tip2.x, anchorCamPos.y + tip2.y, anchorCamPos.z + tip2.z,
         0.14F * wScale, 0.016F, 0.32F * goldScale, spd, 0.78F, 0.85F, driftX * 0.95F, driftY * 0.98F, driftZ * 0.95F);

      // 对称驱动弯月裂空墨风弧、深渊空间撕裂爪痕与暗曜火屑风暴（取代旧左翼单侧圆环）
      NightfallWingStormVfx.INSTANCE.emitDragonWingStormTick(wingMesh, anchorCamPos, sideSign, flapDownImpulse01, form01, surge);

      if ((this.tickCounter % 2) == 0) {
         // 肘 -> 腕 -> 主指尖高频电弧
         spawnLightningBolt(
            anchorCamPos.x + elbow.x, anchorCamPos.y + elbow.y, anchorCamPos.z + elbow.z,
            anchorCamPos.x + tip0.x, anchorCamPos.y + tip0.y, anchorCamPos.z + tip0.z,
            0.26F, 0.105F * wScale, 0.86F * goldScale, surge ? 0.96F : 0.86F, 3, true
         );
         // 跨翼指闪电跳跃
         int fA = (this.tickCounter / 2) % 3;
         int fB = Math.min(4, fA + 2);
         Vector3f pA = wingMesh.fingerTipRel(fA);
         Vector3f pB = wingMesh.fingerTipRel(fB);
         spawnLightningBolt(
            anchorCamPos.x + pA.x, anchorCamPos.y + pA.y, anchorCamPos.z + pA.z,
            anchorCamPos.x + pB.x, anchorCamPos.y + pB.y, anchorCamPos.z + pB.z,
            0.30F, 0.095F * wScale, 0.44F * goldScale, surge ? 0.94F : 0.78F, 3, surge
         );
         // 爆发态追加外泄狂雷，将双翼与外围弯月风弧/空间裂口连成雷暴网
         if (surge) {
            float reach = 1.15F + nextFloat() * 0.85F;
            spawnLightningBolt(
               anchorCamPos.x + tip0.x, anchorCamPos.y + tip0.y, anchorCamPos.z + tip0.z,
               anchorCamPos.x + tip0.x + this.tmpU.x * reach + (nextFloat() - 0.5F) * 0.55D,
               anchorCamPos.y + tip0.y - 0.45D + (nextFloat() - 0.5F) * 0.70D,
               anchorCamPos.z + tip0.z + this.tmpTang.z * (reach * 0.6F) + (nextFloat() - 0.5F) * 0.55D,
               0.36F, 0.105F * wScale, (0.35F + 0.62F * nextFloat()) * goldScale, 0.94F, 3, true
            );
         }
      }
   }

   /** D3 砸地瞬态爆发：防穿模分层古龙封印阵 + 斜升弯月水墨浪弧 + 坑心深渊空间裂口 + 抛物线暗曜碎屑 + 冲天雷柱。 */
   public void emitCraterBurstVfx(Vec3 center, float radius, float form01) {
      if (center == null || radius <= 0.4F) {
         return;
      }
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      NightfallWingStormVfx storm = NightfallWingStormVfx.INSTANCE;
      storm.setDominantContext(form01, true);
      float goldScale = formGoldScale(form01);
      float r = Mth.clamp(radius, 1.5F, 22.0F);

      // 1. 分层古龙封印阵：内环收束于下陷坑心内部且保留透视露坑底，外冠抬升并压低不透明度避免糊成一片
      spawnQiRing(center.add(0.0D, 0.48D, 0.0D), new Vector3f(0.0F, 1.0F, 0.0F),
         r * 0.16F, r * 0.66F, form01, 22, 0.74F, 0.90F * goldScale);
      spawnQiRing(center.add(0.0D, 1.68D, 0.0D), new Vector3f(0.0F, 1.0F, 0.0F),
         r * 0.42F, r * 1.12F, form01, 14, 0.46F, 0.45F * goldScale);

      // 2. 6~7 瓣沿坑唇斜向上 42° 外掀的手绘弯月裂空墨风弧，让开坑心视线并形成张扬外冠
      int gustCount = Mth.clamp((int)(r * 0.82F), 6, 7);
      for (int i = 0; i < gustCount; i++) {
         float ang = (float)(i * (6.2831853D / gustCount) + nextFloat() * 0.22D);
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         double gx = center.x + ca * (r * 0.66D);
         double gy = center.y + 1.18D + nextFloat() * 0.34D;
         double gz = center.z + sa * (r * 0.66D);

         // outAxis 向外上斜掀约 42°，sweepAxis 沿坑唇切向展开，避免水平横切翻块或遮挡坑心
         this.tmpU.set(ca * 0.74F, 0.67F, sa * 0.74F).normalize();
         this.tmpV.set(-sa, 0.0F, ca).normalize();
         float spd = 0.17F + r * 0.017F + nextFloat() * 0.06F;
         storm.spawnCrescentGust(
            gx, gy, gz,
            this.tmpU.x * spd, this.tmpU.y * (spd * 0.65F), this.tmpU.z * spd,
            this.tmpU, this.tmpV,
            r * 0.26F, r * (0.56F + nextFloat() * 0.16F),
            ((i & 1) == 0 ? 0.94F : 0.48F) * goldScale,
            0.84F,
            14 + (i % 5)
         );
      }

      // 3. 3~4 道自坑心纵斜撕向高空的深渊空间黑洞裂口（立于烟冠与气环之上，形成强黑芯对比）
      int riftCount = r >= 5.5F ? 4 : 3;
      for (int i = 0; i < riftCount; i++) {
         float ang = (float)(i * (6.2831853D / riftCount) + nextFloat() * 0.55D);
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         double rx = center.x + ca * (r * (0.20D + 0.20D * nextFloat()));
         double ry = center.y + 2.25D + nextFloat() * 1.15D;
         double rz = center.z + sa * (r * (0.20D + 0.20D * nextFloat()));
         this.tmpTang.set(ca * 0.28F, 0.96F, sa * 0.28F).normalize();
         float hw = Mth.clamp(0.88F + r * 0.08F, 0.92F, 1.55F);
         float hh = Mth.clamp(1.65F + r * 0.16F, 1.75F, 2.95F);
         storm.spawnVoidRift(
            rx, ry, rz,
            ca * 0.016F, 0.028F, sa * 0.016F,
            this.tmpTang, hw, hh, (i + (int)(nextFloat() * 2.0F)) & 3, (i & 1) == 1,
            (0.78F + 0.22F * nextFloat()) * goldScale,
            0.98F,
            20 + (int)(nextFloat() * 8.0F)
         );
      }

      // 4. 44~80 枚高抛抛物线翻滚暗曜焦岩碎瓣风暴
      int shardCount = Mth.clamp((int)(r * 8.5F), 42, 80);
      for (int i = 0; i < shardCount; i++) {
         float ang = (float)(i * 2.3999632D + nextFloat() * 0.25D);
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         float rOff = r * (0.12F + 0.74F * nextFloat());
         double sx = center.x + ca * rOff;
         double sy = center.y + 0.55D + nextFloat() * 0.65D;
         double sz = center.z + sa * rOff;
         float outSpd = 0.14F + nextFloat() * (0.18F + r * 0.014F);
         float upSpd = 0.28F + nextFloat() * 0.34F;
         boolean heroSlab = i < 10;
         float szScale = heroSlab ? (0.32F + nextFloat() * 0.20F) : (0.14F + nextFloat() * 0.16F);
         storm.spawnObsidianShard(
            sx, sy, sz,
            ca * outSpd, upSpd, sa * outSpd,
            0.022F, szScale,
            heroSlab ? (nextFloat() > 0.45F ? 2 : 0) : (int)(nextFloat() * 3.999F),
            (0.68F + 0.32F * nextFloat()) * goldScale,
            0.96F,
            24 + (int)(nextFloat() * 20.0F)
         );
      }

      // 5. 9~13 条由坑心与裂口外缘向高空射出的细窄 3D 分叉深渊雷电柱
      int bolts = Mth.clamp((int)(r * 1.8F), 9, 13);
      for (int i = 0; i < bolts; i++) {
         float ang = (float)(i * (6.2831853D / bolts) + nextFloat() * 0.35D);
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         double sx = center.x + ca * (r * (0.18D + 0.20D * nextFloat()));
         double sy = center.y + 0.45D;
         double sz = center.z + sa * (r * (0.18D + 0.20D * nextFloat()));
         float reachR = r * (0.62F + 0.66F * nextFloat());
         float height = 2.6F + r * (0.48F + 0.36F * nextFloat());
         spawnLightningBolt(
            sx, sy, sz,
            center.x + ca * reachR, center.y + height, center.z + sa * reachR,
            0.55F + r * 0.08F, 0.11F + nextFloat() * 0.055F,
            ((i & 1) == 0 ? 0.92F : 0.38F) * goldScale, 0.96F, 5 + (i % 4), true
         );
      }
   }

   /** D3 方向性翻块浪墙（海啸）专属前锋爆发：前掀弯月墨风巨浪 + 犁沟空间裂口 + 飞岩碎屑 + 前跃雷弧。 */
   public void emitStripBurstVfx(Vec3 origin, float fx, float fz, float length, float halfWidth, float form01) {
      if (origin == null || length <= 0.5F) {
         return;
      }
      this.dominantForm01 = Mth.clamp(form01, 0.0F, 1.0F);
      NightfallWingStormVfx storm = NightfallWingStormVfx.INSTANCE;
      storm.setDominantContext(form01, true);
      float goldScale = formGoldScale(form01);
      float rx = -fz;
      float rz = fx;

      // 4 瓣沿前进方向错位前掀的弯月水墨浪弧
      for (int i = 0; i < 4; i++) {
         float along = length * (0.16F + 0.20F * i);
         float side = ((i & 1) == 0 ? -1.0F : 1.0F) * halfWidth * 0.32F;
         double gx = origin.x + fx * along + rx * side;
         double gy = origin.y + 1.15D + nextFloat() * 0.45D;
         double gz = origin.z + fz * along + rz * side;
         this.tmpU.set(fx * 0.84F, 0.54F, fz * 0.84F).normalize();
         this.tmpV.set(rx, 0.0F, rz).normalize();
         storm.spawnCrescentGust(
            gx, gy, gz,
            fx * 0.28F, 0.08F, fz * 0.28F,
            this.tmpU, this.tmpV,
            halfWidth * 0.48F, halfWidth * 1.12F,
            ((i & 1) == 0 ? 0.92F : 0.52F) * goldScale,
            0.90F,
            16 + i * 2
         );
      }

      // 2 道沿犁沟中线纵裂的深渊空间裂口
      for (int i = 0; i < 2; i++) {
         float along = length * (0.28F + 0.34F * i);
         double rpx = origin.x + fx * along + rx * ((nextFloat() - 0.5F) * halfWidth * 0.4F);
         double rpy = origin.y + 1.45D + nextFloat() * 0.55D;
         double rpz = origin.z + fz * along + rz * ((nextFloat() - 0.5F) * halfWidth * 0.4F);
         this.tmpTang.set(fx * 0.35F, 0.92F, fz * 0.35F).normalize();
         storm.spawnVoidRift(
            rpx, rpy, rpz,
            fx * 0.04F, 0.02F, fz * 0.04F,
            this.tmpTang, 0.95F, 1.75F, i == 0 ? 1 : 3, i == 1,
            0.84F * goldScale, 0.94F, 20 + i * 4
         );
      }

      // 48 枚沿浪墙向前上方抛射的黑曜焦岩碎瓣
      for (int i = 0; i < 48; i++) {
         float along = length * (0.08F + 0.78F * nextFloat());
         float side = (nextFloat() - 0.5F) * 2.0F * halfWidth * 0.85F;
         double sx = origin.x + fx * along + rx * side;
         double sy = origin.y + 0.70D + nextFloat() * 0.75D;
         double sz = origin.z + fz * along + rz * side;
         float fwdSpd = 0.22F + nextFloat() * 0.26F;
         float sideSpd = (side >= 0.0F ? 1.0F : -1.0F) * (0.06F + nextFloat() * 0.14F);
         float upSpd = 0.26F + nextFloat() * 0.36F;
         storm.spawnObsidianShard(
            sx, sy, sz,
            fx * fwdSpd + rx * sideSpd, upSpd, fz * fwdSpd + rz * sideSpd,
            0.022F, (i < 10 ? 0.34F : 0.16F) + nextFloat() * 0.16F,
            (int)(nextFloat() * 3.999F),
            (0.66F + 0.34F * nextFloat()) * goldScale,
            0.95F, 22 + (int)(nextFloat() * 18.0F)
         );
      }

      // 7 条沿浪墙前跃劈裂的紫金雷弧
      for (int i = 0; i < 7; i++) {
         float a0 = length * (0.08F + 0.12F * i);
         float a1 = a0 + 3.2F + nextFloat() * 2.8F;
         float s0 = (nextFloat() - 0.5F) * halfWidth;
         float s1 = (nextFloat() - 0.5F) * halfWidth * 1.4F;
         spawnLightningBolt(
            origin.x + fx * a0 + rx * s0, origin.y + 0.45D, origin.z + fz * a0 + rz * s0,
            origin.x + fx * a1 + rx * s1, origin.y + 2.2D + nextFloat() * 2.4D, origin.z + fz * a1 + rz * s1,
            0.62F, 0.15F, ((i & 1) == 0 ? 0.92F : 0.40F) * goldScale, 0.96F, 6, true
         );
      }
   }

   /** D3 熔岩陨坑余温期：每数 tick 从焦岩裂隙中蹿出贴地深渊电弧。 */
   public void emitCraterAmbientVfx(Vec3 center, float radius, float heat01, float form01) {
      if (center == null || heat01 <= 0.18F || (this.tickCounter % 5) != 0) {
         return;
      }
      float goldScale = formGoldScale(form01);
      float ang = nextFloat() * 6.283185F;
      float r0 = radius * (0.15F + 0.45F * nextFloat());
      float r1 = radius * (0.35F + 0.50F * nextFloat());
      float ang2 = ang + (nextFloat() - 0.5F) * 1.4F;
      spawnLightningBolt(
         center.x + Mth.cos(ang) * r0, center.y + 0.16D, center.z + Mth.sin(ang) * r0,
         center.x + Mth.cos(ang2) * r1, center.y + 0.45D + nextFloat() * 1.35D, center.z + Mth.sin(ang2) * r1,
         0.34F, 0.11F, 0.68F * goldScale, heat01 * 0.86F, 4, true
      );
   }

   /** 向气环池登记一道自定义法向与扩张半径的古龙篆纹气环。 */
   public void spawnQiRing(
      Vec3 center, Vector3f axisNormal,
      float rStart, float rEnd, float form01,
      int maxAge, float alpha, float goldBias
   ) {
      QiRingSlot target = null;
      int oldestAge = -1;
      for (QiRingSlot r : this.rings) {
         if (!r.active) {
            target = r;
            break;
         }
         if (r.age > oldestAge) {
            oldestAge = r.age;
            target = r;
         }
      }
      if (target == null) {
         return;
      }
      target.active = true;
      target.cx = center.x;
      target.cy = center.y;
      target.cz = center.z;
      float len = axisNormal != null ? axisNormal.length() : 0.0F;
      if (len > 1.0E-5F) {
         target.nx = axisNormal.x / len;
         target.ny = axisNormal.y / len;
         target.nz = axisNormal.z / len;
      } else {
         target.nx = 0.0F;
         target.ny = 1.0F;
         target.nz = 0.0F;
      }
      target.rStart = Math.max(0.15F, rStart);
      target.rEnd = Math.max(target.rStart + 0.2F, rEnd);
      target.form01 = Mth.clamp(form01, 0.0F, 1.0F);
      target.goldBias = Mth.clamp(goldBias, 0.0F, 1.0F);
      target.alpha = Mth.clamp(alpha, 0.08F, 1.0F);
      target.seed01 = nextFloat();
      target.age = 0;
      target.maxAge = Mth.clamp(maxAge, 8, 48);
   }

   /** 生成一条由 7 个 3D 曲折节点及可选分叉枝构成的紫金雷电弧。 */
   public void spawnLightningBolt(
      double sx, double sy, double sz,
      double ex, double ey, double ez,
      float jitterAmp, float halfWidth,
      float goldBias, float alpha, int maxAge, boolean withBranch
   ) {
      BoltSlot target = null;
      int oldest = -1;
      for (BoltSlot b : this.bolts) {
         if (!b.active) {
            target = b;
            break;
         }
         if (b.age > oldest) {
            oldest = b.age;
            target = b;
         }
      }
      if (target == null) {
         return;
      }
      double dx = ex - sx, dy = ey - sy, dz = ez - sz;
      double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (len < 0.08D) {
         return;
      }
      this.tmpTang.set((float)(dx / len), (float)(dy / len), (float)(dz / len));
      NightfallInkVfxRenderer.buildOrthoBasis(this.tmpTang, this.tmpU, this.tmpV);

      target.active = true;
      target.age = 0;
      target.maxAge = Mth.clamp(maxAge, 2, 12);
      target.rowIndex = (int)(nextFloat() * 3.999F);
      target.width = Mth.clamp(halfWidth, 0.03F, 0.42F);
      target.goldBias = Mth.clamp(goldBias, 0.0F, 1.0F);
      target.alpha = Mth.clamp(alpha, 0.10F, 1.0F);
      target.seed01 = nextFloat();

      for (int i = 0; i < BOLT_NODES; i++) {
         float t = (float)i / (float)(BOLT_NODES - 1);
         float env = Mth.sin(t * (float)Math.PI);
         float jU = (nextFloat() - 0.5F) * 2.0F * jitterAmp * env;
         float jV = (nextFloat() - 0.5F) * 2.0F * jitterAmp * env;
         target.mx[i] = sx + dx * t + this.tmpU.x * jU + this.tmpV.x * jV;
         target.my[i] = sy + dy * t + this.tmpU.y * jU + this.tmpV.y * jV;
         target.mz[i] = sz + dz * t + this.tmpU.z * jU + this.tmpV.z * jV;
      }

      target.hasBranch = withBranch;
      if (withBranch) {
         int fork = 2 + (int)(nextFloat() * 2.99F);
         double fx = target.mx[fork], fy = target.my[fork], fz = target.mz[fork];
         float bLen = (float)(len * (0.36D + 0.24D * nextFloat()));
         float sU = (nextFloat() < 0.5F ? -1.0F : 1.0F) * (0.55F + 0.45F * nextFloat());
         float sV = (nextFloat() - 0.5F) * 1.1F;
         double bdx = (this.tmpTang.x * 0.55F + this.tmpU.x * sU + this.tmpV.x * sV) * bLen;
         double bdy = (this.tmpTang.y * 0.55F + this.tmpU.y * sU + this.tmpV.y * sV) * bLen;
         double bdz = (this.tmpTang.z * 0.55F + this.tmpU.z * sU + this.tmpV.z * sV) * bLen;
         for (int i = 0; i < BRANCH_NODES; i++) {
            float t = (float)i / (float)(BRANCH_NODES - 1);
            float env = Mth.sin(t * (float)Math.PI);
            float jU = (nextFloat() - 0.5F) * jitterAmp * 1.1F * env;
            float jV = (nextFloat() - 0.5F) * jitterAmp * 1.1F * env;
            target.bx[i] = fx + bdx * t + this.tmpU.x * jU + this.tmpV.x * jV;
            target.by[i] = fy + bdy * t + this.tmpU.y * jU + this.tmpV.y * jV;
            target.bz[i] = fz + bdz * t + this.tmpU.z * jU + this.tmpV.z * jV;
         }
      }
   }

   /** Stage 2a Body 预乘通道：绘制水墨龙气丝带黑芯（Mode 0）与古龙破环墨环（Mode 1）。 */
   public boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.renderer.renderBody(this, frame, ctx);
   }

   /** Stage 2a HDR 加法通道：绘制水墨魔焰紫金燃锋（Mode 0）、古龙旋转篆纹（Mode 1）与 3D 紫金雷电弧（Mode 2）。 */
   public boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.renderer.renderHdr(this, frame, ctx);
   }

   private void recordTrail(
      int key, double wx, double wy, double wz,
      float headWidth, float tailWidth, float goldBias, float speedFactor, float alpha, float seed01
   ) {
      recordTrailWithDrift(key, wx, wy, wz, headWidth, tailWidth, goldBias, speedFactor, alpha, seed01, 0.0F, 0.0F, 0.0F);
   }

   private void recordTrailWithDrift(
      int key, double wx, double wy, double wz,
      float headWidth, float tailWidth, float goldBias, float speedFactor, float alpha, float seed01,
      float driftX, float driftY, float driftZ
   ) {
      InkTrailSlot found = null;
      InkTrailSlot free = null;
      InkTrailSlot oldest = this.trails[0];
      for (InkTrailSlot s : this.trails) {
         if (s.key == key) {
            found = s;
            break;
         }
         if (s.key == Integer.MIN_VALUE && free == null) {
            free = s;
         }
         if (s.lastTouchedTick < oldest.lastTouchedTick) {
            oldest = s;
         }
      }
      if (found == null) {
         found = (free != null) ? free : oldest;
         found.reset(key, this.tickCounter);
      }
      found.headWidth = headWidth;
      found.tailWidth = tailWidth;
      found.goldBias = Mth.clamp(goldBias, 0.0F, 1.0F);
      found.speedFactor = Mth.clamp(speedFactor, 0.0F, 1.0F);
      found.alpha = Mth.clamp(alpha, 0.05F, 1.0F);
      found.seed01 = seed01;
      found.driftX = driftX;
      found.driftY = driftY;
      found.driftZ = driftZ;
      found.push(wx, wy, wz, this.tickCounter);
   }

   private static float formGoldScale(float form01) {
      if (form01 < 0.28F) {
         return 0.0F;
      }
      if (form01 < 0.72F) {
         return 1.0F;
      }
      return 0.84F;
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
