package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃背后常驻奇观「破碎镜界光轮 × 逆向空间因果日晷 × 拔/纳刀空间震荡」零 GC 动态 VBO 构建器（Step T2.2）。
 * <p>
 * 构建 3 组硬件 D24 深度分层动态 VBO：
 * <ol>
 *   <li>{@code dialVbo}：逆向双层 3D 立体斜切棱环（非平面纸片，带真实径向厚度与截面法线）；</li>
 *   <li>{@code shardVbo}：8 块不规则锐角五/六边形破碎空间镜片（正面 + 背面 + 斜切厚晶侧壁三通道柯西色散）；</li>
 *   <li>{@code pulseVbo}：中心竖向微缩空间裂隙 + 拔刀 3D 水平空间涟漪环 & 斜向微缩刀痕 + 纳刀冷白垂直合缝封刃线。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresenceMeshBuilder {
   private static final int DIAL_SEGMENTS = 56;
   // 8 块破碎镜片围绕背后圆弧的非对称黄金排布参数：{角(度), 半径(m), 后移(m), 半尺寸(m), 厚晶厚度(m), 边数(5或6), 局部滚转(度)}
   private static final float[][] SHARD_LAYOUT = new float[][]{
      { -152.0F, 1.18F, 0.56F, 0.34F, 0.032F, 6.0F,  18.0F },
      { -118.0F, 0.96F, 0.48F, 0.28F, 0.026F, 5.0F, -24.0F },
      {  -82.0F, 1.28F, 0.62F, 0.38F, 0.034F, 6.0F,  11.0F },
      {  -44.0F, 0.92F, 0.44F, 0.25F, 0.024F, 5.0F, -32.0F },
      {   38.0F, 1.02F, 0.50F, 0.30F, 0.028F, 5.0F,  28.0F },
      {   76.0F, 1.32F, 0.64F, 0.40F, 0.036F, 6.0F, -14.0F },
      {  116.0F, 0.98F, 0.52F, 0.27F, 0.025F, 5.0F,  22.0F },
      {  154.0F, 1.15F, 0.58F, 0.33F, 0.030F, 6.0F, -19.0F }
   };

   // 5/6 边形不规则自然崩裂极径比例（拒绝呆板正多边形！）
   private static final float[][] POLY_RADII = new float[][]{
      { 1.08F, 0.72F, 1.16F, 0.68F, 0.96F, 0.82F },
      { 1.15F, 0.78F, 0.92F, 1.12F, 0.66F, 0.90F },
      { 0.94F, 1.22F, 0.70F, 1.06F, 0.84F, 1.10F },
      { 1.18F, 0.64F, 1.02F, 0.86F, 1.12F, 0.74F }
   };

   private final BufferBuilder dialBuf = new BufferBuilder(131072);
   private final BufferBuilder shardBuf = new BufferBuilder(131072);
   private final BufferBuilder pulseBuf = new BufferBuilder(65536);

   @Nullable private VertexBuffer dialVbo;
   @Nullable private VertexBuffer shardVbo;
   @Nullable private VertexBuffer pulseVbo;

   private boolean hasDial;
   private boolean hasShards;
   private boolean hasPulse;
   private boolean building;

   // 预分配每片镜片顶点缓冲（最多 6 顶点 × 3 坐标），零每帧数组分配
   private final float[] polyFrontX = new float[6];
   private final float[] polyFrontY = new float[6];
   private final float[] polyFrontZ = new float[6];
   private final float[] polyBackX = new float[6];
   private final float[] polyBackY = new float[6];
   private final float[] polyBackZ = new float[6];
   private final float[] polyU = new float[6];
   private final float[] polyV = new float[6];

   public void beginFrame() {
      if (this.building || this.dialBuf.building() || this.shardBuf.building() || this.pulseBuf.building()) {
         this.discardFrame();
      }
      this.hasDial = false;
      this.hasShards = false;
      this.hasPulse = false;
      this.dialBuf.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.shardBuf.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.pulseBuf.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
   }

   public boolean isBuilding() {
      return this.building;
   }

   public void discardFrame() {
      discardQuiet(this.dialBuf);
      discardQuiet(this.shardBuf);
      discardQuiet(this.pulseBuf);
      this.building = false;
      this.hasDial = false;
      this.hasShards = false;
      this.hasPulse = false;
   }

   /**
    * 向动态缓冲追加一位玩家的破碎镜界光轮、逆向日晷、拔/纳刀震荡波，并同步写入光影阴影代理与镜片世界锚点。
    */
   public void appendPresence(
      FxFrame frame,
      Vec3 feetPos,
      float bodyYawDeg,
      TerminusPresencePhysics phys,
      float alphaScale,
      int shardBudget,
      @Nullable ShadowProxy.PlayerSlot shadowSlot,
      @Nullable Vec3[] outShardWorldAnchors
   ) {
      float deploy = Mth.clamp(phys.deploySpring.value, 0.0F, 1.18F);
      float vis = phys.effectiveAlpha() * alphaScale;
      float waveP = phys.unsheatheWaveProgress();
      float sealStr = phys.sheatheSealStrength();
      if (vis <= 0.005F && waveP < 0.0F && sealStr <= 0.01F) {
         return;
      }

      float yawRad = (float)Math.toRadians(bodyYawDeg);
      // 玩家朝向基：fwd = (-sin(yaw), 0, cos(yaw))，back = -fwd，left = (cos(yaw), 0, sin(yaw))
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
      float lagBack = phys.lagPitchSpring.value * 0.25F;

      // 中心点位于背心后方（up=1.36m, back=0.44m）
      float hubUp = 1.36F;
      float hubBack = 0.44F + lagBack;
      float hubX = (float)baseX + backX * hubBack;
      float hubY = (float)baseY + hubUp;
      float hubZ = (float)baseZ + backZ * hubBack;

      if (vis > 0.005F) {
         // 1. 逆向双层空间因果日晷（外环 r=0.58m + 内微偏心环 r=0.40m，纤细冷峻 3D 立体双壁精密环）
         float dialScale = 0.25F + 0.75F * Math.min(deploy, 1.12F);
         this.emit3dDialRing(
            hubX, hubY, hubZ, leftX, 0.0F, leftZ, 0.0F, 1.0F, 0.0F, backX, 0.0F, backZ,
            0.58F * dialScale, 0.022F * dialScale, 0.014F * dialScale,
            0.25F, 0.65F + 0.35F * combat, vis, phys.dialSpinA * 0.15F
         );
         this.emit3dDialRing(
            hubX + leftX * 0.025F + backX * 0.045F, hubY - 0.015F, hubZ + leftZ * 0.025F + backZ * 0.045F,
            leftX, 0.0F, leftZ, 0.0F, 1.0F, 0.0F, backX, 0.0F, backZ,
            0.40F * dialScale, 0.017F * dialScale, 0.011F * dialScale,
            0.75F, 0.72F + 0.28F * combat, vis, -phys.dialSpinB * 0.18F
         );

         // 2. 环心竖向微缩深渊菱形裂隙（上下针尖收束，中间压黑透星尘）
         float slitH = (0.38F + 0.20F * phys.slitOpenness) * dialScale;
         float slitW = (0.046F + 0.048F * phys.slitOpenness) * dialScale;
         this.emitBillboardStrip(
            hubX + backX * 0.02F, hubY, hubZ + backZ * 0.02F,
            leftX, 0.0F, leftZ,
            0.0F, 1.0F, 0.0F,
            backX, 0.0F, backZ,
            slitW, slitH, 0.76F, 0.22F, 0.85F + 0.45F * combat, vis
         );

         // 3. 8 块（随画质档 6~8 块）不规则锐角厚晶破碎空间镜片（B1 实景折射 + 柯西色散切壁）
         int count = Math.max(4, Math.min(SHARD_LAYOUT.length, shardBudget));
         float expandGain = 0.18F + 0.82F * deploy + combat * 0.16F;
         for (int i = 0; i < count; i++) {
            float[] spec = SHARD_LAYOUT[i];
            float arcRad = (float)Math.toRadians(spec[0]) + phys.swayYawSpring.value * 0.35F;
            float ringR = spec[1] * expandGain;
            float backOff = spec[2] + lagBack + (1.0F - Math.min(deploy, 1.0F)) * 0.18F;
            float localLeft = Mth.sin(arcRad) * ringR + phys.shardOffsetX[i];
            float localUp = 1.38F + Mth.cos(arcRad) * ringR * 0.82F + phys.shardOffsetY[i];
            float localBack = backOff + Math.abs(Mth.sin(arcRad)) * 0.14F;

            float cx = (float)baseX + leftX * localLeft + backX * localBack;
            float cy = (float)baseY + localUp;
            float cz = (float)baseZ + leftZ * localLeft + backZ * localBack;

            if (outShardWorldAnchors != null && i < outShardWorldAnchors.length) {
               outShardWorldAnchors[i] = new Vec3(cx + frame.camera.x, cy + frame.camera.y, cz + frame.camera.z);
            }

            // 每块镜片向圆弧外微微后倾呈环抱扇形，并叠加独立自旋与转向偏摆
            float flareAngle = Mth.sin(arcRad) * 0.42F + phys.shardTiltRad[i];
            float pitchAngle = -Mth.cos(arcRad) * 0.24F;
            float cosF = Mth.cos(flareAngle), sinF = Mth.sin(flareAngle);
            float cosP = Mth.cos(pitchAngle), sinP = Mth.sin(pitchAngle);

            // 构造镜片局部正交基 (uAxis, vAxis, nAxis)
            float nX = backX * cosF + leftX * sinF;
            float nZ = backZ * cosF + leftZ * sinF;
            float nY = sinP;
            nX *= cosP;
            nZ *= cosP;
            float nLen = Mth.sqrt(nX * nX + nY * nY + nZ * nZ);
            if (nLen > 1.0E-5F) {
               nX /= nLen; nY /= nLen; nZ /= nLen;
            }
            // uAxis = normalize(cross(worldUp, n))
            float uX = nZ;
            float uY = 0.0F;
            float uZ = -nX;
            float uLen = Mth.sqrt(uX * uX + uZ * uZ);
            if (uLen > 1.0E-5F) {
               uX /= uLen; uZ /= uLen;
            } else {
               uX = leftX; uZ = leftZ;
            }
            // vAxis = cross(n, u)
            float vX = nY * uZ - nZ * uY;
            float vY = nZ * uX - nX * uZ;
            float vZ = nX * uY - nY * uX;

            float rollRad = (float)Math.toRadians(spec[6]) + phys.shardSpinRad[i] * 0.35F;
            float cR = Mth.cos(rollRad), sR = Mth.sin(rollRad);
            float ruX = uX * cR + vX * sR;
            float ruY = uY * cR + vY * sR;
            float ruZ = uZ * cR + vZ * sR;
            float rvX = -uX * sR + vX * cR;
            float rvY = -uY * sR + vY * cR;
            float rvZ = -uZ * sR + vZ * cR;

            float halfSize = spec[3] * (0.28F + 0.72F * Math.min(deploy, 1.08F));
            float halfThick = spec[4] * 0.5F * Math.min(deploy, 1.0F);
            int sides = (int)spec[5];
            float seed = (i + 0.37F) / (float)SHARD_LAYOUT.length;

            this.emitThickPolygonShard(
               cx, cy, cz,
               ruX, ruY, ruZ, rvX, rvY, rvZ, nX, nY, nZ,
               halfSize, halfThick, sides, POLY_RADII[i & 3],
               seed, 0.70F + 0.45F * combat, vis
            );

            // 向共享 ShadowProxy 写入躯干局部空间碎镜剪影四边形（支持多武器零冲突实时光影阴影）
            if (shadowSlot != null) {
               float sl = localLeft;
               float su = localUp;
               float sb = localBack;
               float sr = halfSize * 0.78F;
               ShadowProxy.INSTANCE.addQuadBodyLocal(
                  shadowSlot,
                  sl - sr, su - sr * 0.85F, sb,
                  sl + sr, su - sr * 0.65F, sb + 0.04F,
                  sl + sr * 0.85F, su + sr, sb + 0.02F,
                  sl - sr * 0.75F, su + sr * 0.90F, sb - 0.02F
               );
            }
         }
      }

      // 4. 拔刀空间震荡反馈：身侧水平扩张空间剪切涟漪环 + 一道短促斜向微缩空间刀痕（0.44s）
      if (waveP >= 0.0F && waveP < 1.0F) {
         float fade = (1.0F - waveP) * (1.0F - waveP);
         float waveR = 0.55F + waveP * 1.95F;
         float waveBand = 0.14F * (1.0F - waveP * 0.45F);
         this.emitHorizontalRippleRing(
            (float)baseX, (float)baseY + 1.08F, (float)baseZ,
            waveR, waveBand, 0.78F, 0.31F, 1.35F, fade * alphaScale
         );
         // 斜向微缩刀痕裂隙（35° 斜切展开）
         float slashLen = (0.45F + 1.25F * (float)Math.sin(Math.min(1.0F, waveP * 1.6F) * Math.PI * 0.5));
         float slashW = 0.085F * fade;
         float sx = (float)baseX + fwdX * 0.48F - leftX * 0.18F;
         float sy = (float)baseY + 1.24F;
         float sz = (float)baseZ + fwdZ * 0.48F - leftZ * 0.18F;
         this.emitBillboardStrip(
            sx, sy, sz,
            leftX * 0.82F, 0.57F, leftZ * 0.82F,
            -leftX * 0.57F, 0.82F, -leftZ * 0.57F,
            fwdX, 0.0F, fwdZ,
            slashW, slashLen, 0.82F, 0.63F, 1.55F, fade * alphaScale
         );
      }

      // 5. 纳刀合缝冷白封刃线（0.34s 极锐竖向合缝白金冷光）
      if (sealStr > 0.01F) {
         this.emitBillboardStrip(
            hubX + backX * 0.04F, hubY, hubZ + backZ * 0.04F,
            leftX, 0.0F, leftZ,
            0.0F, 1.0F, 0.0F,
            backX, 0.0F, backZ,
            0.055F * (0.4F + 0.6F * sealStr), 1.65F * (0.55F + 0.45F * sealStr),
            0.96F, 0.91F, 1.45F, sealStr * alphaScale
         );
      }
   }

   /** 构建 3D 立体双壁斜切日晷环（正反双面 + 内外厚壁，绝非单层纸片）。 */
   private void emit3dDialRing(
      float cx, float cy, float cz,
      float uX, float uY, float uZ,
      float vX, float vY, float vZ,
      float nX, float nY, float nZ,
      float radius, float halfWidth, float halfThick,
      float ringSeed, float energy, float alpha, float angleOffset
   ) {
      float rIn = Math.max(0.04F, radius - halfWidth);
      float rOut = radius + halfWidth;
      int segs = DIAL_SEGMENTS;
      for (int i = 0; i < segs; i++) {
         float t0 = (float)i / (float)segs;
         float t1 = (float)(i + 1) / (float)segs;
         float a0 = t0 * (float)(Math.PI * 2.0) + angleOffset;
         float a1 = t1 * (float)(Math.PI * 2.0) + angleOffset;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

         float d0x = uX * c0 + vX * s0, d0y = uY * c0 + vY * s0, d0z = uZ * c0 + vZ * s0;
         float d1x = uX * c1 + vX * s1, d1y = uY * c1 + vY * s1, d1z = uZ * c1 + vZ * s1;

         // 正面环带（+n * halfThick）
         float fi0x = cx + d0x * rIn + nX * halfThick, fi0y = cy + d0y * rIn + nY * halfThick, fi0z = cz + d0z * rIn + nZ * halfThick;
         float fo0x = cx + d0x * rOut + nX * halfThick, fo0y = cy + d0y * rOut + nY * halfThick, fo0z = cz + d0z * rOut + nZ * halfThick;
         float fo1x = cx + d1x * rOut + nX * halfThick, fo1y = cy + d1y * rOut + nY * halfThick, fo1z = cz + d1z * rOut + nZ * halfThick;
         float fi1x = cx + d1x * rIn + nX * halfThick, fi1y = cy + d1y * rIn + nY * halfThick, fi1z = cz + d1z * rIn + nZ * halfThick;
         emitQuad(this.dialBuf, fi0x, fi0y, fi0z, fo0x, fo0y, fo0z, fo1x, fo1y, fo1z, fi1x, fi1y, fi1z,
            t0, 0.0F, t0, 1.0F, t1, 1.0F, t1, 0.0F, nX, nY, nZ, 0.04F, ringSeed, energy, alpha);

         // 背面环带（-n * halfThick）
         float bi0x = cx + d0x * rIn - nX * halfThick, bi0y = cy + d0y * rIn - nY * halfThick, bi0z = cz + d0z * rIn - nZ * halfThick;
         float bo0x = cx + d0x * rOut - nX * halfThick, bo0y = cy + d0y * rOut - nY * halfThick, bo0z = cz + d0z * rOut - nZ * halfThick;
         float bo1x = cx + d1x * rOut - nX * halfThick, bo1y = cy + d1y * rOut - nY * halfThick, bo1z = cz + d1z * rOut - nZ * halfThick;
         float bi1x = cx + d1x * rIn - nX * halfThick, bi1y = cy + d1y * rIn - nY * halfThick, bi1z = cz + d1z * rIn - nZ * halfThick;
         emitQuad(this.dialBuf, bi1x, bi1y, bi1z, bo1x, bo1y, bo1z, bo0x, bo0y, bo0z, bi0x, bi0y, bi0z,
            t1, 0.0F, t1, 1.0F, t0, 1.0F, t0, 0.0F, -nX, -nY, -nZ, 0.04F, ringSeed, energy, alpha);

         // 外侧壁（赋予 3D 环真实侧视厚度）
         emitQuad(this.dialBuf, fo0x, fo0y, fo0z, bo0x, bo0y, bo0z, bo1x, bo1y, bo1z, fo1x, fo1y, fo1z,
            t0, 0.0F, t0, 1.0F, t1, 1.0F, t1, 0.0F, d0x, d0y, d0z, 0.04F, ringSeed, energy, alpha);
      }
      this.hasDial = true;
   }

   /** 构建带斜切厚晶侧壁的不规则多面体破碎空间镜片（正面折射面 + 背面折射面 + 一圈柯西色散切壁）。 */
   private void emitThickPolygonShard(
      float cx, float cy, float cz,
      float uX, float uY, float uZ,
      float vX, float vY, float vZ,
      float nX, float nY, float nZ,
      float halfSize, float halfThick, int sides, float[] radiiProfile,
      float seed, float energy, float alpha
   ) {
      int n = Math.max(5, Math.min(6, sides));
      float bevelShrink = 0.89F;
      for (int i = 0; i < n; i++) {
         float ang = (float)(i * Math.PI * 2.0 / n) + seed * 1.1F;
         float r = halfSize * radiiProfile[i % radiiProfile.length];
         float lx = Mth.cos(ang) * r;
         float ly = Mth.sin(ang) * r;
         this.polyFrontX[i] = cx + uX * lx * bevelShrink + vX * ly * bevelShrink + nX * halfThick;
         this.polyFrontY[i] = cy + uY * lx * bevelShrink + vY * ly * bevelShrink + nY * halfThick;
         this.polyFrontZ[i] = cz + uZ * lx * bevelShrink + vZ * ly * bevelShrink + nZ * halfThick;

         this.polyBackX[i] = cx + uX * lx + vX * ly - nX * halfThick;
         this.polyBackY[i] = cy + uY * lx + vY * ly - nY * halfThick;
         this.polyBackZ[i] = cz + uZ * lx + vZ * ly - nZ * halfThick;

         this.polyU[i] = 0.5F + (lx / (halfSize * 2.4F));
         this.polyV[i] = 0.5F + (ly / (halfSize * 2.4F));
      }

      // 1. 正面多边形（partKind = 0.25）
      float fCx = cx + nX * halfThick, fCy = cy + nY * halfThick, fCz = cz + nZ * halfThick;
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         emitTri(this.shardBuf,
            fCx, fCy, fCz, 0.5F, 0.5F,
            this.polyFrontX[i], this.polyFrontY[i], this.polyFrontZ[i], this.polyU[i], this.polyV[i],
            this.polyFrontX[j], this.polyFrontY[j], this.polyFrontZ[j], this.polyU[j], this.polyV[j],
            nX, nY, nZ, 0.25F, seed, energy, alpha);
      }

      // 2. 背面多边形（partKind = 0.25，法线反转，任意角度零单面透穿）
      float bCx = cx - nX * halfThick, bCy = cy - nY * halfThick, bCz = cz - nZ * halfThick;
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         emitTri(this.shardBuf,
            bCx, bCy, bCz, 0.5F, 0.5F,
            this.polyBackX[j], this.polyBackY[j], this.polyBackZ[j], this.polyU[j], this.polyV[j],
            this.polyBackX[i], this.polyBackY[i], this.polyBackZ[i], this.polyU[i], this.polyV[i],
            -nX, -nY, -nZ, 0.25F, seed, energy, alpha);
      }

      // 3. 斜切厚晶侧壁（partKind = 0.50，呈现强烈柯西色散玻璃棱边）
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         float midAng = (float)((i + 0.5) * Math.PI * 2.0 / n) + seed * 1.1F;
         float edgeNX = (uX * Mth.cos(midAng) + vX * Mth.sin(midAng)) * 0.88F + nX * 0.47F;
         float edgeNY = (uY * Mth.cos(midAng) + vY * Mth.sin(midAng)) * 0.88F + nY * 0.47F;
         float edgeNZ = (uZ * Mth.cos(midAng) + vZ * Mth.sin(midAng)) * 0.88F + nZ * 0.47F;
         float t0 = (float)i / (float)n;
         float t1 = (float)(i + 1) / (float)n;
         emitQuad(this.shardBuf,
            this.polyFrontX[i], this.polyFrontY[i], this.polyFrontZ[i],
            this.polyBackX[i], this.polyBackY[i], this.polyBackZ[i],
            this.polyBackX[j], this.polyBackY[j], this.polyBackZ[j],
            this.polyFrontX[j], this.polyFrontY[j], this.polyFrontZ[j],
            t0, 0.0F, t0, 1.0F, t1, 1.0F, t1, 0.0F,
            edgeNX, edgeNY, edgeNZ, 0.50F, seed, energy, alpha);
      }
      this.hasShards = true;
   }

   private void emitHorizontalRippleRing(
      float cx, float cy, float cz, float radius, float halfBand, float partKind, float seed, float energy, float alpha
   ) {
      int segs = 40;
      float rIn = Math.max(0.05F, radius - halfBand);
      float rOut = radius + halfBand;
      for (int i = 0; i < segs; i++) {
         float t0 = (float)i / (float)segs;
         float t1 = (float)(i + 1) / (float)segs;
         float a0 = t0 * (float)(Math.PI * 2.0);
         float a1 = t1 * (float)(Math.PI * 2.0);
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
         emitQuad(this.pulseBuf,
            cx + c0 * rIn, cy, cz + s0 * rIn,
            cx + c0 * rOut, cy, cz + s0 * rOut,
            cx + c1 * rOut, cy, cz + s1 * rOut,
            cx + c1 * rIn, cy, cz + s1 * rIn,
            t0, 0.0F, t0, 1.0F, t1, 1.0F, t1, 0.0F,
            0.0F, 1.0F, 0.0F, partKind, seed, energy, alpha);
      }
      this.hasPulse = true;
   }

   private void emitBillboardStrip(
      float cx, float cy, float cz,
      float uX, float uY, float uZ,
      float vX, float vY, float vZ,
      float nX, float nY, float nZ,
      float halfW, float halfH, float partKind, float seed, float energy, float alpha
   ) {
      float x0 = cx - uX * halfW - vX * halfH, y0 = cy - uY * halfW - vY * halfH, z0 = cz - uZ * halfW - vZ * halfH;
      float x1 = cx + uX * halfW - vX * halfH, y1 = cy + uY * halfW - vY * halfH, z1 = cz + uZ * halfW - vZ * halfH;
      float x2 = cx + uX * halfW + vX * halfH, y2 = cy + uY * halfW + vY * halfH, z2 = cz + uZ * halfW + vZ * halfH;
      float x3 = cx - uX * halfW + vX * halfH, y3 = cy - uY * halfW + vY * halfH, z3 = cz - uZ * halfW + vZ * halfH;
      emitQuad(this.pulseBuf, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
         0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, nX, nY, nZ, partKind, seed, energy, alpha);
      this.hasPulse = true;
   }

   private static void emitQuad(
      BufferBuilder buf,
      float x0, float y0, float z0, float x1, float y1, float z1,
      float x2, float y2, float z2, float x3, float y3, float z3,
      float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3,
      float nx, float ny, float nz,
      float partKind, float seed, float energy, float alpha
   ) {
      emitTri(buf, x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2, nx, ny, nz, partKind, seed, energy, alpha);
      emitTri(buf, x0, y0, z0, u0, v0, x2, y2, z2, u2, v2, x3, y3, z3, u3, v3, nx, ny, nz, partKind, seed, energy, alpha);
   }

   private static void emitTri(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float nx, float ny, float nz,
      float partKind, float seed, float energy, float alpha
   ) {
      int r = Mth.clamp(Math.round(partKind * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(seed * 255.0F), 0, 255);
      int b = Mth.clamp(Math.round(Mth.clamp(energy * 0.5F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int a = Mth.clamp(Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F), 0, 255);
      buf.vertex(x0, y0, z0).color(r, g, b, a).uv(u0, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(nx, ny, nz).endVertex();
      buf.vertex(x1, y1, z1).color(r, g, b, a).uv(u1, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(nx, ny, nz).endVertex();
      buf.vertex(x2, y2, z2).color(r, g, b, a).uv(u2, v2).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(nx, ny, nz).endVertex();
   }

   public boolean uploadFrame() {
      try {
         this.hasDial = uploadBuffer(this.dialBuf, true, 0);
         this.hasShards = uploadBuffer(this.shardBuf, true, 1);
         this.hasPulse = uploadBuffer(this.pulseBuf, true, 2);
         return this.hasDial || this.hasShards || this.hasPulse;
      } finally {
         discardQuiet(this.dialBuf);
         discardQuiet(this.shardBuf);
         discardQuiet(this.pulseBuf);
         this.building = false;
      }
   }

   private boolean uploadBuffer(BufferBuilder builder, boolean keep, int slot) {
      if (!builder.building()) {
         return false;
      }
      BufferBuilder.RenderedBuffer rb = builder.endOrDiscardIfEmpty();
      if (rb == null) {
         return false;
      }
      if (!keep) {
         rb.release();
         return false;
      }
      VertexBuffer target = (slot == 0) ? this.dialVbo : (slot == 1 ? this.shardVbo : this.pulseVbo);
      if (target == null) {
         target = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         if (slot == 0) {
            this.dialVbo = target;
         } else if (slot == 1) {
            this.shardVbo = target;
         } else {
            this.pulseVbo = target;
         }
      }
      try {
         target.bind();
         target.upload(rb);
      } finally {
         VertexBuffer.unbind();
      }
      return true;
   }

   @Nullable public VertexBuffer dialVbo() { return this.hasDial ? this.dialVbo : null; }
   @Nullable public VertexBuffer shardVbo() { return this.hasShards ? this.shardVbo : null; }
   @Nullable public VertexBuffer pulseVbo() { return this.hasPulse ? this.pulseVbo : null; }

   public void destroy() {
      this.discardFrame();
      closeSafe(this.dialVbo);
      closeSafe(this.shardVbo);
      closeSafe(this.pulseVbo);
      this.dialVbo = null;
      this.shardVbo = null;
      this.pulseVbo = null;
   }

   private static void discardQuiet(BufferBuilder builder) {
      if (builder.building()) {
         BufferBuilder.RenderedBuffer stray = builder.endOrDiscardIfEmpty();
         if (stray != null) {
            stray.release();
         }
      }
   }

   private static void closeSafe(@Nullable VertexBuffer vbo) {
      if (vbo == null) {
         return;
      }
      if (RenderSystem.isOnRenderThread()) {
         vbo.close();
      } else {
         RenderSystem.recordRenderCall(vbo::close);
      }
   }
}
