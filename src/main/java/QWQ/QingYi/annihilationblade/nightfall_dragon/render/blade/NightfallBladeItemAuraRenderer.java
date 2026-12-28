package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/**
 * 魔龙夜陨物品图标（{@code item_blade}/{@code item_bladens}/{@code item_damaged}）本体直挂特效网格构建器。
 * <p>
 * 直接在 {@code item_blade} 局部 OBJ 坐标系中同步构建前景主刀与后景刀鞘的分层特效：
 * <ol>
 *   <li><b>后景刀鞘暗芯空间裂纹（{@code Z = +4.46}）</b>：贴刀鞘左下尾翼与右上鞘口外缘的暗芯空间裂口，位于底板前、刀鞘后；</li>
 *   <li><b>后景刀鞘束带 3D 斜套古龙封印环（后半弧 {@code Z = +4.48} / 前半弧 {@code Z = +11.20}）</b>：
 *       环绕右上束带宝石微旋的椭圆透视封印环，后半弧隐于鞘后、前半弧掠过鞘前且压于前景主刀之下；</li>
 *   <li><b>前景主刀贴刃外焰（{@code Z = +13.70}）</b>：位于后景刀鞘与前景主刀之间，受主刀深度自然遮挡；</li>
 *   <li><b>前景主刀分叉雷弧（{@code Z = +27.75}）与护手/刀锋四芒星闪（{@code Z = +27.85}）</b>。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallBladeItemAuraRenderer {
   private static final float Z_SHEATH_RIFT = 4.46F;
   private static final float Z_RING_BACK = 4.48F;
   private static final float Z_RING_FRONT = 11.20F;
   private static final float Z_FLAME = 13.70F;
   private static final float Z_LIGHTNING = 27.75F;
   private static final float Z_GLINT = 27.85F;

   // 前景主刀轴向 (-46°) 与法向（+N 指向右上逆鳞侧，-N 指向左下 11% 寒锋刃口侧）
   private static final float NX = 0.71934F;
   private static final float NY = 0.69466F;
   private static final float TX = 0.69466F;
   private static final float TY = -0.71934F;

   // 后景刀鞘轴向 (+44°，尾 -> 鞘口) 与垂直法向（左上垂直鞘身）
   private static final float STX = 0.71934F;
   private static final float STY = 0.69466F;
   private static final float SNX = -0.69466F;
   private static final float SNY = 0.71934F;

   // 沿主刀真实弧线平滑采样（护手处贴主轴根部外展，龙牙护手自然破焰而出）
   // {t, edgeX, edgeY, spineX, spineY, edgeFlare, spineFlare}
   private static final float[][] STATIONS = {
      { 0.00F, -73.0F,  71.8F, -67.6F,  76.9F,  3.2F,  3.0F },
      { 0.08F, -61.5F,  59.7F, -55.9F,  65.1F,  4.0F,  3.6F },
      { 0.17F, -50.2F,  47.5F, -44.8F,  52.6F,  5.2F,  4.8F },
      { 0.25F, -40.5F,  33.6F, -31.8F,  42.2F,  9.2F,  8.6F },
      { 0.33F, -29.0F,  21.8F, -20.5F,  30.0F, 11.5F, 10.2F },
      { 0.42F, -17.3F,   9.9F, -10.2F,  16.7F, 13.8F, 11.4F },
      { 0.50F,  -5.7F,  -2.1F,   2.2F,   5.6F, 15.0F, 12.2F },
      { 0.58F,   5.8F, -14.1F,  13.3F,  -6.8F, 15.6F, 12.6F },
      { 0.67F,  17.4F, -26.0F,  24.3F, -19.3F, 15.2F, 12.2F },
      { 0.75F,  29.6F, -37.3F,  36.1F, -31.1F, 14.4F, 11.6F },
      { 0.83F,  41.9F, -48.6F,  48.6F, -42.2F, 13.2F, 10.8F },
      { 0.92F,  55.9F, -58.2F,  60.9F, -53.4F, 11.2F,  9.2F },
      { 1.00F,  69.3F, -68.4F,  73.9F, -64.0F,  8.4F,  7.0F },
      { 1.05F,  76.2F, -74.4F,  78.8F, -71.6F,  4.2F,  3.5F }
   };

   private NightfallBladeItemAuraRenderer() {
   }

   /**
    * 将刀鞘封印环/空间裂纹与前景主刀龙炎/雷弧/星芒写入当前 {@code item_blade} 矩阵栈。
    *
    * @param damaged   {@code true} 时在断刀断裂口（{@code t <= 0.50}）处截断并改为断口放电火花
    * @param hasSheath {@code true} 时绘制后景刀鞘束带微旋封印环与暗芯空间裂纹（{@code item_bladens} 跳过）
    */
   public static void emitItemAura(VertexConsumer consumer, PoseStack poseStack, boolean damaged, boolean hasSheath) {
      Matrix4f pose = poseStack.last().pose();
      int maxStation = damaged ? 6 : (STATIONS.length - 1);

      // 0. 后景刀鞘特效（仅 item_blade / item_damaged）：暗芯空间裂纹 + 束带 3D 斜套古龙封印环
      if (hasSheath) {
         // 左下鞘身侧翼暗芯空间撕裂细纹（2x2 左上格 0,0，沿 +44° 鞘身延展，位于鞘后不盖铭文）
         emitSheathSpatialRift(consumer, pose, -38.0F, -37.0F, 30.0F, 15.0F, 0, 0, 0.23F, 0.88F, 0.92F);
         // 右上鞘口暗芯空间残裂（2x2 右下格 1,1，紧贴出鞘口微启空间裂缝）
         emitSheathSpatialRift(consumer, pose, 52.5F, 45.5F, 21.5F, 12.5F, 1, 1, 0.71F, 0.82F, 0.88F);
         // 右上束带宝石处（精确对齐束带中心 27.0, 23.8）3D 透视斜套旋转封印环（前半弧 Z=+11.20 绕过鞘前，后半弧 Z=+4.48 隐入鞘后）
         emitSheathSealRing(consumer, pose, 27.0F, 23.8F, 23.5F, 9.4F, 0.31F, 0.90F, 0.92F);
      }

      // 1. 前景主刀左下刃口侧贴刃外焰（从护手根部起势，沿 11% 寒锋紧致外卷）
      emitFlameRibbon(consumer, pose, maxStation, true, 0.14F, 0.94F, 1.0F);
      // 2. 前景主刀右上逆鳞侧贴刃外焰（与刃口侧异相滚动）
      emitFlameRibbon(consumer, pose, maxStation, false, 0.61F, 0.84F, 0.94F);

      // 3. 前置分叉龙雷弧
      int boltStart = 3;
      int boltEnd = damaged ? 6 : 12;
      emitLightningStrip(consumer, pose, boltStart, boltEnd, -1.6F, 5.2F, 0.17F, 0.86F, 0.84F);
      emitLightningStrip(consumer, pose, boltStart + 1, boltEnd, 1.2F, 4.1F, 0.68F, 0.68F, 0.64F);

      // 4. 前置护手主晶与刃锋寒芒四芒星闪
      emitStarGlint(consumer, pose, -31.5F, 33.0F, 15.5F, 0.12F, 0.90F, 0.88F);
      if (damaged) {
         emitStarGlint(consumer, pose, -1.5F, 2.0F, 15.0F, 0.54F, 0.95F, 0.92F);
      } else {
         emitStarGlint(consumer, pose, 16.5F, -24.5F, 13.0F, 0.42F, 0.82F, 0.80F);
         emitStarGlint(consumer, pose, 68.5F, -67.2F, 11.0F, 0.79F, 0.76F, 0.76F);
      }
   }

   /** 在刀鞘束带处构建分前后半弧的 3D 斜套椭圆封印环，视觉上实现环体真实穿绕鞘身。 */
   private static void emitSheathSealRing(
      VertexConsumer vc,
      Matrix4f pose,
      float cx,
      float cy,
      float majorRadius,
      float minorRadius,
      float seed,
      float power,
      float alpha
   ) {
      // 长轴垂直于刀鞘 (SNX, SNY)，短轴沿刀鞘纵轴 (STX, STY) 压缩成透视椭圆
      float mx = SNX * majorRadius;
      float my = SNY * majorRadius;
      float ax = STX * minorRadius;
      float ay = STY * minorRadius;

      // 后半弧 (v: 0.0 -> 0.5，靠近鞘口上侧)：Z = +4.48 隐于刀鞘背后
      putQuad(
         vc, pose,
         cx - mx + ax, cy - my + ay, Z_RING_BACK, 0.0F, 0.0F,
         cx + mx + ax, cy + my + ay, Z_RING_BACK, 1.0F, 0.0F,
         cx + mx,      cy + my,      Z_RING_BACK, 1.0F, 0.5F,
         cx - mx,      cy - my,      Z_RING_BACK, 0.0F, 0.5F,
         0.72F, seed, power * 0.82F, alpha * 0.88F
      );
      // 前半弧 (v: 0.5 -> 1.0，掠过束带正前方)：Z = +11.20 绕过刀鞘正面且压于前景主刀之下
      putQuad(
         vc, pose,
         cx - mx,      cy - my,      Z_RING_FRONT, 0.0F, 0.5F,
         cx + mx,      cy + my,      Z_RING_FRONT, 1.0F, 0.5F,
         cx + mx - ax, cy + my - ay, Z_RING_FRONT, 1.0F, 1.0F,
         cx - mx - ax, cy - my - ay, Z_RING_FRONT, 0.0F, 1.0F,
         0.72F, seed, power, alpha
      );
   }

   /** 沿后景刀鞘纵轴摆放 2x2 图集单格暗芯空间裂纹面片（位于底板前、刀鞘背后）。 */
   private static void emitSheathSpatialRift(
      VertexConsumer vc,
      Matrix4f pose,
      float cx,
      float cy,
      float halfLen,
      float halfWidth,
      int cellX,
      int cellY,
      float seed,
      float power,
      float alpha
   ) {
      float lx = STX * halfLen;
      float ly = STY * halfLen;
      float wx = SNX * halfWidth;
      float wy = SNY * halfWidth;

      float u0 = cellX * 0.5F + 0.008F;
      float u1 = (cellX + 1) * 0.5F - 0.008F;
      float v0 = cellY * 0.5F + 0.008F;
      float v1 = (cellY + 1) * 0.5F - 0.008F;

      putQuad(
         vc, pose,
         cx - lx - wx, cy - ly - wy, Z_SHEATH_RIFT, u0, v0,
         cx + lx - wx, cy + ly - wy, Z_SHEATH_RIFT, u1, v0,
         cx + lx + wx, cy + ly + wy, Z_SHEATH_RIFT, u1, v1,
         cx - lx + wx, cy - ly + wy, Z_SHEATH_RIFT, u0, v1,
         0.92F, seed, power, alpha
      );
   }

   private static void emitFlameRibbon(
      VertexConsumer vc,
      Matrix4f pose,
      int maxStation,
      boolean cuttingEdgeSide,
      float seed,
      float power,
      float alpha
   ) {
      float dirX = cuttingEdgeSide ? -NX : NX;
      float dirY = cuttingEdgeSide ? -NY : NY;
      float tEnd = STATIONS[maxStation][0];
      float invT = tEnd > 1.0E-4F ? (1.0F / tEnd) : 1.0F;

      for (int i = 0; i < maxStation; i++) {
         float[] a = STATIONS[i];
         float[] b = STATIONS[i + 1];

         float ax0 = (cuttingEdgeSide ? a[1] : a[3]) - dirX * 1.8F;
         float ay0 = (cuttingEdgeSide ? a[2] : a[4]) - dirY * 1.8F;
         float aFlare = cuttingEdgeSide ? a[5] : a[6];
         float ax1 = ax0 + dirX * (aFlare + 1.8F);
         float ay1 = ay0 + dirY * (aFlare + 1.8F);

         float bx0 = (cuttingEdgeSide ? b[1] : b[3]) - dirX * 1.8F;
         float by0 = (cuttingEdgeSide ? b[2] : b[4]) - dirY * 1.8F;
         float bFlare = cuttingEdgeSide ? b[5] : b[6];
         float bx1 = bx0 + dirX * (bFlare + 1.8F);
         float by1 = by0 + dirY * (bFlare + 1.8F);

         float uA = a[0] * invT;
         float uB = b[0] * invT;

         putQuad(
            vc, pose,
            ax0, ay0, Z_FLAME, uA, 0.0F,
            ax1, ay1, Z_FLAME, uA, 1.0F,
            bx1, by1, Z_FLAME, uB, 1.0F,
            bx0, by0, Z_FLAME, uB, 0.0F,
            0.12F, seed, power, alpha
         );
      }
   }

   private static void emitLightningStrip(
      VertexConsumer vc,
      Matrix4f pose,
      int startIdx,
      int endIdx,
      float lateralShift,
      float halfWidth,
      float seed,
      float power,
      float alpha
   ) {
      if (endIdx <= startIdx) {
         return;
      }
      float t0 = STATIONS[startIdx][0];
      float invSpan = 1.0F / Math.max(STATIONS[endIdx][0] - t0, 1.0E-4F);

      for (int i = startIdx; i < endIdx; i++) {
         float[] a = STATIONS[i];
         float[] b = STATIONS[i + 1];
         float amx = 0.5F * (a[1] + a[3]) + NX * lateralShift;
         float amy = 0.5F * (a[2] + a[4]) + NY * lateralShift;
         float bmx = 0.5F * (b[1] + b[3]) + NX * lateralShift;
         float bmy = 0.5F * (b[2] + b[4]) + NY * lateralShift;

         float uA = (a[0] - t0) * invSpan;
         float uB = (b[0] - t0) * invSpan;

         putQuad(
            vc, pose,
            amx - NX * halfWidth, amy - NY * halfWidth, Z_LIGHTNING, uA, 0.0F,
            amx + NX * halfWidth, amy + NY * halfWidth, Z_LIGHTNING, uA, 1.0F,
            bmx + NX * halfWidth, bmy + NY * halfWidth, Z_LIGHTNING, uB, 1.0F,
            bmx - NX * halfWidth, bmy - NY * halfWidth, Z_LIGHTNING, uB, 0.0F,
            0.32F, seed, power, alpha
         );
      }
   }

   private static void emitStarGlint(
      VertexConsumer vc,
      Matrix4f pose,
      float cx,
      float cy,
      float radius,
      float seed,
      float power,
      float alpha
   ) {
      float rx = TX * radius;
      float ry = TY * radius;
      float ux = NX * radius;
      float uy = NY * radius;

      putQuad(
         vc, pose,
         cx - rx - ux, cy - ry - uy, Z_GLINT, 0.0F, 0.0F,
         cx + rx - ux, cy + ry - uy, Z_GLINT, 1.0F, 0.0F,
         cx + rx + ux, cy + ry + uy, Z_GLINT, 1.0F, 1.0F,
         cx - rx + ux, cy - ry + uy, Z_GLINT, 0.0F, 1.0F,
         0.52F, seed, power, alpha
      );
   }

   private static void putQuad(
      VertexConsumer vc,
      Matrix4f pose,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float x3, float y3, float z3, float u3, float v3,
      float r, float g, float b, float a
   ) {
      vc.vertex(pose, x0, y0, z0).color(r, g, b, a).uv(u0, v0).endVertex();
      vc.vertex(pose, x1, y1, z1).color(r, g, b, a).uv(u1, v1).endVertex();
      vc.vertex(pose, x2, y2, z2).color(r, g, b, a).uv(u2, v2).endVertex();

      vc.vertex(pose, x0, y0, z0).color(r, g, b, a).uv(u0, v0).endVertex();
      vc.vertex(pose, x2, y2, z2).color(r, g, b, a).uv(u2, v2).endVertex();
      vc.vertex(pose, x3, y3, z3).color(r, g, b, a).uv(u3, v3).endVertex();
   }
}
