package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * 魔龙夜陨 Tooltip 3.0 边框外延结界与节点特效合批渲染器。
 * <p>
 * 按深度分为两段合批渲染（单着色器 {@code nf_tooltip_frame_fx}，预乘 Alpha 混合）：
 * <ul>
 *   <li>{@link #renderBack}：绘于石碑本体与金属框之前，构建巨型天穹日蚀古龙大圣环、
 *       底部倒悬黑曜古剑封诏剑尾、四角宽阔破框黑曜棱翼与残缺星轨法阵、翼根能量漩涡锚环
 *       （展开副碑时自动收束两碑中缝侧外延，并把天穹大圣环移至双碑中轴上方形成统一祭坛）；</li>
 *   <li>{@link #renderFront}：绘于精雕金属框与魔龙首之后、悬浮碑文之前，输出凌空拱起狂暴双股龙雷、
 *       双碑中缝共鸣桥接电弧、8 处宝石节点的长针八芒十字星芒，以及框外悬浮黑曜多面晶块与飞火星烬。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipFrameFxRenderer {
   // 着色器 R 通道六模式编码
   private static final float MODE_HALO = 0.00F;
   private static final float MODE_ARC = 0.16F;
   private static final float MODE_SPINE = 0.34F;
   private static final float MODE_BOLT = 0.54F;
   private static final float MODE_STAR = 0.74F;
   private static final float MODE_SHARD = 0.92F;

   // 从 nf_tooltip_frame_{main,detail}.png 实测提取的 8 处锚点 UV（与 nf_tooltip_stele.fsh toFrameUv 对应）
   private static final float UV_TL_X = 0.042F;
   private static final float UV_TL_Y = 0.066F;
   private static final float UV_TR_X = 0.959F;
   private static final float UV_TR_Y = 0.067F;
   private static final float UV_BL_X = 0.041F;
   private static final float UV_BL_Y = 0.959F;
   private static final float UV_BR_X = 0.959F;
   private static final float UV_BR_Y = 0.960F;
   private static final float UV_CROWN_X = 0.500F;
   private static final float UV_CROWN_MAIN_Y = 0.047F;
   private static final float UV_CROWN_DETAIL_Y = 0.053F;
   private static final float UV_CLAW_X = 0.500F;
   private static final float UV_CLAW_Y = 0.968F;
   private static final float UV_MIDL_X = 0.036F;
   private static final float UV_MIDR_X = 0.965F;
   private static final float UV_MID_Y = 0.355F;

   private NightfallTooltipFrameFxRenderer() {
   }

   /**
    * 计算某座石碑在展开副碑时的中缝边抑制编码（供 {@code nf_tooltip_stele.fsh} 的 {@code FormBlend.w} 使用）：
    * 返回 {@code -1.0} 表示右侧贴邻另一座碑，{@code +1.0} 表示左侧贴邻另一座碑，{@code 0.0} 表示单碑独立。
    */
   public static float computeSeamCode(boolean isMain, NightfallTooltipLayout.ComputedLayout layout, NightfallTooltipState state) {
      if (layout.narrow() || state.detailAnim() < 0.10F) {
         return 0.0F;
      }
      boolean detailOnLeft = layout.detailOnLeft();
      if (isMain) {
         return detailOnLeft ? 1.0F : -1.0F;
      }
      return detailOnLeft ? -1.0F : 1.0F;
   }

   /**
    * 碑后破框层：绘于石碑底片与金属框之前，包含巨型天穹日蚀古龙大圣环、底部倒悬黑曜剑尾、
    * 四角宽阔破框黑曜棱翼与残缺星轨法阵、翼根能量锚环。
    */
   public static void renderBack(
      GuiGraphics graphics,
      NightfallTooltipLayout.SteleRect box,
      boolean isMain,
      float alphaMul,
      NightfallTooltipLayout.ComputedLayout layout,
      NightfallTooltipState state
   ) {
      ShaderInstance shader = NightfallShaders.tooltipFrameFx;
      if (shader == null || alphaMul <= 0.01F) {
         return;
      }

      float sc = layout.scale();
      float time = state.elapsedSec();
      float kGold = state.kGold();
      float fPurp = state.fPurple();
      float formGrow = Mth.clamp(kGold * 0.55F + fPurp * 1.0F, 0.0F, 1.0F);
      float tierScale = isMain ? 1.0F : 0.74F;
      float tierAlpha = isMain ? 1.0F : 0.72F;

      float dualT = layout.narrow() ? 0.0F : smoothstep(0.05F, 0.55F, state.detailAnim());
      boolean leftIsSeam = dualT > 0.01F && (isMain ? layout.detailOnLeft() : !layout.detailOnLeft());
      boolean rightIsSeam = dualT > 0.01F && (isMain ? !layout.detailOnLeft() : layout.detailOnLeft());
      float leftOuterVis = leftIsSeam ? (1.0F - dualT) : 1.0F;
      float rightOuterVis = rightIsSeam ? (1.0F - dualT) : 1.0F;

      FrameAnchors a = computeAnchors(box, sc, isMain);

      bindShader(shader, isMain, alphaMul, state);
      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);

      // 1. 巨型天穹日蚀古龙大圣环（仅由主碑绘制；单碑居中于主碑顶冠，双碑展开时平滑过渡至双碑联合中轴形成大祭坛背环）
      if (isMain) {
         float haloCx = a.crownX;
         if (!layout.narrow() && dualT > 0.01F) {
            float pairCx = (layout.main().x() + layout.detail().x() + layout.detail().w()) * 0.5F;
            haloCx = Mth.lerp(dualT, a.crownX, pairCx);
         }
         float haloCy = box.y() + 58.0F * sc;
         float bigHaloR = (142.0F + 16.0F * formGrow + dualT * 24.0F) * sc;
         emitOrientedSquare(bb, mat, haloCx, haloCy, bigHaloR, -Mth.HALF_PI, MODE_HALO, 0.68F, 0.50F, 0.96F);
      }

      // 2. 顶冠近层对称星轨冠冕弧（与背后的天穹大圣环组成大环套小环的双重神圣层次）
      float crownArcR = (56.0F + 7.0F * formGrow) * sc * tierScale;
      emitOrientedSquare(bb, mat, a.crownX, a.crownY + 4.0F * sc, crownArcR, -Mth.HALF_PI, MODE_ARC, 0.80F, 0.85F, 0.94F * tierAlpha);
      emitOrientedSquare(bb, mat, a.crownX, a.crownY + 3.0F * sc, crownArcR * 0.76F, -Mth.HALF_PI, MODE_ARC, 0.58F, 0.15F, 0.74F * tierAlpha);

      // 3. 底部魔爪垂坠星轨法阵弧（衬托下方倒悬黑曜古剑剑尾）
      float clawArcR = (52.0F + 7.0F * formGrow) * sc * tierScale;
      emitOrientedSquare(bb, mat, a.clawX, a.clawY - 4.0F * sc, clawArcR, Mth.HALF_PI, MODE_ARC, 0.70F, 0.18F, 0.92F * tierAlpha);
      emitOrientedSquare(bb, mat, a.clawX, a.clawY - 2.0F * sc, clawArcR * 0.72F, Mth.HALF_PI, MODE_ARC, 0.48F, 0.82F, 0.72F * tierAlpha);

      // 4. 外角大型残缺古龙法阵星轨弧（主碑左上避让双龙圣环，双碑中缝随展开收束）
      float cornerArcR = (52.0F + 7.0F * formGrow) * sc * tierScale;
      if (!isMain && leftOuterVis > 0.04F) {
         emitOrientedSquare(bb, mat, a.tlX, a.tlY, cornerArcR * 0.92F, -Mth.PI * 0.75F, MODE_ARC, 0.34F, 0.82F, 0.84F * tierAlpha * leftOuterVis);
      }
      if (rightOuterVis > 0.04F) {
         emitOrientedSquare(bb, mat, a.trX, a.trY, cornerArcR, -Mth.PI * 0.25F, MODE_ARC, 0.36F, 0.18F, 0.92F * tierAlpha * rightOuterVis);
         emitOrientedSquare(bb, mat, a.brX, a.brY, cornerArcR, Mth.PI * 0.25F, MODE_ARC, 0.36F, 0.80F, 0.92F * tierAlpha * rightOuterVis);
      }
      if (leftOuterVis > 0.04F) {
         emitOrientedSquare(bb, mat, a.blX, a.blY, cornerArcR, Mth.PI * 0.75F, MODE_ARC, 0.36F, 0.20F, 0.92F * tierAlpha * leftOuterVis);
      }

      // 5. 底部倒悬黑曜古剑封诏底座（巨型中轴剑锋 + 对称护手龙翼副刃 + 外侧棘刃，重塑底边大剪影）
      float swordLen = (62.0F + 10.0F * formGrow) * sc * tierScale;
      float guardLen = (40.0F + 7.0F * formGrow) * sc * tierScale;
      float outerSpurLen = (26.0F + 5.0F * formGrow) * sc * tierScale;
      emitSpine(bb, mat, a.clawX, a.clawY - 4.0F * sc, Mth.HALF_PI, swordLen, 13.5F * sc * tierScale, 0.10F, 0.98F * tierAlpha);
      emitSpine(bb, mat, a.clawX - 11.0F * sc * tierScale, a.clawY - 2.0F * sc, Mth.HALF_PI + 0.56F, guardLen, 8.2F * sc * tierScale, 0.32F, 0.92F * tierAlpha);
      emitSpine(bb, mat, a.clawX + 11.0F * sc * tierScale, a.clawY - 2.0F * sc, Mth.HALF_PI - 0.56F, guardLen, 8.2F * sc * tierScale, 0.54F, 0.92F * tierAlpha);
      emitSpine(bb, mat, a.clawX - 20.0F * sc * tierScale, a.clawY - 1.0F * sc, Mth.HALF_PI + 0.96F, outerSpurLen, 5.2F * sc * tierScale, 0.72F, 0.82F * tierAlpha);
      emitSpine(bb, mat, a.clawX + 20.0F * sc * tierScale, a.clawY - 1.0F * sc, Mth.HALF_PI - 0.96F, outerSpurLen, 5.2F * sc * tierScale, 0.88F, 0.82F * tierAlpha);

      // 6. 顶冠中轴冠锋与两侧斜翼棘（从双角间笔直刺入天穹大圣环）
      float topMainLen = (34.0F + 6.0F * formGrow) * sc * tierScale;
      float topSideLen = (25.0F + 4.5F * formGrow) * sc * tierScale;
      emitSpine(bb, mat, a.crownX, a.crownY - 2.0F * sc, -Mth.HALF_PI, topMainLen, 8.6F * sc * tierScale, 0.22F, 0.94F * tierAlpha);
      emitSpine(bb, mat, a.crownX - 16.0F * sc * tierScale, a.crownY + 2.0F * sc, -Mth.HALF_PI - 0.62F, topSideLen, 5.8F * sc * tierScale, 0.48F, 0.86F * tierAlpha);
      emitSpine(bb, mat, a.crownX + 16.0F * sc * tierScale, a.crownY + 2.0F * sc, -Mth.HALF_PI + 0.62F, topSideLen, 5.8F * sc * tierScale, 0.76F, 0.86F * tierAlpha);

      // 7. 外角宽阔黑曜棱翼甲（巨型主棱翼刺穿外角星轨 + 对称龙角护棘）
      float diagLen = (50.0F + 9.0F * formGrow) * sc * tierScale;
      float subLen = diagLen * 0.64F;
      if (!isMain && leftOuterVis > 0.04F) {
         emitCornerArmorWings(bb, mat, a.tlX, a.tlY, -Mth.PI * 0.75F, diagLen * 0.88F, subLen * 0.88F, sc * tierScale, 0.14F, 0.88F * tierAlpha * leftOuterVis);
      }
      if (rightOuterVis > 0.04F) {
         emitCornerArmorWings(bb, mat, a.trX, a.trY, -Mth.PI * 0.25F, diagLen, subLen, sc * tierScale, 0.34F, 0.96F * tierAlpha * rightOuterVis);
         emitCornerArmorWings(bb, mat, a.brX, a.brY, Mth.PI * 0.25F, diagLen, subLen, sc * tierScale, 0.82F, 0.96F * tierAlpha * rightOuterVis);
      }
      if (leftOuterVis > 0.04F) {
         emitCornerArmorWings(bb, mat, a.blX, a.blY, Mth.PI * 0.75F, diagLen, subLen, sc * tierScale, 0.58F, 0.96F * tierAlpha * leftOuterVis);
      }

      // 8. 翼根外侧铆钉锚环半弧、宽黑曜翼座棘刃与漩涡能量爆发晕
      float confluenceR = (36.0F + 7.0F * formGrow) * sc * tierScale;
      float wingArcR = (36.0F + 6.0F * formGrow) * sc * tierScale;
      float wingSpineLen = (30.0F + 6.0F * formGrow) * sc * tierScale;
      float pulseB = 0.84F + 0.16F * Mth.sin(time * 2.8F);
      if (leftOuterVis > 0.04F) {
         float v = leftOuterVis * tierAlpha;
         emitOrientedSquare(bb, mat, a.midLX - 2.0F * sc, a.midLY, wingArcR, Mth.PI, MODE_ARC, 0.34F, 0.82F, 0.88F * v);
         emitSpine(bb, mat, a.midLX, a.midLY, Mth.PI - 0.42F, wingSpineLen, 6.2F * sc * tierScale, 0.42F, 0.92F * v);
         emitSpine(bb, mat, a.midLX, a.midLY, Mth.PI + 0.42F, wingSpineLen, 6.2F * sc * tierScale, 0.64F, 0.92F * v);
         emitOrientedSquare(bb, mat, a.midLX - 4.0F * sc, a.midLY, confluenceR, 0.0F, MODE_STAR, 0.60F, 0.20F, 0.86F * pulseB * v);
      }
      if (rightOuterVis > 0.04F) {
         float v = rightOuterVis * tierAlpha;
         emitOrientedSquare(bb, mat, a.midRX + 2.0F * sc, a.midRY, wingArcR, 0.0F, MODE_ARC, 0.34F, 0.18F, 0.88F * v);
         emitSpine(bb, mat, a.midRX, a.midRY, -0.42F, wingSpineLen, 6.2F * sc * tierScale, 0.52F, 0.92F * v);
         emitSpine(bb, mat, a.midRX, a.midRY,  0.42F, wingSpineLen, 6.2F * sc * tierScale, 0.74F, 0.92F * v);
         emitOrientedSquare(bb, mat, a.midRX + 4.0F * sc, a.midRY, confluenceR, 0.0F, MODE_STAR, 0.60F, 0.70F, 0.86F * pulseB * v);
      }

      // 9. 位于框外空间的底部剑锋直劈电弧、翼根跨接狂雷、双碑中缝桥接电弧与悬浮黑曜晶块/星烬
      // 均前置至 Layer 0b（双东方盘龙碑后段之前），避免小龙在框外过零绕行时被框外电弧或碎晶切断
      float outerBoltW = (12.8F + 3.2F * formGrow) * sc * tierScale;
      float botTipY = a.clawY + (56.0F + 9.0F * formGrow) * sc * tierScale;
      emitArchedBolt(bb, mat, a.clawX, a.clawY, a.clawX, botTipY, outerBoltW * 0.95F, 0.50F, time, 0.62F, formGrow + 0.18F, 0.96F * tierAlpha);

      float wingJump = (32.0F + 8.0F * formGrow) * sc;
      if (leftOuterVis > 0.08F) {
         emitArchedBolt(bb, mat, a.midLX, a.midLY, a.midLX - wingJump, a.midLY - 14.0F * sc, outerBoltW * 1.08F, 0.25F, time, 0.52F, formGrow + 0.15F, 0.98F * leftOuterVis);
      }
      if (rightOuterVis > 0.08F) {
         emitArchedBolt(bb, mat, a.midRX, a.midRY, a.midRX + wingJump, a.midRY - 14.0F * sc, outerBoltW * 1.08F, 0.75F, time, 0.66F, formGrow + 0.15F, 0.98F * rightOuterVis);
      }

      if (isMain && dualT > 0.25F) {
         FrameAnchors detA = computeAnchors(layout.detail(), sc, false);
         float bridgeA = smoothstep(0.25F, 0.80F, dualT) * 0.96F;
         if (layout.detailOnLeft()) {
            emitArchedBolt(bb, mat, a.midLX, a.midLY, detA.midRX, detA.midRY, outerBoltW * 1.10F, 0.50F, time, 0.21F, formGrow + 0.30F, bridgeA);
            emitArchedBolt(bb, mat, a.blX, a.blY, detA.brX, detA.brY, outerBoltW * 0.85F, 0.50F, time, 0.77F, formGrow + 0.15F, bridgeA * 0.90F);
         } else {
            emitArchedBolt(bb, mat, a.midRX, a.midRY, detA.midLX, detA.midLY, outerBoltW * 1.10F, 0.50F, time, 0.21F, formGrow + 0.30F, bridgeA);
            emitArchedBolt(bb, mat, a.trX, a.trY, detA.tlX, detA.tlY, outerBoltW * 0.85F, 0.50F, time, 0.49F, formGrow + 0.15F, bridgeA * 0.90F);
            emitArchedBolt(bb, mat, a.brX, a.brY, detA.blX, detA.blY, outerBoltW * 0.85F, 0.50F, time, 0.77F, formGrow + 0.15F, bridgeA * 0.90F);
         }
      }

      emitOrbitingShardsAndEmbers(bb, mat, box, isMain, sc, time, formGrow, tierAlpha, leftOuterVis, rightOuterVis);

      BufferUploader.drawWithShader(bb.end());
   }

   /**
    * 框前高能层：绘于精雕金属框与魔龙首之后、悬浮碑文之前，包含贴框跃动双股龙雷与
    * 8 处宝石节点的长针八芒星芒（框外电弧与悬浮晶块已前置至 {@link #renderBack} 避免遮挡盘龙）。
    */
   public static void renderFront(
      GuiGraphics graphics,
      NightfallTooltipLayout.SteleRect box,
      boolean isMain,
      float alphaMul,
      NightfallTooltipLayout.ComputedLayout layout,
      NightfallTooltipState state
   ) {
      ShaderInstance shader = NightfallShaders.tooltipFrameFx;
      if (shader == null || alphaMul <= 0.01F) {
         return;
      }

      float sc = layout.scale();
      float time = state.elapsedSec();
      float kGold = state.kGold();
      float fPurp = state.fPurple();
      float formGrow = Mth.clamp(kGold * 0.55F + fPurp * 1.0F, 0.0F, 1.0F);
      float tierScale = isMain ? 1.0F : 0.76F;
      float tierAlpha = isMain ? 1.0F : 0.74F;

      FrameAnchors a = computeAnchors(box, sc, isMain);

      bindShader(shader, isMain, alphaMul, state);
      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);

      // 1. 贴框跃动双股龙雷电弧（收紧外拱幅度使电弧紧贴精雕金属框外缘，避免越过框外 +13.5*sc 干扰盘龙换层）
      float boltW = (10.8F + 2.6F * formGrow) * sc * tierScale;
      float topLeftStartX = isMain ? Mth.lerp(0.28F, a.tlX, a.crownX) : a.tlX;
      float topLeftStartY = isMain ? Mth.lerp(0.28F, a.tlY, a.crownY) : a.tlY;
      emitArchedBolt(bb, mat, topLeftStartX, topLeftStartY - 1.5F * sc, a.crownX, a.crownY - 1.0F * sc, boltW, 0.34F, time, 0.11F, formGrow, 0.94F * tierAlpha);
      emitArchedBolt(bb, mat, a.crownX, a.crownY - 1.0F * sc, a.trX, a.trY - 1.5F * sc, boltW, 0.34F, time, 0.27F, formGrow, 0.98F * tierAlpha);

      emitArchedBolt(bb, mat, a.trX + 1.5F * sc, a.trY, a.midRX + 1.5F * sc, a.midRY, boltW, 0.34F, time, 0.43F, formGrow, 0.96F * tierAlpha);
      emitArchedBolt(bb, mat, a.midRX + 1.5F * sc, a.midRY, a.brX + 1.5F * sc, a.brY, boltW * 1.04F, 0.34F, time, 0.59F, formGrow, 0.98F * tierAlpha);

      emitArchedBolt(bb, mat, a.brX, a.brY + 1.5F * sc, a.clawX, a.clawY + 1.5F * sc, boltW, 0.34F, time, 0.71F, formGrow, 0.98F * tierAlpha);
      emitArchedBolt(bb, mat, a.clawX, a.clawY + 1.5F * sc, a.blX, a.blY + 1.5F * sc, boltW, 0.34F, time, 0.83F, formGrow, 0.98F * tierAlpha);

      emitArchedBolt(bb, mat, a.blX - 1.5F * sc, a.blY, a.midLX - 1.5F * sc, a.midLY, boltW * 1.04F, 0.34F, time, 0.95F, formGrow, 0.96F * tierAlpha);
      float leftTopEndX = isMain ? a.midLX - 1.5F * sc : a.tlX - 1.5F * sc;
      float leftTopEndY = isMain ? Mth.lerp(0.64F, a.midLY, a.tlY) : a.tlY;
      emitArchedBolt(bb, mat, a.midLX - 1.5F * sc, a.midLY, leftTopEndX, leftTopEndY, boltW * 0.94F, 0.36F, time, 0.34F, formGrow, 0.90F * tierAlpha);

      // 2. 8 处精测宝石节点的宽幅细针八芒十字星芒（顶冠与底爪拉长横纵穿锋光针）
      float crownStarR = (44.0F + 8.0F * formGrow) * sc * tierScale;
      float clawStarR = (34.0F + 6.0F * formGrow) * sc * tierScale;
      float cornerStarR = (26.0F + 5.0F * formGrow) * sc * tierScale;
      float midStarR = (22.0F + 4.0F * formGrow) * sc * tierScale;

      emitOrientedSquare(bb, mat, a.crownX, a.crownY, crownStarR, 0.0F, MODE_STAR, 0.14F, 0.10F, 0.98F * tierAlpha);
      emitOrientedSquare(bb, mat, a.clawX, a.clawY, clawStarR, 0.0F, MODE_STAR, 0.22F, 0.35F, 0.96F * tierAlpha);
      if (!isMain) {
         emitOrientedSquare(bb, mat, a.tlX, a.tlY, cornerStarR * 0.88F, 0.0F, MODE_STAR, 0.26F, 0.50F, 0.86F * tierAlpha);
      }
      emitOrientedSquare(bb, mat, a.trX, a.trY, cornerStarR, 0.0F, MODE_STAR, 0.20F, 0.62F, 0.94F * tierAlpha);
      emitOrientedSquare(bb, mat, a.blX, a.blY, cornerStarR, 0.0F, MODE_STAR, 0.24F, 0.78F, 0.94F * tierAlpha);
      emitOrientedSquare(bb, mat, a.brX, a.brY, cornerStarR, 0.0F, MODE_STAR, 0.18F, 0.92F, 0.94F * tierAlpha);
      emitOrientedSquare(bb, mat, a.midLX, a.midLY, midStarR, 0.0F, MODE_STAR, 0.30F, 0.24F, 0.92F * tierAlpha);
      emitOrientedSquare(bb, mat, a.midRX, a.midRY, midStarR, 0.0F, MODE_STAR, 0.30F, 0.84F, 0.92F * tierAlpha);

      BufferUploader.drawWithShader(bb.end());
   }

   private static void emitCornerArmorWings(
      BufferBuilder bb,
      Matrix4f mat,
      float cx,
      float cy,
      float dirRad,
      float mainLen,
      float subLen,
      float sc,
      float seed,
      float alpha
   ) {
      // 主黑曜棱翼（宽厚立体，直接穿出外角法阵星轨）
      emitSpine(bb, mat, cx, cy, dirRad, mainLen, 9.6F * sc, seed, alpha);
      // 上下对称龙角护棘
      emitSpine(bb, mat, cx, cy, dirRad - 0.46F, subLen, 5.8F * sc, seed + 0.17F, alpha * 0.86F);
      emitSpine(bb, mat, cx, cy, dirRad + 0.46F, subLen, 5.8F * sc, seed + 0.31F, alpha * 0.86F);
   }

   private static void emitArchedBolt(
      BufferBuilder bb,
      Matrix4f mat,
      float x0,
      float y0,
      float x1,
      float y1,
      float halfW,
      float archCode,
      float time,
      float seed,
      float formGrow,
      float maxAlpha
   ) {
      float freq = 1.70F + formGrow * 0.72F;
      float wave1 = Mth.sin(time * freq * 2.1F + seed * 19.3F);
      float wave2 = Mth.sin(time * freq * 3.7F - seed * 31.7F);
      float gate = smoothstep(0.08F - formGrow * 0.26F, 0.72F, wave1 * 0.60F + wave2 * 0.48F + 0.26F);
      if (gate <= 0.04F) {
         return;
      }
      float a = Mth.clamp(gate * maxAlpha, 0.0F, 0.98F);
      emitSegmentRibbon(bb, mat, x0, y0, x1, y1, halfW * (0.86F + 0.24F * gate), MODE_BOLT, seed, archCode, a);
   }

   private static void emitOrbitingShardsAndEmbers(
      BufferBuilder bb,
      Matrix4f mat,
      NightfallTooltipLayout.SteleRect box,
      boolean isMain,
      float sc,
      float time,
      float formGrow,
      float tierAlpha,
      float leftOuterVis,
      float rightOuterVis
   ) {
      int shardCount = isMain ? 16 : 8;
      float badgeCx = box.x() + 5.0F * sc;
      float badgeCy = box.y() + 10.0F * sc;
      float badgeAvoidR = 56.0F * sc;

      for (int i = 0; i < shardCount; i++) {
         int side = i % 4;
         float sideVis = (side == 1) ? rightOuterVis : (side == 3 ? leftOuterVis : 1.0F);
         if (sideVis <= 0.05F) {
            continue;
         }

         float h1 = hash01(i * 1.37F + 0.5F);
         float h2 = hash01(i * 2.91F + 1.7F);
         float h3 = hash01(i * 4.13F + 3.1F);
         float tEdge = 0.12F + 0.76F * ((i / 4 + 0.5F) / Math.max(1.0F, (shardCount + 3) / 4.0F)) + (h1 - 0.5F) * 0.10F;
         tEdge = Mth.clamp(tEdge, 0.06F, 0.94F);

         float outDist = (18.0F + h2 * 24.0F) * sc * (isMain ? 1.0F : 0.72F);
         float bob = Mth.sin(time * (1.35F + h3 * 0.85F) + i * 2.1F) * 4.8F * sc;
         float drift = Mth.cos(time * (1.00F + h1 * 0.65F) + i * 1.4F) * 2.6F * sc;

         float sx;
         float sy;
         if (side == 0) {
            sx = box.x() + box.w() * tEdge + drift;
            sy = box.y() - outDist - 8.0F * sc + bob;
         } else if (side == 1) {
            sx = box.x() + box.w() + outDist + drift;
            sy = box.y() + box.h() * tEdge + bob;
         } else if (side == 2) {
            sx = box.x() + box.w() * tEdge + drift;
            sy = box.y() + box.h() + outDist + 4.0F * sc + bob;
         } else {
            sx = box.x() - outDist + drift;
            sy = box.y() + box.h() * tEdge + bob;
         }

         if (isMain && Mth.length(sx - badgeCx, sy - badgeCy) < badgeAvoidR) {
            continue;
         }

         float size = (8.2F + h3 * 5.6F + formGrow * 1.8F) * sc * (isMain ? 1.0F : 0.76F);
         float pulse = 0.78F + 0.22F * Mth.sin(time * 2.4F + i * 1.7F);
         emitOrientedSquare(bb, mat, sx, sy, size, 0.0F, MODE_SHARD, h1, h2, 0.94F * pulse * tierAlpha * sideVis);
      }

      int emberCount = isMain ? 26 : 12;
      for (int i = 0; i < emberCount; i++) {
         int side = i % 4;
         float sideVis = (side == 1) ? rightOuterVis : (side == 3 ? leftOuterVis : 1.0F);
         if (sideVis <= 0.05F) {
            continue;
         }
         float h1 = hash01(i * 3.17F + 9.2F);
         float h2 = hash01(i * 5.41F + 2.8F);
         float life = fract(time * (0.28F + h2 * 0.24F) + h1);
         float fade = smoothstep(0.0F, 0.14F, life) * (1.0F - smoothstep(0.66F, 1.0F, life));
         if (fade <= 0.02F) {
            continue;
         }

         float tEdge = 0.05F + 0.90F * hash01(i * 7.13F + 0.4F);
         float outBase = (9.0F + h2 * 22.0F) * sc * (isMain ? 1.0F : 0.72F);
         float rise = life * (34.0F + 14.0F * formGrow) * sc;
         float sway = Mth.sin(life * 7.5F + i * 2.3F) * 5.2F * sc;

         float ex;
         float ey;
         if (side == 0) {
            ex = box.x() + box.w() * tEdge + sway;
            ey = box.y() - outBase * 0.65F - rise;
         } else if (side == 1) {
            ex = box.x() + box.w() + outBase + sway;
            ey = box.y() + box.h() * tEdge - rise * 0.85F;
         } else if (side == 2) {
            ex = box.x() + box.w() * tEdge + sway;
            ey = box.y() + box.h() + outBase - rise * 0.40F;
         } else {
            ex = box.x() - outBase + sway;
            ey = box.y() + box.h() * tEdge - rise * 0.85F;
         }

         if (isMain && Mth.length(ex - badgeCx, ey - badgeCy) < badgeAvoidR * 0.90F) {
            continue;
         }

         float eSize = (3.2F + h1 * 3.2F + formGrow * 1.0F) * sc * (1.0F - life * 0.35F);
         emitOrientedSquare(bb, mat, ex, ey, eSize, 0.0F, MODE_STAR, 0.88F, h2, fade * 0.95F * tierAlpha * sideVis);
      }
   }

   private static void emitSpine(
      BufferBuilder bb,
      Matrix4f mat,
      float x0,
      float y0,
      float angleRad,
      float length,
      float halfW,
      float styleArg,
      float alpha
   ) {
      float dx = Mth.cos(angleRad);
      float dy = Mth.sin(angleRad);
      float x1 = x0 + dx * length;
      float y1 = y0 + dy * length;
      emitSegmentRibbon(bb, mat, x0, y0, x1, y1, halfW, MODE_SPINE, styleArg, 0.5F, alpha);
   }

   private static void emitSegmentRibbon(
      BufferBuilder bb,
      Matrix4f mat,
      float x0,
      float y0,
      float x1,
      float y1,
      float halfW,
      float mode,
      float styleArg,
      float auxArg,
      float alpha
   ) {
      float vx = x1 - x0;
      float vy = y1 - y0;
      float len = Mth.sqrt(vx * vx + vy * vy);
      if (len < 0.5F) {
         return;
      }
      float nx = -vy / len * halfW;
      float ny = vx / len * halfW;

      float ax = x0 - nx;
      float ay = y0 - ny;
      float bx = x0 + nx;
      float by = y0 + ny;
      float cx = x1 + nx;
      float cy = y1 + ny;
      float dx = x1 - nx;
      float dy = y1 - ny;

      emitQuadTris(bb, mat, ax, ay, bx, by, cx, cy, dx, dy, mode, styleArg, auxArg, alpha);
   }

   private static void emitOrientedSquare(
      BufferBuilder bb,
      Matrix4f mat,
      float cx,
      float cy,
      float halfSize,
      float axisAngleRad,
      float mode,
      float styleArg,
      float auxArg,
      float alpha
   ) {
      float ca = Mth.cos(axisAngleRad) * halfSize;
      float sa = Mth.sin(axisAngleRad) * halfSize;
      float x00 = cx - ca + sa;
      float y00 = cy - sa - ca;
      float x10 = cx + ca + sa;
      float y10 = cy + sa - ca;
      float x11 = cx + ca - sa;
      float y11 = cy + sa + ca;
      float x01 = cx - ca - sa;
      float y01 = cy - sa + ca;

      int r = toByte(mode);
      int g = toByte(styleArg);
      int b = toByte(auxArg);
      int a = toByte(alpha);

      bb.vertex(mat, x00, y00, 0.0F).color(r, g, b, a).uv(0.0F, 0.0F).endVertex();
      bb.vertex(mat, x01, y01, 0.0F).color(r, g, b, a).uv(0.0F, 1.0F).endVertex();
      bb.vertex(mat, x11, y11, 0.0F).color(r, g, b, a).uv(1.0F, 1.0F).endVertex();

      bb.vertex(mat, x00, y00, 0.0F).color(r, g, b, a).uv(0.0F, 0.0F).endVertex();
      bb.vertex(mat, x11, y11, 0.0F).color(r, g, b, a).uv(1.0F, 1.0F).endVertex();
      bb.vertex(mat, x10, y10, 0.0F).color(r, g, b, a).uv(1.0F, 0.0F).endVertex();
   }

   private static void emitQuadTris(
      BufferBuilder bb,
      Matrix4f mat,
      float ax, float ay,
      float bx, float by,
      float cx, float cy,
      float dx, float dy,
      float mode,
      float styleArg,
      float auxArg,
      float alpha
   ) {
      int r = toByte(mode);
      int g = toByte(styleArg);
      int b = toByte(auxArg);
      int a = toByte(alpha);

      bb.vertex(mat, ax, ay, 0.0F).color(r, g, b, a).uv(0.0F, 0.0F).endVertex();
      bb.vertex(mat, bx, by, 0.0F).color(r, g, b, a).uv(0.0F, 1.0F).endVertex();
      bb.vertex(mat, cx, cy, 0.0F).color(r, g, b, a).uv(1.0F, 1.0F).endVertex();

      bb.vertex(mat, ax, ay, 0.0F).color(r, g, b, a).uv(0.0F, 0.0F).endVertex();
      bb.vertex(mat, cx, cy, 0.0F).color(r, g, b, a).uv(1.0F, 1.0F).endVertex();
      bb.vertex(mat, dx, dy, 0.0F).color(r, g, b, a).uv(1.0F, 0.0F).endVertex();
   }

   private static void bindShader(ShaderInstance shader, boolean isMain, float alphaMul, NightfallTooltipState state) {
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(() -> shader);
      shader.safeGetUniform("FxForm").set(state.kGold(), state.fPurple(), state.transitionPulse(), state.elapsedSec());
      shader.safeGetUniform("FxMeta").set(isMain ? 1.0F : 0.0F, alphaMul, state.lightDirX(), state.lightDirY());
   }

   private static FrameAnchors computeAnchors(NightfallTooltipLayout.SteleRect box, float sc, boolean isMain) {
      float fw = box.w() + 10.0F * sc;
      float fh = box.h() * (1392.0F / 1296.0F);
      float fx = box.x() - 5.0F * sc;
      float fyTop = box.y() - box.h() * (64.0F / 1296.0F);
      float crownV = isMain ? UV_CROWN_MAIN_Y : UV_CROWN_DETAIL_Y;

      return new FrameAnchors(
         fx + UV_TL_X * fw, fyTop + UV_TL_Y * fh,
         fx + UV_TR_X * fw, fyTop + UV_TR_Y * fh,
         fx + UV_BL_X * fw, fyTop + UV_BL_Y * fh,
         fx + UV_BR_X * fw, fyTop + UV_BR_Y * fh,
         fx + UV_CROWN_X * fw, fyTop + crownV * fh,
         fx + UV_CLAW_X * fw, fyTop + UV_CLAW_Y * fh,
         fx + UV_MIDL_X * fw, fyTop + UV_MID_Y * fh,
         fx + UV_MIDR_X * fw, fyTop + UV_MID_Y * fh
      );
   }

   private static float hash01(float x) {
      return fract((float)Math.sin(x * 127.1F) * 43758.5453F);
   }

   private static float fract(float v) {
      return v - Mth.floor(v);
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(0.0001F, e1 - e0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private static int toByte(float v) {
      return Mth.clamp(Math.round(v * 255.0F), 0, 255);
   }

   private record FrameAnchors(
      float tlX, float tlY,
      float trX, float trY,
      float blX, float blY,
      float brX, float brY,
      float crownX, float crownY,
      float clawX, float clawY,
      float midLX, float midLY,
      float midRX, float midRY
   ) {
   }
}
