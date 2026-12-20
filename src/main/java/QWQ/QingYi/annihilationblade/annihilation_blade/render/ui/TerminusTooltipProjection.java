package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 交互式黑洞碎镜 Tooltip · 全链路坐标投影与蓝图扫描波唯一数学真相源（0-GC 纯静态工具类）。
 * <p>
 * 保证以下四大子系统在任意分辨率、GUI 缩放、轨道视角、微震屏与 3D 压按倾角下保持像素级同位：
 * <ol>
 *   <li><b>3D 悬浮文字与斜切微晶按钮投影</b>：与 {@code TerminusTooltipRenderer.applyFloatingText3DPose} 1:1 同构，
 *       彻底消灭「观星 / 蓝图」伴生微晶在拖拽旋转或压按倾斜时的点击漂移；</li>
 *   <li><b>黑洞规范空间（GL Y-up）↔ GUI 像素空间</b>：与 {@code TerminusCausalVfxRenderer} / {@code ab_tooltip_blackhole}
 *       1:1 同构（含纯享观星中心过渡 {@code gazeLerp} 与微震屏偏移 {@code shakeX/Y}）；</li>
 *   <li><b>蓝图扫描波局部显影</b>：与 {@code ab_tooltip_lib.glsl#abEvalBlueprintWave} 同源，令文字、编号与 CAD 线稿沿波前逐步显影；</li>
 *   <li><b>精确凸四边形包含检测</b>：支持任意旋转、切变、透视缩放后的斜切微晶按钮命中测试。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipProjection {
   public static final float MICRO_TAG_SLANT_GUI_PX = 2.8F;
   public static final float MICRO_TAG_TOP_OFFSET_Y = -0.5F;
   public static final float MICRO_TAG_BOT_OFFSET_Y = 10.5F;

   private static final float[] TMP_ORIGIN = new float[2];
   private static final float[] TMP_QUAD_PT = new float[2];

   private TerminusTooltipProjection() {
   }

   /**
    * 与 {@code ab_tooltip_lib.glsl#abEvalBlueprintWave} 波前中心 1:1 同步的平滑蓝图显影权重（0=虚空域, 1=蓝图域）。
    * CPU 侧略去高频随机抖动，避免文字与编号微标在扫描波边界发生逐帧闪烁。
    */
   public static float evalBlueprintWave(float uAxis, float blueprintMix, float scanEdge) {
      float bm = Mth.clamp(blueprintMix, 0.0F, 1.0F);
      if (bm <= 0.001F) {
         return 0.0F;
      }
      if (bm >= 0.999F && scanEdge <= 0.001F) {
         return 1.0F;
      }
      float front = bm * 1.16F - 0.08F;
      return 1.0F - smoothstep(front - 0.028F, front + 0.028F, uAxis);
   }

   /** 与 GLSL {@code abEvalBlueprintWave} 同步的波前锋线高亮能量（0..1），可用于扫描波掠过节点时点亮瞬间微闪。 */
   public static float evalBlueprintWaveFrontGlow(float uAxis, float blueprintMix, float scanEdge) {
      float bm = Mth.clamp(blueprintMix, 0.0F, 1.0F);
      float edge = Mth.clamp(scanEdge, 0.0F, 1.0F);
      if (bm <= 0.001F || edge <= 0.001F) {
         return 0.0F;
      }
      float front = bm * 1.16F - 0.08F;
      return (float)Math.exp(-Math.abs(uAxis - front) / 0.024F) * edge;
   }

   /**
    * 计算与 Z1 / Z1.5 GPU 渲染完全一致的黑洞事件视界实际 GUI 中心（含纯享观星插值与微震屏偏移）。
    */
   public static void evalBlackHoleGuiCenter(
      float fieldCenterX,
      float fieldCenterY,
      int guiWidth,
      int guiHeight,
      float panelOpacity,
      float shakeX,
      float shakeY,
      float[] outXY
   ) {
      float gazeLerp = 1.0F - Mth.clamp(panelOpacity, 0.0F, 1.0F);
      float cx = Mth.lerp(gazeLerp, fieldCenterX, guiWidth * 0.5F) + shakeX;
      float cy = Mth.lerp(gazeLerp, fieldCenterY, guiHeight * 0.5F) + shakeY;
      outXY[0] = cx;
      outXY[1] = cy;
   }

   /** 将黑洞中心归一化平面坐标（GL Y-up，单位 1.0 = clusterRadius）投影到屏幕 GUI 像素坐标（Y-down）。 */
   public static void normToGui(
      float nx,
      float ny,
      float bhGuiCx,
      float bhGuiCy,
      float clusterRadius,
      float[] outGuiXY
   ) {
      outGuiXY[0] = bhGuiCx + nx * clusterRadius;
      outGuiXY[1] = bhGuiCy - ny * clusterRadius;
   }

   /** 将屏幕 GUI 像素坐标（Y-down）反投影为黑洞中心归一化平面坐标（GL Y-up）。 */
   public static void guiToNorm(
      float guiX,
      float guiY,
      float bhGuiCx,
      float bhGuiCy,
      float clusterRadius,
      float[] outNormXY
   ) {
      float invR = 1.0F / Math.max(clusterRadius, 8.0F);
      outNormXY[0] = (guiX - bhGuiCx) * invR;
      outNormXY[1] = -(guiY - bhGuiCy) * invR;
   }

   /**
    * 将处于碎镜悬浮文字局部坐标系中的点 {@code (localX, localY)}，按与 {@code applyFloatingText3DPose}
    * 100% 相同的 3D 视差原点、切变缩放矩阵、平面旋转与微震屏偏移，精确映射至屏幕 GUI 坐标。
    * <p>
    * 注意：与 JOML 列主序矩阵（{@code m00=sx, m10=shear*sx, m01=shear*sy, m11=sy}）与
    * {@code PoseStack.translate -> mulPose(ZP) -> mulPoseMatrix(shear)} 严格数学等价。
    */
   public static void projectFloatingTextLocalPoint(
      TerminusShardField.Shard s,
      float floatLiftZ,
      float extraScale,
      float localX,
      float localY,
      float shakeX,
      float shakeY,
      float[] outGuiXY
   ) {
      s.projectLocalPoint3D(0.0F, 0.0F, floatLiftZ, TMP_ORIGIN);
      float originX = s.curX + TMP_ORIGIN[0] + shakeX;
      float originY = s.curY + TMP_ORIGIN[1] + shakeY;

      float persp = TerminusShardField.PERSPECTIVE_FOCAL_GUI
         / Math.max(90.0F, TerminusShardField.PERSPECTIVE_FOCAL_GUI - (s.liftZ + floatLiftZ));
      float foreshortenX = Mth.clamp(Mth.cos(s.tiltY * 0.80F), 0.84F, 1.0F);
      float foreshortenY = Mth.clamp(Mth.cos(s.tiltX * 0.80F), 0.84F, 1.0F);
      float sx = s.curScale * extraScale * persp * foreshortenX;
      float sy = s.curScale * extraScale * persp * foreshortenY;
      float shearXY = Mth.clamp(s.tiltX * s.tiltY * 0.35F, -0.06F, 0.06F);

      float tx;
      float ty;
      if (Math.abs(shearXY) > 0.002F) {
         tx = sx * (localX + shearXY * localY);
         ty = sy * (shearXY * localX + localY);
      } else {
         tx = sx * localX;
         ty = sy * localY;
      }

      if (Math.abs(s.curRotRad) > 0.002F) {
         float cosR = (float)Math.cos(s.curRotRad);
         float sinR = (float)Math.sin(s.curRotRad);
         outGuiXY[0] = originX + (tx * cosR - ty * sinR);
         outGuiXY[1] = originY + (tx * sinR + ty * cosR);
      } else {
         outGuiXY[0] = originX + tx;
         outGuiXY[1] = originY + ty;
      }
   }

   /**
    * 精确投影与 {@code drawCrystalMicroTag} 1:1 对应的斜切平行四边形 4 顶点到屏幕 GUI 坐标，
    * 供「观星 / 蓝图」伴生微晶按钮注册像素级精确点击区。
    */
   public static void projectSlantedMicroTagQuad(
      TerminusShardField.Shard titleShard,
      float floatLiftZ,
      float tagX,
      float tagY,
      float tagW,
      float shakeX,
      float shakeY,
      float[] outQuadX,
      float[] outQuadY
   ) {
      float slant = MICRO_TAG_SLANT_GUI_PX;
      float lx0 = tagX + slant;
      float lx1 = tagX + tagW + slant * 0.55F;
      float lx2 = tagX + tagW - slant;
      float lx3 = tagX - slant * 0.55F;
      float ly0 = tagY + MICRO_TAG_TOP_OFFSET_Y;
      float ly1 = tagY + MICRO_TAG_BOT_OFFSET_Y;

      float[] tmp = TMP_QUAD_PT;
      projectFloatingTextLocalPoint(titleShard, floatLiftZ, 1.0F, lx0, ly0, shakeX, shakeY, tmp);
      outQuadX[0] = tmp[0]; outQuadY[0] = tmp[1];
      projectFloatingTextLocalPoint(titleShard, floatLiftZ, 1.0F, lx1, ly0, shakeX, shakeY, tmp);
      outQuadX[1] = tmp[0]; outQuadY[1] = tmp[1];
      projectFloatingTextLocalPoint(titleShard, floatLiftZ, 1.0F, lx2, ly1, shakeX, shakeY, tmp);
      outQuadX[2] = tmp[0]; outQuadY[2] = tmp[1];
      projectFloatingTextLocalPoint(titleShard, floatLiftZ, 1.0F, lx3, ly1, shakeX, shakeY, tmp);
      outQuadX[3] = tmp[0]; outQuadY[3] = tmp[1];
   }

   /** 绕序无关的精确凸四边形包含判定（支持像素级外扩容差 {@code padPx}）。 */
   public static boolean pointInConvexQuad(float px, float py, float[] qx, float[] qy, float padPx) {
      float area2 = 0.0F;
      for (int i = 0; i < 4; i++) {
         int j = (i + 1) & 3;
         area2 += qx[i] * qy[j] - qx[j] * qy[i];
      }
      if (Math.abs(area2) < 1.0E-3F) {
         return false;
      }
      float sign = area2 >= 0.0F ? 1.0F : -1.0F;
      for (int i = 0; i < 4; i++) {
         int j = (i + 1) & 3;
         float ex = qx[j] - qx[i];
         float ey = qy[j] - qy[i];
         float eLen = Math.max(1.0E-4F, Mth.sqrt(ex * ex + ey * ey));
         float cross = (ex * (py - qy[i]) - ey * (px - qx[i])) * sign;
         if (cross < -padPx * eLen) {
            return false;
         }
      }
      return true;
   }

   /** 点到 2D 线段的最短距离。 */
   public static float distPointToSegment(float px, float py, float ax, float ay, float bx, float by) {
      float bax = bx - ax;
      float bay = by - ay;
      float pax = px - ax;
      float pay = py - ay;
      float baLen2 = Math.max(bax * bax + bay * bay, 1.0E-6F);
      float h = Mth.clamp((pax * bax + pay * bay) / baLen2, 0.0F, 1.0F);
      float dx = pax - bax * h;
      float dy = pay - bay * h;
      return Mth.sqrt(dx * dx + dy * dy);
   }

   public static float smoothstep(float edge0, float edge1, float x) {
      if (Math.abs(edge1 - edge0) < 1.0E-6F) {
         return x >= edge1 ? 1.0F : 0.0F;
      }
      float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
