package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.gui.NightfallGuiItemFboPass;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/**
 * 魔龙夜陨物品图标（{@code item_blade}/{@code item_bladens}/{@code item_damaged}）本体直挂特效网格构建器。
 * <p>
 * 直接在 {@code item_blade} 局部 OBJ 坐标系中同步构建分层特效：
 * <ol>
 *   <li><b>后景刀鞘暗芯空间裂纹（{@code Z = +4.46}）与束带 3D 斜套古龙封印环（{@code Z = +4.48 / +11.20}）</b>；</li>
 *   <li><b>前景主刀独立轮廓 SDF 全轮廓液态流焰（{@code Z = +13.78} 刀背衬底 + {@code Z = +27.88} 贴刃核线与轻度内灼）</b>，
 *       完整包覆柄首冠角、握柄、龙牙护手双翼、脊棘与刀尖；</li>
 *   <li><b>前景主刀分叉雷弧（{@code Z = +27.75}）与护手/刀锋四芒星闪（{@code Z = +27.85}）</b>；</li>
 *   <li><b>全图标联合轮廓 SDF 外围液态流焰、星尘/碎晶与 45° 外框内沿三态灼光</b>
 *       （GUI 下于 {@code durability.obj} 之后绘于 {@code Z = +5.35}，掉落物无耐久框时直绘于 {@code Z = +4.35}）。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallBladeItemAuraRenderer {
   private static final float SDF_QUAD_HALF = 116.0F;
   private static final float Z_OUTER_SDF_WORLD = 4.35F;
   private static final float Z_OUTER_SDF_GUI = 5.35F;
   private static final float Z_SHEATH_RIFT = 4.46F;
   private static final float Z_RING_BACK = 4.48F;
   private static final float Z_RING_FRONT = 11.20F;
   private static final float Z_HERO_SDF_BACK = 13.78F;
   private static final float Z_LIGHTNING = 27.75F;
   private static final float Z_GLINT = 27.85F;
   private static final float Z_HERO_SDF_RIM = 27.88F;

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

   // 沿主刀真实弧线采样（供前景分叉雷弧路径使用）
   private static final float[][] STATIONS = {
      { 0.00F, -73.0F,  71.8F, -67.6F,  76.9F },
      { 0.08F, -61.5F,  59.7F, -55.9F,  65.1F },
      { 0.17F, -50.2F,  47.5F, -44.8F,  52.6F },
      { 0.25F, -40.5F,  33.6F, -31.8F,  42.2F },
      { 0.33F, -29.0F,  21.8F, -20.5F,  30.0F },
      { 0.42F, -17.3F,   9.9F, -10.2F,  16.7F },
      { 0.50F,  -5.7F,  -2.1F,   2.2F,   5.6F },
      { 0.58F,   5.8F, -14.1F,  13.3F,  -6.8F },
      { 0.67F,  17.4F, -26.0F,  24.3F, -19.3F },
      { 0.75F,  29.6F, -37.3F,  36.1F, -31.1F },
      { 0.83F,  41.9F, -48.6F,  48.6F, -42.2F },
      { 0.92F,  55.9F, -58.2F,  60.9F, -53.4F },
      { 1.00F,  69.3F, -68.4F,  73.9F, -64.0F },
      { 1.05F,  76.2F, -74.4F,  78.8F, -71.6F }
   };

   private NightfallBladeItemAuraRenderer() {
   }

   /**
    * 将刀鞘封印环/裂纹、前景主刀独立轮廓 SDF 流焰、雷弧与星芒写入当前 {@code item_blade} 矩阵栈。
    *
    * @param damaged         {@code true} 时在断刀断裂口处截断主刀特效
    * @param hasSheath       {@code true} 时绘制后景刀鞘封印环与空间裂纹
    * @param includeOuterRim {@code true} 时同步绘制全图标联合轮廓外焰（用于无耐久框的掉落物与展示框）
    */
   public static void emitItemAura(
      VertexConsumer consumer,
      PoseStack poseStack,
      boolean damaged,
      boolean hasSheath,
      boolean includeOuterRim
   ) {
      Matrix4f pose = poseStack.last().pose();

      // 0. 无耐久框上下文（掉落物/展示框）直接绘制全图标外轮廓液态流焰
      if (includeOuterRim) {
         emitFullSdfQuad(consumer, pose, Z_OUTER_SDF_WORLD, 0.08F, 0.17F, 1.02F, 1.0F);
      }

      // 1. 后景刀鞘特效（仅 item_blade / item_damaged）：束带 3D 斜套古龙封印环；GUI 离屏捕获跳过外溢裂纹以保持轮廓整洁
      if (hasSheath) {
         if (!NightfallGuiItemFboPass.isCapturing()) {
            emitSheathSpatialRift(consumer, pose, -38.0F, -37.0F, 30.0F, 15.0F, 0, 0, 0.23F, 0.86F, 0.90F);
            emitSheathSpatialRift(consumer, pose, 52.5F, 45.5F, 21.5F, 12.5F, 1, 1, 0.71F, 0.80F, 0.86F);
         }
         emitSheathSealRing(consumer, pose, 27.0F, 23.8F, 23.5F, 9.4F, 0.31F, 0.88F, 0.90F);
      }

      // 2. 前景主刀独立轮廓 SDF 液态龙炎（在 GUI 离屏 FBO 捕获期跳过带透明烟底的外壳以保持轮廓掩码清晰）
      if (!NightfallGuiItemFboPass.isCapturing()) {
         emitFullSdfQuad(consumer, pose, Z_HERO_SDF_BACK, 0.94F, 0.20F, 0.96F, 0.95F);
      }

      // 3. 前置纤细游走龙雷弧（保留黑曜刀腹与铭文暗面反差）
      int boltStart = 3;
      int boltEnd = damaged ? 6 : 12;
      emitLightningStrip(consumer, pose, boltStart, boltEnd, -1.3F, 2.5F, 0.17F, 0.48F, 0.68F);
      emitLightningStrip(consumer, pose, boltStart + 1, boltEnd, 1.0F, 1.9F, 0.68F, 0.36F, 0.52F);

      // 4. 前置护手主晶与刃锋寒芒四芒星闪
      emitStarGlint(consumer, pose, -31.5F, 33.0F, 12.0F, 0.12F, 0.62F, 0.74F);
      if (damaged) {
         emitStarGlint(consumer, pose, -1.5F, 2.0F, 11.5F, 0.54F, 0.66F, 0.76F);
      } else {
         emitStarGlint(consumer, pose, 16.5F, -24.5F, 9.8F, 0.42F, 0.56F, 0.68F);
         emitStarGlint(consumer, pose, 68.5F, -67.2F, 8.6F, 0.79F, 0.52F, 0.64F);
      }

      // 5. 前置主刀窄轮廓高能核线与刃沿内灼（Z=+27.88，仅沿主刀轮廓勾亮不盖铭文）
      emitFullSdfQuad(consumer, pose, Z_HERO_SDF_RIM, 0.94F, 0.82F, 0.72F, 0.80F);
   }

   /**
    * 在 GUI 耐久外框（{@code durability.obj}）绘制完毕后调用：于 {@code Z = +5.35} 绘制全图标联合轮廓
    * SDF 液态流焰、悬浮星尘/碎晶与 45° 外框内沿三态灼光（受前景主刀与刀鞘深度遮挡，自然融化外框边沿）。
    */
   public static void emitOuterSilhouetteRim(VertexConsumer consumer, PoseStack poseStack) {
      Matrix4f pose = poseStack.last().pose();
      emitFullSdfQuad(consumer, pose, Z_OUTER_SDF_GUI, 0.08F, 0.17F, 1.06F, 1.0F);
   }

   /** 根据图标变体返回对应 SDF 通道编码（0=item_blade, 1=item_bladens, 2=item_damaged）。 */
   public static int resolveVariantCode(boolean damaged, boolean hasSheath) {
      if (damaged) {
         return 2;
      }
      return hasSheath ? 0 : 1;
   }

   private static void emitFullSdfQuad(
      VertexConsumer vc,
      Matrix4f pose,
      float z,
      float mode,
      float aux,
      float power,
      float alpha
   ) {
      float h = SDF_QUAD_HALF;
      // UV 与 nf_icon_sdf.png 像素坐标一致：u 随 +X 递增，v 随 -Y 递增（顶部 v=0 对应 y=+116）
      putQuad(
         vc, pose,
         -h,  h, z, 0.0F, 0.0F,
          h,  h, z, 1.0F, 0.0F,
          h, -h, z, 1.0F, 1.0F,
         -h, -h, z, 0.0F, 1.0F,
         mode, aux, power, alpha
      );
   }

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
      float mx = SNX * majorRadius;
      float my = SNY * majorRadius;
      float ax = STX * minorRadius;
      float ay = STY * minorRadius;

      putQuad(
         vc, pose,
         cx - mx + ax, cy - my + ay, Z_RING_BACK, 0.0F, 0.0F,
         cx + mx + ax, cy + my + ay, Z_RING_BACK, 1.0F, 0.0F,
         cx + mx,      cy + my,      Z_RING_BACK, 1.0F, 0.5F,
         cx - mx,      cy - my,      Z_RING_BACK, 0.0F, 0.5F,
         0.65F, seed, power * 0.82F, alpha * 0.88F
      );
      putQuad(
         vc, pose,
         cx - mx,      cy - my,      Z_RING_FRONT, 0.0F, 0.5F,
         cx + mx,      cy + my,      Z_RING_FRONT, 1.0F, 0.5F,
         cx + mx - ax, cy + my - ay, Z_RING_FRONT, 1.0F, 1.0F,
         cx - mx - ax, cy - my - ay, Z_RING_FRONT, 0.0F, 1.0F,
         0.65F, seed, power, alpha
      );
   }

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
         0.81F, seed, power, alpha
      );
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
            0.28F, seed, power, alpha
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
         0.47F, seed, power, alpha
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
