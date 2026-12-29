package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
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
import org.lwjgl.opengl.GL13;

/**
 * 魔龙夜陨 Tooltip 3.0 Layer 0 碑后三态魔龙翼 GPU 渲染器。
 * <p>
 * 基于双姿态黑曜魔龙翼贴图与四通道语义掩码，以单着色器五模式合批构建：
 * <ul>
 *   <li>翼外宽幅翻涌魔焰气场（突破贴图边距限制，包裹整翼尖爪与月牙尾缘）；</li>
 *   <li>三层大跨度相位滞后纯边缘幻翼残影（随扇动与位移张合）；</li>
 *   <li>实测翼尖宏大星渊流焰长拖尾、跨指骨跳动龙雷电弧与旋转八芒十字星芒；</li>
 *   <li>一态垂披合拢翼、二态熔金展翼与三态四翼叠展，按屏边余量独立收敛防裁切。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipWingsRenderer {
   private static final int GRID_U = 18;
   private static final int GRID_V = 16;

   private static final int MODE_BODY = 0;
   private static final int MODE_GHOST = 50;
   private static final int MODE_FLAME_AURA = 102;
   private static final int MODE_TRAIL_OR_BOLT = 155;
   private static final int MODE_SPARK = 220;

   // 两套资产的肩根锚点在贴图中的归一化纵坐标（右缘 u ≈ 0.96）
   private static final float FOLDED_ROOT_V = 0.255F;
   private static final float SPREAD_ROOT_V = 0.319F;
   private static final float FOLDED_ASPECT = 384.0F / 628.0F;
   private static final float SPREAD_ASPECT = 512.0F / 532.0F;

   // 从生产贴图 Alpha 轮廓实测提取的指尖与腕角 UV 锚点（u, v, 权重, 宽幅流焰拖尾基准半宽）
   private static final float[][] SPREAD_TIPS = {
      { 0.4707F, 0.0113F, 0.84F, 11.0F }, // 腕峰弯角
      { 0.0117F, 0.6034F, 1.00F, 17.5F }, // 第 1 外侧翼指尖
      { 0.0469F, 0.9868F, 1.00F, 18.5F }, // 第 2 长翼指尖
      { 0.1953F, 0.9662F, 0.94F, 15.5F }, // 第 3 翼指尖
      { 0.4434F, 0.9135F, 0.84F, 13.5F }, // 第 4 翼指尖
      { 0.6543F, 0.7801F, 0.72F, 11.0F }  // 第 5 内侧翼指尖
   };
   private static final float[][] FOLDED_TIPS = {
      { 0.5156F, 0.0127F, 0.76F,  8.8F }, // 合拢腕峰角
      { 0.1172F, 0.8487F, 0.88F, 12.2F }, // 最左垂尖
      { 0.3568F, 0.9841F, 0.96F, 14.0F }, // 左下长尖
      { 0.8125F, 0.9857F, 0.90F, 12.8F }  // 右下长尖
   };

   // 历史屏幕锚点轨迹缓冲：记录左右主翼位移，使拖动/展开/切态时拉出真实惯性拖尾
   private static final int HIST_LEN = 10;
   private static final float[][] ROOT_HIST_X = new float[2][HIST_LEN];
   private static final float[][] ROOT_HIST_Y = new float[2][HIST_LEN];
   private static final float[] ROOT_HIST_T = new float[HIST_LEN];
   private static int histCount = 0;
   private static float lastSampleTime = -10.0F;
   private static float smoothedMotionEnergy = 0.0F;

   private NightfallTooltipWingsRenderer() {
   }

   /** 在 Layer 0（石碑本体之前）合批绘制左右对称三态魔龙翼与全套魔法特效层。 */
   public static void render(
      GuiGraphics graphics,
      NightfallTooltipLayout.ComputedLayout layout,
      NightfallTooltipState state
   ) {
      ShaderInstance shader = NightfallShaders.tooltipWing;
      if (shader == null) {
         return;
      }

      NightfallTooltipTextures texPool = NightfallTooltipTextures.INSTANCE;
      int foldedTex = texPool.textureId(NightfallTooltipTextures.Asset.WING_FOLDED);
      int foldedMask = texPool.textureId(NightfallTooltipTextures.Asset.WING_FOLDED_MASK);
      int spreadTex = texPool.textureId(NightfallTooltipTextures.Asset.WING_SPREAD);
      int spreadMask = texPool.textureId(NightfallTooltipTextures.Asset.WING_SPREAD_MASK);
      if (foldedTex <= 0 && spreadTex <= 0) {
         return;
      }

      float u = Mth.clamp(state.wingSpread(), 0.0F, 1.0F);
      float sc = layout.scale();
      float time = state.elapsedSec();
      float kGold = state.kGold();
      float fPurp = state.fPurple();
      float paraX = state.paraX();
      float paraY = state.paraY();
      float detailAnim = state.detailAnim();

      NightfallTooltipLayout.SteleRect main = layout.main();
      NightfallTooltipLayout.SteleRect det = layout.detail();

      // 展开副碑时双翼锚点沿双碑联合外缘平滑外移，形成环抱双碑的拱翼布局
      float groupLeft = (!layout.narrow() && layout.detailOnLeft() && detailAnim > 0.01F)
         ? Mth.lerp(detailAnim, main.x(), det.x())
         : main.x();
      float groupRight = (!layout.narrow() && !layout.detailOnLeft() && detailAnim > 0.01F)
         ? Mth.lerp(detailAnim, main.x() + main.w(), det.x() + det.w())
         : (main.x() + main.w());

      float availLeft = groupLeft;
      float availRight = layout.guiW() - groupRight;
      float motionEnergy = updateRootHistory(time, groupLeft, groupRight, main.y() + main.h() * 0.30F, state.transitionPulse(), sc);

      float foldedAlpha = 1.0F - smoothstep(0.06F, 0.44F, u);
      float spreadAlpha = smoothstep(0.08F, 0.46F, u);
      if (spreadTex <= 0) {
         foldedAlpha = 1.0F;
         spreadAlpha = 0.0F;
      } else if (foldedTex <= 0) {
         foldedAlpha = 0.0F;
         spreadAlpha = 1.0F;
      }
      float secondaryAlpha = (spreadTex > 0) ? (smoothstep(0.05F, 0.72F, fPurp) * spreadAlpha) : 0.0F;

      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(() -> shader);

      Matrix4f mat = graphics.pose().last().pose();

      // 1. 三态次翼（位于主展翼后下方，带翻涌魔焰底气场、长拖尾与星芒）
      if (secondaryAlpha > 0.02F) {
         bindWingPass(shader, spreadTex, spreadMask,
            texPool.textureWidth(NightfallTooltipTextures.Asset.WING_SPREAD),
            texPool.textureHeight(NightfallTooltipTextures.Asset.WING_SPREAD),
            state, 1.0F, u, motionEnergy);
         BufferBuilder bb = Tesselator.getInstance().getBuilder();
         bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
         boolean any = false;
         for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
            float s = (sideIdx == 0) ? -1.0F : 1.0F;
            float avail = (s < 0.0F) ? availLeft : availRight;
            if (avail < 26.0F * sc) {
               continue;
            }
            float baseH = 194.0F * sc;
            float baseW = baseH * SPREAD_ASPECT;
            float tuckX = 32.0F * sc;
            float outerNeed = Math.max(40.0F * sc, baseW - tuckX);
            float spanScale = Mth.clamp((avail - 8.0F * sc) / outerNeed, 0.14F, 1.0F) * (1.0F - s * paraX * 0.11F);
            float edgeAlpha = Mth.clamp((avail - 22.0F * sc) / (46.0F * sc), 0.0F, 1.0F);
            if (edgeAlpha <= 0.02F) {
               continue;
            }
            float rootX = (s < 0.0F) ? (groupLeft + tuckX) : (groupRight - tuckX);
            float rootY = main.y() + main.h() * 0.56F;
            float ox = rootX - paraX * 11.5F * sc * edgeAlpha;
            float oy = rootY - paraY * 7.2F * sc;
            float ww = baseW * spanScale;
            float wh = baseH * (0.92F + 0.08F * spanScale);
            float visA = secondaryAlpha * edgeAlpha * 0.92F;

            // 次翼外扩翻涌魔焰气场
            emitDeformedWingMesh(
               bb, mat, MODE_FLAME_AURA, s, ox + s * 4.0F * sc, oy, ww * 1.11F, wh * 1.10F,
               SPREAD_ROOT_V, -0.26F, time, 0.85F, 0.86F, 1.0F, sc, paraY,
               0.78F, 0.44F * visA, false
            );
            // 次翼宽幅长拖尾（纵深压稳，不抢主翼焦点）
            emitTipTrails(
               bb, mat, sideIdx, s, ox, oy, ww, wh, SPREAD_ROOT_V, -0.26F,
               time, 0.85F, 0.86F, 1.0F, sc, paraY, motionEnergy,
               SPREAD_TIPS, 0.44F * visA, 0.74F, false, true
            );
            // 次翼本体
            emitDeformedWingMesh(
               bb, mat, MODE_BODY, s, ox, oy, ww, wh,
               SPREAD_ROOT_V, -0.26F, time, 0.85F, 0.86F, 1.0F, sc, paraY,
               0.64F, visA, false
            );
            any = true;
         }
         if (any) {
            BufferUploader.drawWithShader(bb.end());
         } else {
            bb.end().release();
         }
      }

      // 2. 主翼：一态垂披合拢翼（冷渊紫魔焰气场 + 大跨度幻翼残影 + 电紫雷弧与长尾迹）
      if (foldedAlpha > 0.02F && foldedTex > 0) {
         bindWingPass(shader, foldedTex, foldedMask,
            texPool.textureWidth(NightfallTooltipTextures.Asset.WING_FOLDED),
            texPool.textureHeight(NightfallTooltipTextures.Asset.WING_FOLDED),
            state, 0.0F, u, motionEnergy);
         BufferBuilder bb = Tesselator.getInstance().getBuilder();
         bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
         boolean any = false;
         float morphOut = 1.0F - foldedAlpha;
         for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
            float s = (sideIdx == 0) ? -1.0F : 1.0F;
            float avail = (s < 0.0F) ? availLeft : availRight;
            if (avail < 20.0F * sc) {
               continue;
            }
            float baseH = (244.0F + 14.0F * morphOut) * sc;
            float baseW = baseH * FOLDED_ASPECT * (1.0F + 0.16F * morphOut);
            float tuckX = 36.0F * sc;
            float outerNeed = Math.max(36.0F * sc, baseW - tuckX);
            float spanScale = Mth.clamp((avail - 6.0F * sc) / outerNeed, 0.16F, 1.0F) * (1.0F - s * paraX * 0.11F);
            float edgeAlpha = Mth.clamp((avail - 16.0F * sc) / (40.0F * sc), 0.0F, 1.0F);
            if (edgeAlpha <= 0.02F) {
               continue;
            }
            float rootX = (s < 0.0F) ? (groupLeft + tuckX) : (groupRight - tuckX);
            float rootY = main.y() + main.h() * 0.285F;
            float ox = rootX - paraX * 8.0F * sc * edgeAlpha;
            float oy = rootY - paraY * 5.2F * sc;
            float ww = baseW * spanScale;
            float wh = baseH;
            float visA = foldedAlpha * edgeAlpha;
            float flapAmp = 0.36F + 0.36F * morphOut;

            // 层 1：外扩翻涌冷渊紫魔焰气场
            emitDeformedWingMesh(
               bb, mat, MODE_FLAME_AURA, s, ox + s * 4.5F * sc, oy - 2.0F * sc, ww * 1.12F, wh * 1.09F,
               FOLDED_ROOT_V, 0.06F * morphOut, time, 0.0F, flapAmp, 0.0F, sc, paraY,
               0.92F, (0.48F + 0.22F * motionEnergy) * visA, true
            );
            // 层 2：双层大跨度冷紫幻翼残影
            emitDeformedWingMesh(
               bb, mat, MODE_GHOST, s, ox + s * 18.0F * sc, oy - 7.5F * sc, ww * 1.06F, wh * 1.04F,
               FOLDED_ROOT_V, 0.06F * morphOut - 0.05F, time - 0.32F, 0.0F, flapAmp, 0.0F, sc, paraY,
               0.78F, (0.24F + 0.22F * motionEnergy) * visA, true
            );
            emitDeformedWingMesh(
               bb, mat, MODE_GHOST, s, ox + s * 9.0F * sc, oy - 3.8F * sc, ww * 1.03F, wh * 1.02F,
               FOLDED_ROOT_V, 0.06F * morphOut - 0.024F, time - 0.16F, 0.0F, flapAmp, 0.0F, sc, paraY,
               0.96F, (0.40F + 0.24F * motionEnergy) * visA, true
            );
            // 层 3：4 尖宽幅电紫流焰拖尾
            emitTipTrails(
               bb, mat, sideIdx, s, ox, oy, ww, wh, FOLDED_ROOT_V, 0.06F * morphOut,
               time, 0.0F, flapAmp, 0.0F, sc, paraY, motionEnergy,
               FOLDED_TIPS, (0.76F + 0.24F * motionEnergy) * visA, 0.92F, true, false
            );
            // 层 4：合拢主翼本体
            emitDeformedWingMesh(
               bb, mat, MODE_BODY, s, ox, oy, ww, wh,
               FOLDED_ROOT_V, 0.06F * morphOut, time, 0.0F, flapAmp, 0.0F, sc, paraY,
               1.0F, visA, true
            );
            // 层 5：冷紫翼间雷弧、八芒星闪与上升星烬雨
            emitWingLightning(
               bb, mat, s, ox, oy, ww, wh, FOLDED_ROOT_V, 0.06F * morphOut,
               time, 0.0F, flapAmp, 0.0F, sc, paraY, FOLDED_TIPS, 0.72F * visA, true
            );
            emitTipFrontSparks(
               bb, mat, s, ox, oy, ww, wh, FOLDED_ROOT_V, 0.06F * morphOut,
               time, 0.0F, flapAmp, 0.0F, sc, paraY, motionEnergy, FOLDED_TIPS, 0.78F * visA, true
            );
            emitWingEmbers(bb, mat, s, ox, oy, ww, wh, FOLDED_ROOT_V, time, sc, 12, 0.62F * visA);
            any = true;
         }
         if (any) {
            BufferUploader.drawWithShader(bb.end());
         } else {
            bb.end().release();
         }
      }

      // 3. 主翼：二/三态凌空舒展翼（宽幅翻涌魔焰场 + 3 层大跨度幻翼残影 + 宏大流焰大拖尾 + 跳动龙雷 + 大八芒星闪）
      if (spreadAlpha > 0.02F && spreadTex > 0) {
         bindWingPass(shader, spreadTex, spreadMask,
            texPool.textureWidth(NightfallTooltipTextures.Asset.WING_SPREAD),
            texPool.textureHeight(NightfallTooltipTextures.Asset.WING_SPREAD),
            state, 0.0F, u, motionEnergy);
         BufferBuilder bb = Tesselator.getInstance().getBuilder();
         bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
         boolean any = false;
         float formGrow = smoothstep(0.54F, 1.0F, u);
         float unfoldEase = 0.72F + 0.28F * spreadAlpha;
         for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
            float s = (sideIdx == 0) ? -1.0F : 1.0F;
            float avail = (s < 0.0F) ? availLeft : availRight;
            if (avail < 22.0F * sc) {
               continue;
            }
            float baseH = Mth.lerp(formGrow, 242.0F, 268.0F) * sc;
            float baseW = baseH * SPREAD_ASPECT * unfoldEase;
            float tuckX = 40.0F * sc;
            float outerNeed = Math.max(46.0F * sc, baseW - tuckX);
            float spanScale = Mth.clamp((avail - 8.0F * sc) / outerNeed, 0.14F, 1.0F) * (1.0F - s * paraX * 0.13F);
            float edgeAlpha = Mth.clamp((avail - 18.0F * sc) / (44.0F * sc), 0.0F, 1.0F);
            if (edgeAlpha <= 0.02F) {
               continue;
            }
            float rootX = (s < 0.0F) ? (groupLeft + tuckX) : (groupRight - tuckX);
            float rootY = main.y() + main.h() * Mth.lerp(formGrow, 0.305F, 0.275F);
            float ox = rootX - paraX * (10.0F + 3.5F * formGrow) * sc * edgeAlpha;
            float oy = rootY - paraY * (6.2F + 2.0F * formGrow) * sc;
            float ww = baseW * spanScale;
            float wh = baseH * (0.93F + 0.07F * spanScale);
            float liftTilt = Mth.lerp(spreadAlpha, -0.14F, 0.03F + 0.06F * formGrow);
            float flapAmp = 0.76F + 0.28F * formGrow;
            float visA = spreadAlpha * edgeAlpha;

            // 层 A：宽幅外扩翻涌魔焰气场（绕整翼外沿蒸腾舔舐 20~30px）
            emitDeformedWingMesh(
               bb, mat, MODE_FLAME_AURA, s, ox + s * 6.5F * sc, oy - 3.0F * sc, ww * 1.13F, wh * 1.12F,
               SPREAD_ROOT_V, liftTilt, time, 0.0F, flapAmp, u, sc, paraY,
               1.05F, (0.64F + 0.24F * motionEnergy + 0.10F * formGrow) * visA, false
            );

            // 层 B：3 层大跨度星雾消散幻翼残影（由远至近递减透明，层次分明不糊板）
            float g3A = (0.14F + 0.18F * motionEnergy + 0.06F * formGrow) * visA;
            if (g3A > 0.02F) {
               emitDeformedWingMesh(
                  bb, mat, MODE_GHOST, s, ox + s * 34.0F * sc, oy - 18.0F * sc, ww * 1.10F, wh * 1.07F,
                  SPREAD_ROOT_V, liftTilt - 0.096F, time - 0.52F, 0.0F, flapAmp, u, sc, paraY,
                  0.74F, g3A, false
               );
            }
            float g2A = (0.24F + 0.22F * motionEnergy + 0.08F * formGrow) * visA;
            if (g2A > 0.02F) {
               emitDeformedWingMesh(
                  bb, mat, MODE_GHOST, s, ox + s * 20.0F * sc, oy - 10.5F * sc, ww * 1.06F, wh * 1.045F,
                  SPREAD_ROOT_V, liftTilt - 0.056F, time - 0.31F, 0.0F, flapAmp, u, sc, paraY,
                  0.88F, g2A, false
               );
            }
            float g1A = (0.38F + 0.22F * motionEnergy + 0.08F * formGrow) * visA;
            if (g1A > 0.02F) {
               emitDeformedWingMesh(
                  bb, mat, MODE_GHOST, s, ox + s * 10.0F * sc, oy - 5.2F * sc, ww * 1.03F, wh * 1.022F,
                  SPREAD_ROOT_V, liftTilt - 0.026F, time - 0.15F, 0.0F, flapAmp, u, sc, paraY,
                  1.04F, g1A, false
               );
            }

            // 层 C：6 处实测翼尖的宏大宽幅星渊流焰大拖尾
            emitTipTrails(
               bb, mat, sideIdx, s, ox, oy, ww, wh, SPREAD_ROOT_V, liftTilt,
               time, 0.0F, flapAmp, u, sc, paraY, motionEnergy,
               SPREAD_TIPS, (0.88F + 0.12F * motionEnergy) * visA, 1.12F + 0.24F * formGrow, false, false
            );

            // 层 D：主翼蒙皮本体（保持翼膜半透明、边缘电弧勾勒与法阵纹路）
            emitDeformedWingMesh(
               bb, mat, MODE_BODY, s, ox, oy, ww, wh,
               SPREAD_ROOT_V, liftTilt, time, 0.0F, flapAmp, u, sc, paraY,
               1.0F, visA, false
            );

            // 层 E：跨指骨高能跳动龙雷电弧 + 醒目旋转八芒十字星芒 + 漫天飞火星烬雨
            emitWingLightning(
               bb, mat, s, ox, oy, ww, wh, SPREAD_ROOT_V, liftTilt,
               time, 0.0F, flapAmp, u, sc, paraY, SPREAD_TIPS, (0.86F + 0.14F * motionEnergy) * visA, false
            );
            emitTipFrontSparks(
               bb, mat, s, ox, oy, ww, wh, SPREAD_ROOT_V, liftTilt,
               time, 0.0F, flapAmp, u, sc, paraY, motionEnergy,
               SPREAD_TIPS, (0.90F + 0.10F * Math.max(kGold, fPurp)) * visA, false
            );
            emitWingEmbers(bb, mat, s, ox, oy, ww, wh, SPREAD_ROOT_V, time, sc, 18, (0.82F + 0.18F * Math.max(kGold, fPurp)) * visA);
            any = true;
         }
         if (any) {
            BufferUploader.drawWithShader(bb.end());
         } else {
            bb.end().release();
         }
      }

      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
   }

   /** 记录最近 10 帧双翼屏幕基准点并计算综合运动强度。 */
   private static float updateRootHistory(
      float time, float leftX, float rightX, float rootY, float transitionPulse, float sc
   ) {
      float dt = time - lastSampleTime;
      if (histCount == 0 || dt < -0.01F || dt > 0.45F) {
         for (int i = 0; i < HIST_LEN; i++) {
            ROOT_HIST_X[0][i] = leftX;
            ROOT_HIST_X[1][i] = rightX;
            ROOT_HIST_Y[0][i] = rootY;
            ROOT_HIST_Y[1][i] = rootY;
            ROOT_HIST_T[i] = time - i * 0.033F;
         }
         histCount = HIST_LEN;
         lastSampleTime = time;
      } else if (dt >= 0.022F) {
         float jump = (float)Math.hypot(leftX - ROOT_HIST_X[0][0], rootY - ROOT_HIST_Y[0][0]);
         if (jump > 130.0F * Math.max(0.5F, sc)) {
            for (int i = 0; i < HIST_LEN; i++) {
               ROOT_HIST_X[0][i] = leftX;
               ROOT_HIST_X[1][i] = rightX;
               ROOT_HIST_Y[0][i] = rootY;
               ROOT_HIST_Y[1][i] = rootY;
               ROOT_HIST_T[i] = time - i * 0.033F;
            }
         } else {
            for (int i = HIST_LEN - 1; i > 0; i--) {
               ROOT_HIST_X[0][i] = ROOT_HIST_X[0][i - 1];
               ROOT_HIST_X[1][i] = ROOT_HIST_X[1][i - 1];
               ROOT_HIST_Y[0][i] = ROOT_HIST_Y[0][i - 1];
               ROOT_HIST_Y[1][i] = ROOT_HIST_Y[1][i - 1];
               ROOT_HIST_T[i] = ROOT_HIST_T[i - 1];
            }
            ROOT_HIST_X[0][0] = leftX;
            ROOT_HIST_X[1][0] = rightX;
            ROOT_HIST_Y[0][0] = rootY;
            ROOT_HIST_Y[1][0] = rootY;
            ROOT_HIST_T[0] = time;
         }
         lastSampleTime = time;
      }

      float speedPx = 0.0F;
      if (histCount >= 3) {
         float dxL = leftX - ROOT_HIST_X[0][2];
         float dxR = rightX - ROOT_HIST_X[1][2];
         float dy = rootY - ROOT_HIST_Y[0][2];
         speedPx = Math.max((float)Math.hypot(dxL, dy), (float)Math.hypot(dxR, dy)) / Math.max(0.5F, sc);
      }
      float flapVel = Math.abs(Mth.cos(time * 1.36F - 1.15F));
      float targetEnergy = Mth.clamp(speedPx / 30.0F + transitionPulse * 0.98F + flapVel * 0.42F, 0.0F, 1.0F);
      smoothedMotionEnergy = Mth.lerp(0.24F, smoothedMotionEnergy, targetEnergy);
      return smoothedMotionEnergy;
   }

   private static void bindWingPass(
      ShaderInstance shader,
      int colorTex,
      int maskTex,
      int texW,
      int texH,
      NightfallTooltipState state,
      float isSecondary,
      float spreadProgress,
      float motionEnergy
   ) {
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, colorTex);
      RenderSystem.setShaderTexture(0, colorTex);
      shader.setSampler("Sampler0", colorTex);

      int boundMask = (maskTex > 0) ? maskTex : colorTex;
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE1);
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, boundMask);
      RenderSystem.setShaderTexture(1, boundMask);
      shader.setSampler("Sampler1", boundMask);
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);

      setVec4(shader, "WingState", state.kGold(), state.fPurple(), state.elapsedSec(), state.transitionPulse());
      setVec4(shader, "WingLight", state.lightDirX(), state.lightDirY(), isSecondary, spreadProgress);
      setVec4(shader, "WingTexInfo", 1.0F / Math.max(1, texW), 1.0F / Math.max(1, texH), maskTex > 0 ? 1.0F : 0.0F, motionEnergy);
   }

   /** 计算任意贴图坐标 {@code (u, v)} 经 2.5D 弹性蒙皮后的屏幕位置。 */
   private static void evalDeformedPoint(
      float u, float v,
      float sideSign, float rootX, float rootY, float wingW, float wingH,
      float rootV, float cosT, float sinT,
      float time, float sideLag, float flapAmp, float spreadU, float sc, float paraY,
      boolean isFolded,
      float[] outXY
   ) {
      float reach = Mth.clamp((0.96F - u) / 0.96F, 0.0F, 1.0F);
      float reachPow = reach * (float)Math.sqrt(reach);
      float memBillowBand = smoothstep(0.22F, 0.82F, v);

      // 主扇动气动相位滞后波（翼根幅度小，外缘指尖延迟增大）
      float phase = time * 1.36F - reach * 1.42F - v * 0.48F - sideLag;
      float beatMain = Mth.sin(phase) + 0.16F * Mth.sin(2.0F * phase);
      float beatSlow = Mth.sin(time * 0.58F - reach * 0.72F + 0.9F) * 0.26F;
      float beat = (beatMain + beatSlow) * flapAmp;

      float flutter = Mth.sin(time * 2.55F - u * 4.4F + v * 3.2F + sideLag)
         * (isFolded ? 0.9F : (1.5F + 2.2F * spreadU)) * reachPow * memBillowBand * sc;

      float lx = -(0.96F - u) * wingW;
      float ly = (v - rootV) * wingH;
      float rx = lx * cosT - ly * sinT;
      float ry = lx * sinT + ly * cosT;

      float flapY = beat * (isFolded ? 5.6F : (9.6F + 7.8F * spreadU)) * reachPow * sc;
      float flapPullX = (Math.abs(beat) * (isFolded ? 1.3F : 3.4F) - beat * (isFolded ? 0.9F : 1.7F)) * reachPow * sc;
      float tiltParaY = -paraY * (isFolded ? 3.2F : 5.4F) * reach * sc;

      float finalLeftX = rx + flapPullX;
      outXY[0] = rootX + (-sideSign) * finalLeftX;
      outXY[1] = rootY + ry + flapY + flutter + tiltParaY;
   }

   /** 构建 18x16 实时弹性蒙皮网格（本体 / 幻翼残影 / 宽幅外扩魔焰气场共用）。 */
   private static void emitDeformedWingMesh(
      BufferBuilder bb,
      Matrix4f mat,
      int modeByte,
      float sideSign,
      float rootX,
      float rootY,
      float wingW,
      float wingH,
      float rootV,
      float tiltAngle,
      float time,
      float extraLag,
      float flapAmp,
      float spreadU,
      float sc,
      float paraY,
      float depthMul,
      float alpha,
      boolean isFolded
   ) {
      float sideLag = (sideSign > 0.0F ? 0.16F : 0.0F) + extraLag;
      float cosT = Mth.cos(tiltAngle);
      float sinT = Mth.sin(tiltAngle);

      int gByte = (sideSign > 0.0F) ? 255 : 0;
      int bByte = Mth.clamp(Math.round(depthMul * 255.0F), 0, 255);
      int aByte = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
      if (aByte <= 1) {
         return;
      }

      float[][] px = new float[GRID_V + 1][GRID_U + 1];
      float[][] py = new float[GRID_V + 1][GRID_U + 1];
      float[] tmp = new float[2];

      for (int iv = 0; iv <= GRID_V; iv++) {
         float v = iv / (float)GRID_V;
         for (int iu = 0; iu <= GRID_U; iu++) {
            float u = iu / (float)GRID_U;
            evalDeformedPoint(u, v, sideSign, rootX, rootY, wingW, wingH, rootV, cosT, sinT,
               time, sideLag, flapAmp, spreadU, sc, paraY, isFolded, tmp);
            px[iv][iu] = tmp[0];
            py[iv][iu] = tmp[1];
         }
      }

      for (int iv = 0; iv < GRID_V; iv++) {
         float v0 = iv / (float)GRID_V;
         float v1 = (iv + 1) / (float)GRID_V;
         for (int iu = 0; iu < GRID_U; iu++) {
            float u0 = iu / (float)GRID_U;
            float u1 = (iu + 1) / (float)GRID_U;

            float x00 = px[iv][iu],     y00 = py[iv][iu];
            float x10 = px[iv][iu + 1], y10 = py[iv][iu + 1];
            float x01 = px[iv + 1][iu], y01 = py[iv + 1][iu];
            float x11 = px[iv + 1][iu + 1], y11 = py[iv + 1][iu + 1];

            bb.vertex(mat, x00, y00, 0.0F).color(modeByte, gByte, bByte, aByte).uv(u0, v0).endVertex();
            bb.vertex(mat, x01, y01, 0.0F).color(modeByte, gByte, bByte, aByte).uv(u0, v1).endVertex();
            bb.vertex(mat, x11, y11, 0.0F).color(modeByte, gByte, bByte, aByte).uv(u1, v1).endVertex();

            bb.vertex(mat, x00, y00, 0.0F).color(modeByte, gByte, bByte, aByte).uv(u0, v0).endVertex();
            bb.vertex(mat, x11, y11, 0.0F).color(modeByte, gByte, bByte, aByte).uv(u1, v1).endVertex();
            bb.vertex(mat, x10, y10, 0.0F).color(modeByte, gByte, bByte, aByte).uv(u1, v0).endVertex();
         }
      }
   }

   /** 沿实测翼尖锚点构建宏大宽幅星渊流焰运动大拖尾丝带。 */
   private static void emitTipTrails(
      BufferBuilder bb,
      Matrix4f mat,
      int sideIdx,
      float sideSign,
      float rootX,
      float rootY,
      float wingW,
      float wingH,
      float rootV,
      float tiltAngle,
      float time,
      float extraLag,
      float flapAmp,
      float spreadU,
      float sc,
      float paraY,
      float motionEnergy,
      float[][] tips,
      float strength,
      float lengthMul,
      boolean isFolded,
      boolean isSecondary
   ) {
      if (strength <= 0.02F) {
         return;
      }
      final int segs = 12;
      float sideLag = (sideSign > 0.0F ? 0.16F : 0.0F) + extraLag;
      float cosT = Mth.cos(tiltAngle);
      float sinT = Mth.sin(tiltAngle);
      float[] tmp = new float[2];
      float[] tx = new float[segs + 1];
      float[] ty = new float[segs + 1];

      float curHistX = ROOT_HIST_X[sideIdx][0];
      float curHistY = ROOT_HIST_Y[sideIdx][0];
      float dtStep = (isFolded ? 0.032F : 0.042F) * (0.94F + 0.38F * motionEnergy);
      int gainByte = Mth.clamp(Math.round((0.78F + 0.22F * motionEnergy) * 255.0F), 0, 255);

      for (int tIdx = 0; tIdx < tips.length; tIdx++) {
         if (isSecondary && (tIdx == 0 || tIdx == 5)) {
            continue;
         }
         float tipU = tips[tIdx][0];
         float tipV = tips[tIdx][1];
         float weight = tips[tIdx][2];
         float baseHalfW = tips[tIdx][3] * (0.90F + 0.34F * motionEnergy) * sc;
         int aByte = Mth.clamp(Math.round(strength * weight * 255.0F), 0, 255);
         if (aByte <= 2) {
            continue;
         }
         // 保留 styleArg < 0.85 以走星渊流焰大拖尾分支（>=0.88 为跳动龙雷分支）
         float styleSeed = (tIdx == 1 || tIdx == 2) ? 0.80F : ((tIdx == 0) ? 0.72F : 0.42F);
         int styleByte = Mth.clamp(Math.round(styleSeed * 255.0F), 0, 255);

         float windLen = (isFolded ? 54.0F : 92.0F) * weight * lengthMul * (0.86F + 0.48F * motionEnergy) * sc;
         float dirX = sideSign * (0.74F + 0.18F * (1.0F - tipU));
         float dirY = (tipV < 0.25F) ? -0.62F : (0.14F + (tipV - 0.72F) * 0.50F - 0.30F);

         for (int k = 0; k <= segs; k++) {
            float f = k / (float)segs;
            float tk = time - k * dtStep;
            int hIdx = Math.min(HIST_LEN - 1, Math.round(f * (HIST_LEN - 1)));
            float histDx = (ROOT_HIST_X[sideIdx][hIdx] - curHistX) * 0.90F;
            float histDy = (ROOT_HIST_Y[sideIdx][hIdx] - curHistY) * 0.90F;

            evalDeformedPoint(tipU, tipV, sideSign, rootX + histDx, rootY + histDy, wingW, wingH, rootV,
               cosT, sinT, tk, sideLag, flapAmp, spreadU, sc, paraY, isFolded, tmp);

            float drift = f * (0.62F + 0.38F * f);
            float wave = Mth.sin(time * 3.8F - f * 5.4F + tIdx * 1.4F + sideLag) * (5.2F + 6.5F * f) * sc;
            tx[k] = tmp[0] + dirX * windLen * drift;
            ty[k] = tmp[1] + dirY * windLen * drift + wave * f;
         }

         float prevLx = 0.0F, prevLy = 0.0F, prevRx = 0.0F, prevRy = 0.0F;
         for (int k = 0; k <= segs; k++) {
            float f = k / (float)segs;
            float dx, dy;
            if (k == 0) {
               dx = tx[1] - tx[0]; dy = ty[1] - ty[0];
            } else if (k == segs) {
               dx = tx[segs] - tx[segs - 1]; dy = ty[segs] - ty[segs - 1];
            } else {
               dx = tx[k + 1] - tx[k - 1]; dy = ty[k + 1] - ty[k - 1];
            }
            float len = Math.max(0.01F, (float)Math.hypot(dx, dy));
            float nx = -dy / len;
            float ny = dx / len;
            float hw = baseHalfW * (0.72F + 0.42F * Mth.sin(f * Mth.PI)) * (1.0F - 0.38F * f);
            float lx = tx[k] + nx * hw;
            float ly = ty[k] + ny * hw;
            float rx = tx[k] - nx * hw;
            float ry = ty[k] - ny * hw;

            if (k > 0) {
               float u0 = (k - 1) / (float)segs;
               float u1 = f;
               bb.vertex(mat, prevLx, prevLy, 0.0F).color(MODE_TRAIL_OR_BOLT, styleByte, gainByte, aByte).uv(u0, -1.0F).endVertex();
               bb.vertex(mat, prevRx, prevRy, 0.0F).color(MODE_TRAIL_OR_BOLT, styleByte, gainByte, aByte).uv(u0,  1.0F).endVertex();
               bb.vertex(mat, rx,     ry,     0.0F).color(MODE_TRAIL_OR_BOLT, styleByte, gainByte, aByte).uv(u1,  1.0F).endVertex();

               bb.vertex(mat, prevLx, prevLy, 0.0F).color(MODE_TRAIL_OR_BOLT, styleByte, gainByte, aByte).uv(u0, -1.0F).endVertex();
               bb.vertex(mat, rx,     ry,     0.0F).color(MODE_TRAIL_OR_BOLT, styleByte, gainByte, aByte).uv(u1,  1.0F).endVertex();
               bb.vertex(mat, lx,     ly,     0.0F).color(MODE_TRAIL_OR_BOLT, styleByte, gainByte, aByte).uv(u1, -1.0F).endVertex();
            }
            prevLx = lx; prevLy = ly; prevRx = rx; prevRy = ry;
         }
      }
   }

   /** 在相邻翼指尖之间与翼尖外沿绘制高能跳动龙雷电弧（gByte=245 触发雷弧分支）。 */
   private static void emitWingLightning(
      BufferBuilder bb,
      Matrix4f mat,
      float sideSign,
      float rootX,
      float rootY,
      float wingW,
      float wingH,
      float rootV,
      float tiltAngle,
      float time,
      float extraLag,
      float flapAmp,
      float spreadU,
      float sc,
      float paraY,
      float[][] tips,
      float strength,
      boolean isFolded
   ) {
      if (strength <= 0.04F || tips.length < 2) {
         return;
      }
      float sideLag = (sideSign > 0.0F ? 0.16F : 0.0F) + extraLag;
      float cosT = Mth.cos(tiltAngle);
      float sinT = Mth.sin(tiltAngle);
      float[][] pts = new float[tips.length][2];
      for (int i = 0; i < tips.length; i++) {
         evalDeformedPoint(tips[i][0], tips[i][1], sideSign, rootX, rootY, wingW, wingH, rootV,
            cosT, sinT, time, sideLag, flapAmp, spreadU, sc, paraY, isFolded, pts[i]);
      }

      // 在相邻翼尖之间周期闪烁跳动电弧（每条电弧独立呼吸节奏，避免同时满屏）
      for (int i = 0; i < tips.length - 1; i++) {
         float pulseA = 0.5F + 0.5F * Mth.sin(time * (4.6F + i * 0.9F) + i * 2.1F + sideLag * 6.0F);
         float gate = smoothstep(0.22F, 0.86F, pulseA);
         if (gate <= 0.05F) {
            continue;
         }
         int aByte = Mth.clamp(Math.round(strength * gate * 235.0F), 0, 255);
         int seedByte = Mth.clamp(Math.round(((i + 1) / (float)tips.length) * 255.0F), 0, 255);
         emitBoltQuad(bb, mat, pts[i][0], pts[i][1], pts[i + 1][0], pts[i + 1][1], (7.5F + 2.5F * gate) * sc, seedByte, aByte);
      }
   }

   private static void emitBoltQuad(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float x1, float y1,
      float halfW, int seedByte, int aByte
   ) {
      float dx = x1 - x0;
      float dy = y1 - y0;
      float len = (float)Math.hypot(dx, dy);
      if (len < 2.0F) {
         return;
      }
      float nx = -dy / len * halfW;
      float ny = dx / len * halfW;
      bb.vertex(mat, x0 + nx, y0 + ny, 0.0F).color(MODE_TRAIL_OR_BOLT, 245, seedByte, aByte).uv(0.0F, -1.0F).endVertex();
      bb.vertex(mat, x0 - nx, y0 - ny, 0.0F).color(MODE_TRAIL_OR_BOLT, 245, seedByte, aByte).uv(0.0F,  1.0F).endVertex();
      bb.vertex(mat, x1 - nx, y1 - ny, 0.0F).color(MODE_TRAIL_OR_BOLT, 245, seedByte, aByte).uv(1.0F,  1.0F).endVertex();

      bb.vertex(mat, x0 + nx, y0 + ny, 0.0F).color(MODE_TRAIL_OR_BOLT, 245, seedByte, aByte).uv(0.0F, -1.0F).endVertex();
      bb.vertex(mat, x1 - nx, y1 - ny, 0.0F).color(MODE_TRAIL_OR_BOLT, 245, seedByte, aByte).uv(1.0F,  1.0F).endVertex();
      bb.vertex(mat, x1 + nx, y1 + ny, 0.0F).color(MODE_TRAIL_OR_BOLT, 245, seedByte, aByte).uv(1.0F, -1.0F).endVertex();
   }

   /** 在翼尖与腕角处绘制醒目旋转八芒十字星芒。 */
   private static void emitTipFrontSparks(
      BufferBuilder bb,
      Matrix4f mat,
      float sideSign,
      float rootX,
      float rootY,
      float wingW,
      float wingH,
      float rootV,
      float tiltAngle,
      float time,
      float extraLag,
      float flapAmp,
      float spreadU,
      float sc,
      float paraY,
      float motionEnergy,
      float[][] tips,
      float strength,
      boolean isFolded
   ) {
      if (strength <= 0.02F) {
         return;
      }
      float sideLag = (sideSign > 0.0F ? 0.16F : 0.0F) + extraLag;
      float cosT = Mth.cos(tiltAngle);
      float sinT = Mth.sin(tiltAngle);
      float[] tmp = new float[2];

      for (int i = 0; i < tips.length; i++) {
         evalDeformedPoint(tips[i][0], tips[i][1], sideSign, rootX, rootY, wingW, wingH, rootV,
            cosT, sinT, time, sideLag, flapAmp, spreadU, sc, paraY, isFolded, tmp);
         float twinkle = 0.68F + 0.32F * Mth.sin(time * 3.6F + i * 1.75F + sideLag * 4.0F);
         float baseR = isFolded ? 8.5F : 11.5F;
         float rad = (baseR + 5.2F * tips[i][2] + 3.2F * motionEnergy) * (0.84F + 0.26F * twinkle) * sc;
         int aByte = Mth.clamp(Math.round(strength * tips[i][2] * twinkle * 255.0F), 0, 255);
         if (aByte <= 2) {
            continue;
         }
         int gByte = ((i & 1) == 0) ? 238 : 162;
         emitBillboardQuad(bb, mat, tmp[0], tmp[1], rad, MODE_SPARK, gByte, 255, aByte);
      }
   }

   /** 沿翼缘与大拖尾外侧成群飘散的旋转微星与上升火雨星烬。 */
   private static void emitWingEmbers(
      BufferBuilder bb,
      Matrix4f mat,
      float sideSign,
      float rootX,
      float rootY,
      float wingW,
      float wingH,
      float rootV,
      float time,
      float sc,
      int count,
      float strength
   ) {
      if (strength <= 0.02F) {
         return;
      }
      for (int i = 0; i < count; i++) {
         float seed = i * 1.61803F + (sideSign > 0.0F ? 3.17F : 0.0F);
         float cycle = (time * (0.32F + (i % 4) * 0.06F) + seed) % 1.0F;
         if (cycle < 0.0F) {
            cycle += 1.0F;
         }
         float uFrac = 0.22F + 0.92F * ((i + 0.5F) / count);
         float vFrac = 0.18F + 0.78F * (Mth.sin(seed * 2.3F) * 0.5F + 0.5F);

         float bx = rootX + sideSign * (wingW * uFrac + cycle * 42.0F * sc);
         float by = rootY + (vFrac - rootV) * wingH - cycle * 46.0F * sc + Mth.sin(time * 2.8F + seed) * 7.0F * sc;
         float env = Mth.sin(cycle * Mth.PI);
         boolean isMiniStar = (i % 2 == 0);
         float rad = (isMiniStar ? (5.2F + 3.6F * (1.0F - cycle)) : (2.4F + 2.4F * (1.0F - cycle))) * sc;
         int aByte = Mth.clamp(Math.round(env * strength * 255.0F), 0, 255);
         if (aByte <= 2) {
            continue;
         }
         int gByte = isMiniStar ? (((i % 4) == 0) ? 232 : 158) : (((i & 1) == 0) ? 105 : 36);
         emitBillboardQuad(bb, mat, bx, by, rad, MODE_SPARK, gByte, 255, aByte);
      }
   }

   private static void emitBillboardQuad(
      BufferBuilder bb, Matrix4f mat, float cx, float cy, float rad,
      int rByte, int gByte, int bByte, int aByte
   ) {
      bb.vertex(mat, cx - rad, cy - rad, 0.0F).color(rByte, gByte, bByte, aByte).uv(0.0F, 0.0F).endVertex();
      bb.vertex(mat, cx - rad, cy + rad, 0.0F).color(rByte, gByte, bByte, aByte).uv(0.0F, 1.0F).endVertex();
      bb.vertex(mat, cx + rad, cy + rad, 0.0F).color(rByte, gByte, bByte, aByte).uv(1.0F, 1.0F).endVertex();

      bb.vertex(mat, cx - rad, cy - rad, 0.0F).color(rByte, gByte, bByte, aByte).uv(0.0F, 0.0F).endVertex();
      bb.vertex(mat, cx + rad, cy + rad, 0.0F).color(rByte, gByte, bByte, aByte).uv(1.0F, 1.0F).endVertex();
      bb.vertex(mat, cx + rad, cy - rad, 0.0F).color(rByte, gByte, bByte, aByte).uv(1.0F, 0.0F).endVertex();
   }

   private static float smoothstep(float edge0, float edge1, float x) {
      float t = Mth.clamp((x - edge0) / Math.max(1.0e-5F, edge1 - edge0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private static void setVec4(ShaderInstance shader, String name, float x, float y, float z, float w) {
      if (shader.getUniform(name) != null) {
         shader.getUniform(name).set(x, y, z, w);
      }
   }
}
