package qwq.qingyi.annihilationblade.client.annihilation_blade.render.presence;

import net.minecraft.client.Minecraft;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * 湮灭之刃「多层空间破裂」四通道动态 VBO 底层构网原语与生命周期基类。
 * <p>
 * 按硬件 24-bit D24 深度自遮挡与物理双面折射分层管理 4 个零 GC 动态 VBO：
 * <ol>
 *   <li>{@code orbitCavityVbo}：中心裂口三维深黑凹谷腔 + 三层变宽厚晶断裂轨道（写 D24，实体遮挡骨架）；</li>
 *   <li>{@code shardVbo}：8 片非凸厚晶主碎镜（含 2 片双生微裂错位镜）+ 16 枚立体菱锥小碎晶（支持物理双面分离：{@code GL_FRONT} 内壁 TIR → {@code GL_BACK} 外壁折射与写入 D24）；</li>
 *   <li>{@code shearPaneVbo}：裂口后方 3 片不完整透明空间折射薄片（Body 仅出极细断裂棱边，Warp 施加干净刚性块状现实错位）；</li>
 *   <li>{@code riftLipVbo}：裂口前后错位翻卷破壁折面、3 条不等长分叉裂痕与拔/纳刀瞬态切痕/波纹/合缝光（读 D24 双面可见，同步进 Warp）。</li>
 * </ol>
 */
abstract class TerminusPresencePrimitives {
   // 顶点 partType 整数编码（通过 UV1.x 低 4 位 0..15 无损传入）
   public static final int PART_RIFT_CAVITY = 0;
   public static final int PART_RIFT_LIP = 1;
   public static final int PART_SHARD_FACE = 2;
   public static final int PART_SHARD_WALL = 3;
   public static final int PART_ORBIT_ARC = 4;
   public static final int PART_MICRO_SHARD = 5;
   public static final int PART_SHEAR_PANE = 6;
   public static final int PART_UNSHEATHE_RIPPLE = 7;
   public static final int PART_SLASH_OR_SEAL = 8;
   public static final int PART_SHARD_TRAIL = 9;

   // 弧段宽度剖面模式
   protected static final int ARC_PROFILE_TAPERED = 0;   // 两端削尖
   protected static final int ARC_PROFILE_HERO_WIDE = 1; // 锋尖起笔 → 展宽至视觉标志宽晶体弧 → 45° 锐切断口
   protected static final int ARC_PROFILE_TAIL_CUT = 2;  // 锐切断口起笔 → 平滑收尖

   @Nullable private ByteBufferBuilder orbitCavityMem;
   @Nullable private ByteBufferBuilder shardMem;
   @Nullable private ByteBufferBuilder shearPaneMem;
   @Nullable private ByteBufferBuilder riftLipMem;
   @Nullable private ByteBufferBuilder trailMem;

   @Nullable protected BufferBuilder orbitCavityBuf;
   @Nullable protected BufferBuilder shardBuf;
   @Nullable protected BufferBuilder shearPaneBuf;
   @Nullable protected BufferBuilder riftLipBuf;
   @Nullable protected BufferBuilder trailBuf;

   @Nullable private EngineVertexBuffer orbitCavityVbo;
   @Nullable private EngineVertexBuffer shardVbo;
   @Nullable private EngineVertexBuffer shearPaneVbo;
   @Nullable private EngineVertexBuffer riftLipVbo;
   @Nullable private EngineVertexBuffer trailVbo;

   protected boolean hasOrbitCavity;
   protected boolean hasShards;
   protected boolean hasShearPanes;
   protected boolean hasRiftLip;
   protected boolean hasTrails;
   protected boolean building;

   // 零 GC 复用临时矩阵与向量
   protected final Matrix3f tmpRot = new Matrix3f();
   protected final Vector3f tmpV0 = new Vector3f();
   protected final Vector3f tmpV1 = new Vector3f();
   protected final Vector3f tmpV2 = new Vector3f();
   protected final Vector3f tmpN = new Vector3f();

   public void beginFrame() {
      if (this.building || this.orbitCavityBuf != null || this.shardBuf != null
         || this.shearPaneBuf != null || this.riftLipBuf != null || this.trailBuf != null) {
         this.discardFrame();
      }
      this.hasOrbitCavity = false;
      this.hasShards = false;
      this.hasShearPanes = false;
      this.hasRiftLip = false;
      this.hasTrails = false;
      if (this.orbitCavityMem == null) this.orbitCavityMem = new ByteBufferBuilder(524288);
      if (this.shardMem == null) this.shardMem = new ByteBufferBuilder(524288);
      if (this.shearPaneMem == null) this.shearPaneMem = new ByteBufferBuilder(65536);
      if (this.riftLipMem == null) this.riftLipMem = new ByteBufferBuilder(262144);
      if (this.trailMem == null) this.trailMem = new ByteBufferBuilder(131072);
      this.orbitCavityBuf = new BufferBuilder(this.orbitCavityMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      this.shardBuf = new BufferBuilder(this.shardMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      this.shearPaneBuf = new BufferBuilder(this.shearPaneMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      this.riftLipBuf = new BufferBuilder(this.riftLipMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      this.trailBuf = new BufferBuilder(this.trailMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      this.building = true;
   }

   public boolean isBuilding() {
      return this.building;
   }

   public void discardFrame() {
      discardQuiet(this.orbitCavityBuf);
      discardQuiet(this.shardBuf);
      discardQuiet(this.shearPaneBuf);
      discardQuiet(this.riftLipBuf);
      discardQuiet(this.trailBuf);
      this.orbitCavityBuf = null;
      this.shardBuf = null;
      this.shearPaneBuf = null;
      this.riftLipBuf = null;
      this.trailBuf = null;
      this.building = false;
      this.hasOrbitCavity = false;
      this.hasShards = false;
      this.hasShearPanes = false;
      this.hasRiftLip = false;
      this.hasTrails = false;
   }

   /**
    * 构建一段完全封闭的 3D 六边形斜切倒角变宽厚晶体弧片（前/后宽面 + 4 条削棱倒角面 + 首尾斜切端帽）。
    * 相比扁平矩形带，六棱晶体断面在任意视角下都能读出明确厚度、锐利外刃与深邃晶体表现。
    *
    * @param tierCode 0.92=视觉标志宽主弧, 0.55=偏心交叉弧, 0.20=深景/近景短弧
    */
   protected void emitVariableArcSegment(
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float centerL, float centerU, float centerB,
      Matrix3f rot,
      float rx, float ry, float startRad, float spanRad,
      float minHalfW, float peakHalfW, float halfThick, int profileMode, int steps,
      int arcIdx, float tierCode, float uGlobal0, float uGlobal1,
      float pulsePhase, float igniteBoost, float alpha
   ) {
      int uv1x = PART_ORBIT_ARC | ((arcIdx & 15) << 4);
      int uv2xPulse = packUnit16(pulsePhase);
      int uv2yTier = packUnit16(tierCode);
      float seed = (arcIdx + 0.37F) / 10.0F;
      float energy = 0.65F + igniteBoost * 1.45F;

      // 6 顶点六棱宝石断面：
      //   0 = 外锋尖刃 (+curW, 0)
      //   1 = 前外肩   (+curW * 0.68, +curT)
      //   2 = 前内肩   (-curW * 0.72, +curT * 0.86)
      //   3 = 内锋暗刃 (-curW, 0)
      //   4 = 后内肩   (-curW * 0.72, -curT * 0.86)
      //   5 = 后外肩   (+curW * 0.68, -curT)
      float[] pX = new float[6];
      float[] pY = new float[6];
      float[] pZ = new float[6];
      float[] cX = new float[6];
      float[] cY = new float[6];
      float[] cZ = new float[6];
      float prevU = 0.0F;

      for (int i = 0; i <= steps; i++) {
         float frac = (float)i / (float)steps;
         float curW;
         float curT;
         float endBiasRad = 0.0F;

         if (profileMode == ARC_PROFILE_HERO_WIDE) {
            // 视觉标志宽晶体弧：前端锐尖起笔 → 72% 处展宽至巅峰宽晶弧 → 末端 45° 斜切干脆断口
            if (frac < 0.78F) {
               float u = frac / 0.78F;
               float grow = (float)Math.pow(u, 0.72);
               curW = Mth.lerp(grow, minHalfW, peakHalfW);
               curT = halfThick * (0.35F + 0.65F * grow);
            } else {
               float u = (frac - 0.78F) / 0.22F;
               curW = Mth.lerp(u * u, peakHalfW, peakHalfW * 0.78F);
               curT = halfThick * (1.0F - 0.16F * u);
               // 末端斜切 45° 断口错角
               endBiasRad = u * 0.055F;
            }
         } else if (profileMode == ARC_PROFILE_TAIL_CUT) {
            // 紧随主弧断口的断尾：前端陡断宽口，后端平滑削尖
            float remain = 1.0F - frac;
            float taper = (float)Math.pow(remain, 0.78);
            curW = Mth.lerp(taper, minHalfW * 0.65F, peakHalfW);
            curT = halfThick * (0.28F + 0.72F * taper);
            if (frac < 0.14F) {
               endBiasRad = -(1.0F - frac / 0.14F) * 0.048F;
            }
         } else {
            // 经典非对称双尖锐断弧（略偏后段加宽，避免呆板对称）
            float s0 = Math.min(1.0F, frac / 0.18F);
            float s1 = Math.min(1.0F, (1.0F - frac) / 0.22F);
            float env = Math.min(s0, s1);
            float asym = 0.84F + 0.28F * Mth.sin(frac * Mth.PI * 1.15F);
            curW = Mth.lerp(env * (2.0F - env), minHalfW * 0.5F, peakHalfW) * asym;
            curT = halfThick * (0.30F + 0.70F * env);
         }

         float ang = startRad + frac * spanRad;
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         float outX = ca / Math.max(rx, 0.05F);
         float outY = sa / Math.max(ry, 0.05F);
         float oLen = Mth.sqrt(outX * outX + outY * outY);
         outX /= oLen;
         outY /= oLen;

         float px = ca * rx;
         float py = sa * ry;

         // 斜切端头沿切线微偏移外刃与内刃，形成刀劈斜断口
         float tanX = -sa * rx;
         float tanY = ca * ry;
         float tLen = Math.max(1.0E-4F, Mth.sqrt(tanX * tanX + tanY * tanY));
         tanX /= tLen;
         tanY /= tLen;
         float shearShift = endBiasRad * curW * 12.0F;

         float[] rOff = new float[]{ +curW, +curW * 0.66F, -curW * 0.72F, -curW, -curW * 0.72F, +curW * 0.66F };
         float[] zOff = new float[]{ 0.0F, +curT, +curT * 0.84F, 0.0F, -curT * 0.84F, -curT };
         float[] tOff = new float[]{ +shearShift, +shearShift * 0.65F, -shearShift * 0.65F, -shearShift, -shearShift * 0.65F, +shearShift * 0.65F };

         for (int v = 0; v < 6; v++) {
            float lx = px + outX * rOff[v] + tanX * tOff[v];
            float ly = py + outY * rOff[v] + tanY * tOff[v];
            float lz = zOff[v];
            cX[v] = transformArcPointX(rot, lx, ly, lz, centerL, centerB, baseX, leftX, backX);
            cY[v] = transformArcPointY(rot, lx, ly, lz, centerU, baseY);
            cZ[v] = transformArcPointZ(rot, lx, ly, lz, centerL, centerB, baseZ, leftZ, backZ);
         }

         float uGlob = Mth.lerp(frac, uGlobal0, uGlobal1);
         if (i > 0) {
            float midAng = startRad + (frac - 0.5F / steps) * spanRad;
            float mOutX = Mth.cos(midAng) / Math.max(rx, 0.05F);
            float mOutY = Mth.sin(midAng) / Math.max(ry, 0.05F);
            float moLen = Mth.sqrt(mOutX * mOutX + mOutY * mOutY);
            mOutX /= moLen;
            mOutY /= moLen;

            int uv1yPrev = packUnit16(prevU);
            int uv1yCur = packUnit16(uGlob);
            float prevFrac = frac - 1.0F / steps;

            // 6 条周向带面：vAcross 0.0=内刃 -> 0.5=晶芯面 -> 1.0=外锐锋刃
            float[] vCoord = new float[]{ 1.00F, 0.82F, 0.22F, 0.00F, 0.22F, 0.82F };
            float[][] faceLocalNorm = new float[][]{
               { mOutX * 0.68F, mOutY * 0.68F, +0.73F },  // 0->1 前外削锋面
               { 0.0F, 0.0F, +1.00F },                    // 1->2 前主晶体面
               { -mOutX * 0.64F, -mOutY * 0.64F, +0.77F },// 2->3 前内斜壁
               { -mOutX * 0.64F, -mOutY * 0.64F, -0.77F },// 3->4 后内斜壁
               { 0.0F, 0.0F, -1.00F },                    // 4->5 后主晶体面
               { mOutX * 0.68F, mOutY * 0.68F, -0.73F }   // 5->0 后外削锋面
            };
            // auxG: 1.0=主晶面, 0.72=外切锋面, 0.30=内暗壁（驱动着色器区分暗曜框/半透皇家蓝紫晶芯/冰青外刃）
            float[] faceRole = new float[]{ 0.86F, 1.00F, 0.32F, 0.24F, 0.92F, 0.76F };

            for (int f = 0; f < 6; f++) {
               int fn = (f + 1) % 6;
               transformWorldNormal(rot, faceLocalNorm[f][0], faceLocalNorm[f][1], faceLocalNorm[f][2], leftX, leftZ, backX, backZ, this.tmpN);
               emitQuadOutward(this.orbitCavityBuf,
                  pX[f], pY[f], pZ[f], prevFrac, vCoord[f], uv1yPrev,
                  pX[fn], pY[fn], pZ[fn], prevFrac, vCoord[fn], uv1yPrev,
                  cX[fn], cY[fn], cZ[fn], frac, vCoord[fn], uv1yCur,
                  cX[f], cY[f], cZ[f], frac, vCoord[f], uv1yCur,
                  this.tmpN.x, this.tmpN.y, this.tmpN.z,
                  seed, faceRole[f], energy, alpha, uv1x, uv2xPulse, uv2yTier
               );
            }
         }

         // 首尾斜切端帽（完全水密封口，端面标为高光切口 auxG=0.88）
         if (i == 0 || i == steps) {
            float sign = (i == 0) ? -1.0F : 1.0F;
            transformWorldNormal(rot, tanX * sign, tanY * sign, 0.0F, leftX, leftZ, backX, backZ, this.tmpN);
            int uv1yCap = packUnit16(uGlob);
            float uCap = (i == 0) ? 0.0F : 1.0F;
            // 六边形端帽拆分为 4 个同法线三角形
            int[][] capTris = new int[][]{{0, 1, 5}, {1, 2, 5}, {2, 4, 5}, {2, 3, 4}};
            for (int[] tri : capTris) {
               emitTriOutwardPerVertexMeta(this.orbitCavityBuf,
                  cX[tri[0]], cY[tri[0]], cZ[tri[0]], uCap, 0.88F, uv1yCap, uv2xPulse,
                  cX[tri[1]], cY[tri[1]], cZ[tri[1]], uCap, 0.88F, uv1yCap, uv2xPulse,
                  cX[tri[2]], cY[tri[2]], cZ[tri[2]], uCap, 0.88F, uv1yCap, uv2xPulse,
                  this.tmpN.x, this.tmpN.y, this.tmpN.z,
                  seed, 0.88F, energy * 1.25F, alpha, uv1x, uv2yTier
               );
            }
         }

         System.arraycopy(cX, 0, pX, 0, 6);
         System.arraycopy(cY, 0, pY, 0, 6);
         System.arraycopy(cZ, 0, pZ, 0, 6);
         prevU = uGlob;
      }
      this.hasOrbitCavity = true;
   }

   /**
    * 构建一枚封闭 3D 锐利菱锥小碎晶（写入 {@code shardBuf}，天然支持双面分离渲染与 D24 深度）。
    * 6 顶点（尖头、尾尖 + 4 个不对称斜棱腰点）组成 8 个封闭外向三角面。
    */
   protected void emitMicroCrystal(
      int microIdx, int groupCode,
      float cx, float cy, float cz,
      float uX, float uY, float uZ,
      float vX, float vY, float vZ,
      float nX, float nY, float nZ,
      float halfLen, float halfW, float halfThick,
      float seed, float flashBoost, float energy, float alpha
   ) {
      if (alpha <= 0.005F) {
         return;
      }
      // 脊尖高度略偏向前端 0.34，形成锋利的菱刺/碎晶楔造型
      float waistV = -halfLen * 0.22F;
      float tipTopX = cx + vX * halfLen, tipTopY = cy + vY * halfLen, tipTopZ = cz + vZ * halfLen;
      float tipBotX = cx - vX * (halfLen * 0.88F), tipBotY = cy - vY * (halfLen * 0.88F), tipBotZ = cz - vZ * (halfLen * 0.88F);

      float[] wx = new float[]{
         cx + uX * halfW + vX * waistV,
         cx + nX * halfThick + vX * (waistV * 0.65F) + uX * (halfW * 0.18F),
         cx - uX * (halfW * 0.86F) + vX * (waistV * 1.15F),
         cx - nX * halfThick + vX * (waistV * 0.65F) - uX * (halfW * 0.14F)
      };
      float[] wy = new float[]{
         cy + uY * halfW + vY * waistV,
         cy + nY * halfThick + vY * (waistV * 0.65F) + uY * (halfW * 0.18F),
         cy - uY * (halfW * 0.86F) + vY * (waistV * 1.15F),
         cy - nY * halfThick + vY * (waistV * 0.65F) - uY * (halfW * 0.14F)
      };
      float[] wz = new float[]{
         cz + uZ * halfW + vZ * waistV,
         cz + nZ * halfThick + vZ * (waistV * 0.65F) + uZ * (halfW * 0.18F),
         cz - uZ * (halfW * 0.86F) + vZ * (waistV * 1.15F),
         cz - nZ * halfThick + vZ * (waistV * 0.65F) - uZ * (halfW * 0.14F)
      };

      int uv1x = PART_MICRO_SHARD | ((microIdx & 15) << 4);
      int uv2xFlash = packUnit16(Mth.clamp(flashBoost, 0.0F, 1.0F));
      int uv2yGroup = packUnit16(groupCode * 0.45F);
      int tipPack = packUnit16(1.0F);
      int midPack = packUnit16(0.28F);
      int tailPack = packUnit16(0.75F);

      for (int s = 0; s < 4; s++) {
         int sn = (s + 1) & 3;
         // 上半 4 个锐锥面（外指法线由面中心 - 质心校验）
         float umx = (tipTopX + wx[s] + wx[sn]) * 0.3333F - cx;
         float umy = (tipTopY + wy[s] + wy[sn]) * 0.3333F - cy;
         float umz = (tipTopZ + wz[s] + wz[sn]) * 0.3333F - cz;
         emitCrystalFaceAutoNormal(this.shardBuf,
            tipTopX, tipTopY, tipTopZ, 0.5F, 1.0F, tipPack, uv2xFlash,
            wx[s], wy[s], wz[s], 0.0F, 0.35F, midPack, uv2xFlash,
            wx[sn], wy[sn], wz[sn], 1.0F, 0.35F, midPack, uv2xFlash,
            umx, umy, umz, seed, 1.0F, energy, alpha, uv1x, uv2yGroup
         );
         // 下半 4 个尾锥面
         float lmx = (tipBotX + wx[sn] + wx[s]) * 0.3333F - cx;
         float lmy = (tipBotY + wy[sn] + wy[s]) * 0.3333F - cy;
         float lmz = (tipBotZ + wz[sn] + wz[s]) * 0.3333F - cz;
         emitCrystalFaceAutoNormal(this.shardBuf,
            tipBotX, tipBotY, tipBotZ, 0.5F, 0.0F, tailPack, uv2xFlash,
            wx[sn], wy[sn], wz[sn], 1.0F, 0.35F, midPack, uv2xFlash,
            wx[s], wy[s], wz[s], 0.0F, 0.35F, midPack, uv2xFlash,
            lmx, lmy, lmz, seed, 0.72F, energy * 0.88F, alpha, uv1x, uv2yGroup
         );
      }
      this.hasShards = true;
   }

   /** 根据平面真实几何法线并用质心向外方向校准绕序（确保小晶面法线锐利无平滑模糊）。 */
   private static void emitCrystalFaceAutoNormal(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0, int uv1y0, int uv2x0,
      float x1, float y1, float z1, float u1, float v1, int uv1y1, int uv2x1,
      float x2, float y2, float z2, float u2, float v2, int uv1y2, int uv2x2,
      float outHintX, float outHintY, float outHintZ,
      float seed, float auxG, float energy, float alpha,
      int uv1x, int uv2y
   ) {
      float e1x = x1 - x0, e1y = y1 - y0, e1z = z1 - z0;
      float e2x = x2 - x0, e2y = y2 - y0, e2z = z2 - z0;
      float nx = e1y * e2z - e1z * e2y;
      float ny = e1z * e2x - e1x * e2z;
      float nz = e1x * e2y - e1y * e2x;
      float nLen = Mth.sqrt(nx * nx + ny * ny + nz * nz);
      if (nLen < 1.0E-6F) {
         return;
      }
      nx /= nLen; ny /= nLen; nz /= nLen;
      if (nx * outHintX + ny * outHintY + nz * outHintZ < 0.0F) {
         nx = -nx; ny = -ny; nz = -nz;
      }
      emitTriOutwardPerVertexMeta(buf,
         x0, y0, z0, u0, v0, uv1y0, uv2x0,
         x1, y1, z1, u1, v1, uv1y1, uv2x1,
         x2, y2, z2, u2, v2, uv1y2, uv2x2,
         nx, ny, nz, seed, auxG, energy, alpha, uv1x, uv2y
      );
   }

   /**
    * 构建一片裂口后方的不完整透明折射薄片（写入 {@code shearPaneBuf}）。
    * Body Pass 仅呈现极细断裂锐边与短裂纹；Warp Pass 施加整片刚性现实错位偏移 + 棱镜色散。
    */
   protected void emitTransparentShearPane(
      int paneIdx,
      float cx, float cy, float cz,
      float uX, float uY, float uZ,
      float vX, float vY, float vZ,
      float nX, float nY, float nZ,
      float halfW, float halfH,
      float[][] poly, float[] rimMask,
      float warpAngleNorm, float warpGain, float seed, float energy, float alpha
   ) {
      int n = poly.length;
      if (n < 3 || alpha <= 0.005F) {
         return;
      }
      int uv1x = PART_SHEAR_PANE | ((paneIdx & 15) << 4);
      int uv2yWarp = packUnit16(Mth.clamp(warpAngleNorm, 0.0F, 1.0F));
      int edgeCenter = packUnit16(0.0F);
      int edgeBorder = packUnit16(1.0F);

      float[] px = new float[n];
      float[] py = new float[n];
      float[] pz = new float[n];
      float[] pu = new float[n];
      float[] pv = new float[n];
      for (int i = 0; i < n; i++) {
         float lx = poly[i][0] * halfW;
         float ly = poly[i][1] * halfH;
         px[i] = cx + uX * lx + vX * ly;
         py[i] = cy + uY * lx + vY * ly;
         pz[i] = cz + uZ * lx + vZ * ly;
         pu[i] = 0.5F + poly[i][0] * 0.48F;
         pv[i] = 0.5F + poly[i][1] * 0.48F;
      }

      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         emitTriOutwardPerVertexMeta(this.shearPaneBuf,
            cx, cy, cz, 0.5F, 0.5F, edgeCenter, packUnit16(0.0F),
            px[i], py[i], pz[i], pu[i], pv[i], edgeBorder, packUnit16(rimMask[i]),
            px[j], py[j], pz[j], pu[j], pv[j], edgeBorder, packUnit16(rimMask[j]),
            nX, nY, nZ, seed, Mth.clamp(warpGain * 0.45F, 0.0F, 1.0F), energy, alpha, uv1x, uv2yWarp
         );
      }
      this.hasShearPanes = true;
   }

   protected void emitDoubleSidedCavityQuad(
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float x3, float y3, float z3, float u3, float v3,
      float nX, float nY, float nZ,
      float energy, float alpha, float openness
   ) {
      int uv1x = PART_RIFT_CAVITY;
      int uv1y = packUnit16(Mth.clamp(openness * 0.75F, 0.0F, 1.0F));
      int uv2x = packUnit16(0.5F);
      int uv2y = packUnit16(Mth.clamp(openness * 0.75F, 0.0F, 1.0F));
      emitQuadOutward(this.orbitCavityBuf,
         x0, y0, z0, u0, v0, uv1y, x1, y1, z1, u1, v1, uv1y,
         x2, y2, z2, u2, v2, uv1y, x3, y3, z3, u3, v3, uv1y,
         nX, nY, nZ, 0.17F, 1.0F, energy, alpha, uv1x, uv2x, uv2y
      );
      emitQuadOutward(this.orbitCavityBuf,
         x3, y3, z3, u3, v3, uv1y, x2, y2, z2, u2, v2, uv1y,
         x1, y1, z1, u1, v1, uv1y, x0, y0, z0, u0, v0, uv1y,
         -nX, -nY, -nZ, 0.17F, 0.72F, energy * 0.90F, alpha, uv1x, uv2x, uv2y
      );
      this.hasOrbitCavity = true;
   }

   protected void emitRiftLipQuad(
      float x0, float y0, float z0, float x1, float y1, float z1,
      float x2, float y2, float z2, float x3, float y3, float z3,
      float t0, float t1, float nX, float nY, float nZ,
      int layerIdx, float rimBright, float energy, float alpha, float openness
   ) {
      int uv1x = PART_RIFT_LIP | ((layerIdx & 15) << 4);
      int uv1y = packUnit16(Mth.clamp(rimBright, 0.0F, 1.0F));
      int uv2x = packUnit16(Mth.clamp(openness * 0.75F, 0.0F, 1.0F));
      int uv2y = packUnit16(layerIdx == 0 ? 1.0F : (layerIdx == 2 ? 0.60F : 0.0F));
      emitQuadRaw(this.riftLipBuf,
         x0, y0, z0, 0.0F, t0, x1, y1, z1, 1.0F, t0,
         x2, y2, z2, 1.0F, t1, x3, y3, z3, 0.0F, t1,
         nX, nY, nZ, 0.23F + layerIdx * 0.19F, rimBright, energy, alpha, uv1x, uv1y, uv2x, uv2y
      );
      this.hasRiftLip = true;
   }

   protected void emitTiltedRippleRing(
      float cx, float cy, float cz,
      float uX, float uY, float uZ,
      float vX, float vY, float vZ,
      float nX, float nY, float nZ,
      float radius, float halfBand, float seed, float energy, float alpha
   ) {
      int segs = 44;
      float rIn = Math.max(0.06F, radius - halfBand);
      float rOut = radius + halfBand;
      int uv1x = PART_UNSHEATHE_RIPPLE;
      int uv1y = packUnit16(0.5F);
      int uv2x = packUnit16(1.0F);
      int uv2y = packUnit16(1.0F);
      for (int i = 0; i < segs; i++) {
         float t0 = (float)i / (float)segs;
         float t1 = (float)(i + 1) / (float)segs;
         float a0 = t0 * (float)(Math.PI * 2.0);
         float a1 = t1 * (float)(Math.PI * 2.0);
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
         float d0x = uX * c0 + vX * s0, d0y = uY * c0 + vY * s0, d0z = uZ * c0 + vZ * s0;
         float d1x = uX * c1 + vX * s1, d1y = uY * c1 + vY * s1, d1z = uZ * c1 + vZ * s1;
         emitQuadRaw(this.riftLipBuf,
            cx + d0x * rIn, cy + d0y * rIn, cz + d0z * rIn, t0, 0.0F,
            cx + d0x * rOut, cy + d0y * rOut, cz + d0z * rOut, t0, 1.0F,
            cx + d1x * rOut, cy + d1y * rOut, cz + d1z * rOut, t1, 1.0F,
            cx + d1x * rIn, cy + d1y * rIn, cz + d1z * rIn, t1, 0.0F,
            nX, nY, nZ, seed, 1.0F, energy, alpha, uv1x, uv1y, uv2x, uv2y
         );
      }
      this.hasRiftLip = true;
   }

   protected void emitTransientStrip(
      float cx, float cy, float cz,
      float uX, float uY, float uZ,
      float vX, float vY, float vZ,
      float nX, float nY, float nZ,
      float halfW, float halfH, int kindIdx, float seed, float energy, float alpha
   ) {
      float x0 = cx - uX * halfW - vX * halfH, y0 = cy - uY * halfW - vY * halfH, z0 = cz - uZ * halfW - vZ * halfH;
      float x1 = cx + uX * halfW - vX * halfH, y1 = cy + uY * halfW - vY * halfH, z1 = cz + uZ * halfW - vZ * halfH;
      float x2 = cx + uX * halfW + vX * halfH, y2 = cy + uY * halfW + vY * halfH, z2 = cz + uZ * halfW + vZ * halfH;
      float x3 = cx - uX * halfW + vX * halfH, y3 = cy - uY * halfW + vY * halfH, z3 = cz - uZ * halfW + vZ * halfH;
      int uv1x = PART_SLASH_OR_SEAL | ((kindIdx & 15) << 4);
      emitQuadRaw(this.riftLipBuf,
         x0, y0, z0, 0.0F, 0.0F, x1, y1, z1, 0.0F, 1.0F,
         x2, y2, z2, 1.0F, 1.0F, x3, y3, z3, 1.0F, 0.0F,
         nX, nY, nZ, seed, 1.0F, energy, alpha, uv1x, packUnit16(1.0F), packUnit16(1.0F), packUnit16(kindIdx * 0.5F)
      );
      this.hasRiftLip = true;
   }

   protected static float transformArcPointX(
      Matrix3f rot, float lx, float ly, float lz, float cL, float cB, double baseX, float leftX, float backX
   ) {
      float rx = rot.m00 * lx + rot.m10 * ly + rot.m20 * lz + cL;
      float rz = rot.m02 * lx + rot.m12 * ly + rot.m22 * lz + cB;
      return (float)(baseX + rx * leftX + rz * backX);
   }

   protected static float transformArcPointY(Matrix3f rot, float lx, float ly, float lz, float cU, double baseY) {
      return (float)(baseY + rot.m01 * lx + rot.m11 * ly + rot.m21 * lz + cU);
   }

   protected static float transformArcPointZ(
      Matrix3f rot, float lx, float ly, float lz, float cL, float cB, double baseZ, float leftZ, float backZ
   ) {
      float rx = rot.m00 * lx + rot.m10 * ly + rot.m20 * lz + cL;
      float rz = rot.m02 * lx + rot.m12 * ly + rot.m22 * lz + cB;
      return (float)(baseZ + rx * leftZ + rz * backZ);
   }

   protected static void transformWorldNormal(
      Matrix3f rot, float lx, float ly, float lz, float leftX, float leftZ, float backX, float backZ, Vector3f out
   ) {
      float rx = rot.m00 * lx + rot.m10 * ly + rot.m20 * lz;
      float ry = rot.m01 * lx + rot.m11 * ly + rot.m21 * lz;
      float rz = rot.m02 * lx + rot.m12 * ly + rot.m22 * lz;
      float wx = rx * leftX + rz * backX;
      float wz = rx * leftZ + rz * backZ;
      float inv = 1.0F / Math.max(1.0E-5F, Mth.sqrt(wx * wx + ry * ry + wz * wz));
      out.set(wx * inv, ry * inv, wz * inv);
   }

   protected static void emitQuadOutward(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0, int uv1y0,
      float x1, float y1, float z1, float u1, float v1, int uv1y1,
      float x2, float y2, float z2, float u2, float v2, int uv1y2,
      float x3, float y3, float z3, float u3, float v3, int uv1y3,
      float nx, float ny, float nz,
      float seed, float auxG, float energy, float alpha,
      int uv1x, int uv2x, int uv2y
   ) {
      emitTriOutwardPerVertexMeta(buf,
         x0, y0, z0, u0, v0, uv1y0, uv2x, x1, y1, z1, u1, v1, uv1y1, uv2x, x2, y2, z2, u2, v2, uv1y2, uv2x,
         nx, ny, nz, seed, auxG, energy, alpha, uv1x, uv2y
      );
      emitTriOutwardPerVertexMeta(buf,
         x0, y0, z0, u0, v0, uv1y0, uv2x, x2, y2, z2, u2, v2, uv1y2, uv2x, x3, y3, z3, u3, v3, uv1y3, uv2x,
         nx, ny, nz, seed, auxG, energy, alpha, uv1x, uv2y
      );
   }

   protected static void emitTriOutwardPerVertexMeta(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0, int uv1y0, int uv2x0,
      float x1, float y1, float z1, float u1, float v1, int uv1y1, int uv2x1,
      float x2, float y2, float z2, float u2, float v2, int uv1y2, int uv2x2,
      float nx, float ny, float nz,
      float seed, float auxG, float energy, float alpha,
      int uv1x, int uv2y
   ) {
      float e1x = x1 - x0, e1y = y1 - y0, e1z = z1 - z0;
      float e2x = x2 - x0, e2y = y2 - y0, e2z = z2 - z0;
      float cx = e1y * e2z - e1z * e2y;
      float cy = e1z * e2x - e1x * e2z;
      float cz = e1x * e2y - e1y * e2x;
      boolean flip = (cx * nx + cy * ny + cz * nz) < 0.0F;

      int r = Mth.clamp(Math.round(Mth.clamp(seed, 0.0F, 1.0F) * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(Mth.clamp(auxG, 0.0F, 1.0F) * 255.0F), 0, 255);
      // 线性 HDR 能量编码 [0..4.0]（着色器端 *4.0 解包，彻底解除旧版 2.0 封顶）
      int b = Mth.clamp(Math.round(Mth.clamp(energy * 0.25F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int a = Mth.clamp(Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F), 0, 255);

      buf.addVertex(x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setUv1(uv1x, uv1y0).setUv2(uv2x0, uv2y).setNormal(nx, ny, nz);
      if (flip) {
         buf.addVertex(x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setUv1(uv1x, uv1y2).setUv2(uv2x2, uv2y).setNormal(nx, ny, nz);
         buf.addVertex(x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setUv1(uv1x, uv1y1).setUv2(uv2x1, uv2y).setNormal(nx, ny, nz);
      } else {
         buf.addVertex(x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setUv1(uv1x, uv1y1).setUv2(uv2x1, uv2y).setNormal(nx, ny, nz);
         buf.addVertex(x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setUv1(uv1x, uv1y2).setUv2(uv2x2, uv2y).setNormal(nx, ny, nz);
      }
   }

   protected static void emitQuadRaw(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float x3, float y3, float z3, float u3, float v3,
      float nx, float ny, float nz,
      float seed, float auxG, float energy, float alpha,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      int r = Mth.clamp(Math.round(Mth.clamp(seed, 0.0F, 1.0F) * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(Mth.clamp(auxG, 0.0F, 1.0F) * 255.0F), 0, 255);
      int b = Mth.clamp(Math.round(Mth.clamp(energy * 0.25F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int a = Mth.clamp(Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F), 0, 255);

      buf.addVertex(x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
      buf.addVertex(x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
      buf.addVertex(x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
      buf.addVertex(x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
      buf.addVertex(x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
      buf.addVertex(x3, y3, z3).setColor(r, g, b, a).setUv(u3, v3).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
   }

   /**
    * 发射一条单段主碎镜「断界墨影 × 锋尖双细丝」3D 扭转切痕带四边形（允许首尾两端独立颜色、速度与过载插值）。
    */
   protected void emitTrailSegmentQuad(
      float b0x, float b0y, float b0z, float t0x, float t0y, float t0z,
      float u0, float ovc0, float eng0, float alp0, int spd0Pack,
      float b1x, float b1y, float b1z, float t1x, float t1y, float t1z,
      float u1, float ovc1, float eng1, float alp1, int spd1Pack,
      float seed, int uv1x, int uv2yOuter
   ) {
      float ax = b1x - b0x, ay = b1y - b0y, az = b1z - b0z;
      float bx = t0x - b0x, by = t0y - b0y, bz = t0z - b0z;
      float nx = ay * bz - az * by;
      float ny = az * bx - ax * bz;
      float nz = ax * by - ay * bx;
      float nLen = Mth.sqrt(nx * nx + ny * ny + nz * nz);
      if (nLen > 1.0E-5F) {
         nx /= nLen; ny /= nLen; nz /= nLen;
      } else {
         nx = 0.0F; ny = 1.0F; nz = 0.0F;
      }

      int r = Mth.clamp(Math.round(Mth.clamp(seed, 0.0F, 1.0F) * 255.0F), 0, 255);
      int g0 = Mth.clamp(Math.round(Mth.clamp(ovc0, 0.0F, 1.0F) * 255.0F), 0, 255);
      int b0 = Mth.clamp(Math.round(Mth.clamp(eng0 * 0.25F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int a0 = Mth.clamp(Math.round(Mth.clamp(alp0, 0.0F, 1.0F) * 255.0F), 0, 255);
      int g1 = Mth.clamp(Math.round(Mth.clamp(ovc1, 0.0F, 1.0F) * 255.0F), 0, 255);
      int b1 = Mth.clamp(Math.round(Mth.clamp(eng1 * 0.25F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int a1 = Mth.clamp(Math.round(Mth.clamp(alp1, 0.0F, 1.0F) * 255.0F), 0, 255);

      BufferBuilder buf = this.trailBuf;
      buf.addVertex(b0x, b0y, b0z).setColor(r, g0, b0, a0).setUv(u0, 0.0F).setUv1(uv1x, spd0Pack).setUv2(spd0Pack, uv2yOuter).setNormal(nx, ny, nz);
      buf.addVertex(t0x, t0y, t0z).setColor(r, g0, b0, a0).setUv(u0, 1.0F).setUv1(uv1x, spd0Pack).setUv2(spd0Pack, uv2yOuter).setNormal(nx, ny, nz);
      buf.addVertex(t1x, t1y, t1z).setColor(r, g1, b1, a1).setUv(u1, 1.0F).setUv1(uv1x, spd1Pack).setUv2(spd1Pack, uv2yOuter).setNormal(nx, ny, nz);

      buf.addVertex(b0x, b0y, b0z).setColor(r, g0, b0, a0).setUv(u0, 0.0F).setUv1(uv1x, spd0Pack).setUv2(spd0Pack, uv2yOuter).setNormal(nx, ny, nz);
      buf.addVertex(t1x, t1y, t1z).setColor(r, g1, b1, a1).setUv(u1, 1.0F).setUv1(uv1x, spd1Pack).setUv2(spd1Pack, uv2yOuter).setNormal(nx, ny, nz);
      buf.addVertex(b1x, b1y, b1z).setColor(r, g1, b1, a1).setUv(u1, 0.0F).setUv1(uv1x, spd1Pack).setUv2(spd1Pack, uv2yOuter).setNormal(nx, ny, nz);
      this.hasTrails = true;
   }

   public boolean uploadFrame() {
      try {
         this.hasOrbitCavity = uploadBuffer(this.orbitCavityBuf, 0);
         this.orbitCavityBuf = null;
         this.hasShards = uploadBuffer(this.shardBuf, 1);
         this.shardBuf = null;
         this.hasShearPanes = uploadBuffer(this.shearPaneBuf, 2);
         this.shearPaneBuf = null;
         this.hasRiftLip = uploadBuffer(this.riftLipBuf, 3);
         this.riftLipBuf = null;
         this.hasTrails = uploadBuffer(this.trailBuf, 4);
         this.trailBuf = null;
         return this.hasOrbitCavity || this.hasShards || this.hasShearPanes || this.hasRiftLip || this.hasTrails;
      } finally {
         discardQuiet(this.orbitCavityBuf);
         discardQuiet(this.shardBuf);
         discardQuiet(this.shearPaneBuf);
         discardQuiet(this.riftLipBuf);
         discardQuiet(this.trailBuf);
         this.orbitCavityBuf = null;
         this.shardBuf = null;
         this.shearPaneBuf = null;
         this.riftLipBuf = null;
         this.trailBuf = null;
         this.building = false;
      }
   }

   private boolean uploadBuffer(@Nullable BufferBuilder builder, int slot) {
      if (builder == null) {
         return false;
      }
      MeshData rb = builder.build();
      if (rb == null) {
         return false;
      }
      EngineVertexBuffer target = switch (slot) {
         case 0 -> this.orbitCavityVbo;
         case 1 -> this.shardVbo;
         case 2 -> this.shearPaneVbo;
         case 3 -> this.riftLipVbo;
         default -> this.trailVbo;
      };
      if (target == null) {
         target = new EngineVertexBuffer();
         switch (slot) {
            case 0 -> this.orbitCavityVbo = target;
            case 1 -> this.shardVbo = target;
            case 2 -> this.shearPaneVbo = target;
            case 3 -> this.riftLipVbo = target;
            default -> this.trailVbo = target;
         }
      }
      try {
         target.bind();
         target.upload(rb);
      } finally {
         EngineVertexBuffer.unbind();
      }
      return true;
   }

   @Nullable public EngineVertexBuffer orbitCavityVbo() { return this.hasOrbitCavity ? this.orbitCavityVbo : null; }
   @Nullable public EngineVertexBuffer shardVbo() { return this.hasShards ? this.shardVbo : null; }
   @Nullable public EngineVertexBuffer shearPaneVbo() { return this.hasShearPanes ? this.shearPaneVbo : null; }
   @Nullable public EngineVertexBuffer riftLipVbo() { return this.hasRiftLip ? this.riftLipVbo : null; }
   @Nullable public EngineVertexBuffer trailVbo() { return this.hasTrails ? this.trailVbo : null; }

   public void destroy() {
      this.discardFrame();
      closeSafe(this.orbitCavityVbo);
      closeSafe(this.shardVbo);
      closeSafe(this.shearPaneVbo);
      closeSafe(this.riftLipVbo);
      closeSafe(this.trailVbo);
      this.orbitCavityVbo = null;
      this.shardVbo = null;
      this.shearPaneVbo = null;
      this.riftLipVbo = null;
      this.trailVbo = null;
      closeMem(this.orbitCavityMem); this.orbitCavityMem = null;
      closeMem(this.shardMem); this.shardMem = null;
      closeMem(this.shearPaneMem); this.shearPaneMem = null;
      closeMem(this.riftLipMem); this.riftLipMem = null;
      closeMem(this.trailMem); this.trailMem = null;
   }

   protected static void discardQuiet(@Nullable BufferBuilder builder) {
      if (builder != null) {
         try {
            MeshData stray = builder.build();
            if (stray != null) {
               stray.close();
            }
         } catch (Throwable ignored) {
         }
      }
   }

   protected static void closeMem(@Nullable ByteBufferBuilder mem) {
      if (mem != null) {
         mem.close();
      }
   }

   protected static void closeSafe(@Nullable EngineVertexBuffer vbo) {
      if (vbo == null) {
         return;
      }
      if (RenderSystem.isOnRenderThread()) {
         vbo.close();
      } else {
         Minecraft mc = Minecraft.getInstance(); if (mc != null) { mc.execute(vbo::close); }
      }
   }

   protected static int packUnit16(float value01) {
      return Mth.clamp(Math.round(Mth.clamp(value01, 0.0F, 1.0F) * 30000.0F), 0, 30000);
   }
}
