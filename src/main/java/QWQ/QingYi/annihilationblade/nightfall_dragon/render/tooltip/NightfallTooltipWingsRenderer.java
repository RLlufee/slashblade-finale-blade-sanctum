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
 * 基于双姿态黑曜魔龙翼贴图与四通道语义掩码，通过 {@code 18x16} 弹性蒙皮网格实现：
 * <ul>
 *   <li>一态垂披合拢翼与二/三态舒展翼的平滑交叉形变过渡；</li>
 *   <li>翼根锁定于碑框后方、翼尖带气动相位滞后与翼膜微风起伏的 2.5D 实时扇动；</li>
 *   <li>三态专属后下方次翼错位叠展（四翼构图）与翼缘解析圆形龙烬微粒；</li>
 *   <li>左右翼按屏边余量独立收敛防裁切，以及展开副碑时外移环抱拱翼。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipWingsRenderer {
   private static final int GRID_U = 18;
   private static final int GRID_V = 16;

   // 两套资产的肩根锚点在贴图中的归一化纵坐标（右缘 u ≈ 0.96）
   private static final float FOLDED_ROOT_V = 0.255F;
   private static final float SPREAD_ROOT_V = 0.319F;
   private static final float FOLDED_ASPECT = 384.0F / 628.0F;
   private static final float SPREAD_ASPECT = 512.0F / 532.0F;

   private NightfallTooltipWingsRenderer() {
   }

   /** 在 Layer 0（石碑本体之前）合批绘制左右对称三态魔龙翼与翼缘微烬。 */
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

      // 一态合拢翼 -> 二/三态舒展翼交叉淡入淡出权重
      float foldedAlpha = 1.0F - smoothstep(0.06F, 0.44F, u);
      float spreadAlpha = smoothstep(0.08F, 0.46F, u);
      if (spreadTex <= 0) {
         foldedAlpha = 1.0F;
         spreadAlpha = 0.0F;
      } else if (foldedTex <= 0) {
         foldedAlpha = 0.0F;
         spreadAlpha = 1.0F;
      }
      // 三态专属后下方次翼（与主展翼复用 WING_SPREAD 资产）
      float secondaryAlpha = (spreadTex > 0) ? (smoothstep(0.05F, 0.72F, fPurp) * spreadAlpha) : 0.0F;

      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(() -> shader);

      Matrix4f mat = graphics.pose().last().pose();

      // 1. 三态次翼（位于主展翼后下方，先绘制建立纵深层次）
      if (secondaryAlpha > 0.02F) {
         bindWingPass(shader, spreadTex, spreadMask,
            texPool.textureWidth(NightfallTooltipTextures.Asset.WING_SPREAD),
            texPool.textureHeight(NightfallTooltipTextures.Asset.WING_SPREAD),
            state, 1.0F, u);
         BufferBuilder bb = Tesselator.getInstance().getBuilder();
         bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
         boolean any = false;
         for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
            float s = (sideIdx == 0) ? -1.0F : 1.0F;
            float avail = (s < 0.0F) ? availLeft : availRight;
            if (avail < 26.0F * sc) {
               continue;
            }
            float baseH = 192.0F * sc;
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
            emitDeformedWingMesh(
               bb, mat, s, ox, oy,
               baseW * spanScale, baseH * (0.92F + 0.08F * spanScale),
               SPREAD_ROOT_V, -0.26F,
               time, 0.85F, 0.86F, 1.0F, sc, paraY,
               0.60F, secondaryAlpha * edgeAlpha * 0.92F, false
            );
            any = true;
         }
         if (any) {
            BufferUploader.drawWithShader(bb.end());
         } else {
            bb.end().release();
         }
      }

      // 2. 主翼：一态垂披合拢翼（含切态初期抬腕舒展过渡）
      if (foldedAlpha > 0.02F && foldedTex > 0) {
         bindWingPass(shader, foldedTex, foldedMask,
            texPool.textureWidth(NightfallTooltipTextures.Asset.WING_FOLDED),
            texPool.textureHeight(NightfallTooltipTextures.Asset.WING_FOLDED),
            state, 0.0F, u);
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
            float baseH = (242.0F + 14.0F * morphOut) * sc;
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
            emitDeformedWingMesh(
               bb, mat, s, ox, oy,
               baseW * spanScale, baseH,
               FOLDED_ROOT_V, 0.06F * morphOut,
               time, 0.0F, 0.34F + 0.35F * morphOut, 0.0F, sc, paraY,
               1.0F, foldedAlpha * edgeAlpha, true
            );
            // 一态克制暗紫翼缘微尘
            emitWingEmbers(bb, mat, s, ox, oy, baseW * spanScale, baseH, FOLDED_ROOT_V, time, sc, 4, 0.24F * foldedAlpha * edgeAlpha);
            any = true;
         }
         if (any) {
            BufferUploader.drawWithShader(bb.end());
         } else {
            bb.end().release();
         }
      }

      // 3. 主翼：二/三态凌空舒展翼（二态黑曜熔金金缮，三态更宏大舒展并伴星渊裂隙）
      if (spreadAlpha > 0.02F && spreadTex > 0) {
         bindWingPass(shader, spreadTex, spreadMask,
            texPool.textureWidth(NightfallTooltipTextures.Asset.WING_SPREAD),
            texPool.textureHeight(NightfallTooltipTextures.Asset.WING_SPREAD),
            state, 0.0F, u);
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
            float baseH = Mth.lerp(formGrow, 240.0F, 266.0F) * sc;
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
            float liftTilt = Mth.lerp(spreadAlpha, -0.14F, 0.03F + 0.06F * formGrow);
            emitDeformedWingMesh(
               bb, mat, s, ox, oy,
               baseW * spanScale, baseH * (0.93F + 0.07F * spanScale),
               SPREAD_ROOT_V, liftTilt,
               time, 0.0F, 0.72F + 0.28F * formGrow, u, sc, paraY,
               1.0F, spreadAlpha * edgeAlpha, false
            );
            // 二/三态柔和解析圆形翼缘龙烬与星屑微粒
            float emberStrength = (0.48F + 0.26F * Math.max(kGold, fPurp)) * spreadAlpha * edgeAlpha;
            emitWingEmbers(bb, mat, s, ox, oy, baseW * spanScale, baseH, SPREAD_ROOT_V, time, sc, 7, emberStrength);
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

   private static void bindWingPass(
      ShaderInstance shader,
      int colorTex,
      int maskTex,
      int texW,
      int texH,
      NightfallTooltipState state,
      float isSecondary,
      float spreadProgress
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
      setVec4(shader, "WingTexInfo", 1.0F / Math.max(1, texW), 1.0F / Math.max(1, texH), maskTex > 0 ? 1.0F : 0.0F, 0.0F);
   }

   /**
    * 构建 18x16 实时弹性蒙皮网格：肩根锁定于石碑背后，越向外侧翼尖气动相位滞后与翼膜鼓风幅度越大。
    * 原图均为左翼（u=1 翼根, u=0 翼尖），通过 sideSign(-1 左 / +1 右) 对称镜像并传递镜像标志修正受光法线。
    */
   private static void emitDeformedWingMesh(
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
      float depthMul,
      float alpha,
      boolean isFolded
   ) {
      float sideLag = (sideSign > 0.0F ? 0.16F : 0.0F) + extraLag;
      float cosT = Mth.cos(tiltAngle);
      float sinT = Mth.sin(tiltAngle);

      int rByte = 0; // mode < 0.5 -> wing mesh
      int gByte = (sideSign > 0.0F) ? 255 : 0; // mirror flag for normal X flip
      int bByte = Mth.clamp(Math.round(depthMul * 255.0F), 0, 255);
      int aByte = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
      if (aByte <= 1) {
         return;
      }

      float[][] px = new float[GRID_V + 1][GRID_U + 1];
      float[][] py = new float[GRID_V + 1][GRID_U + 1];

      for (int iv = 0; iv <= GRID_V; iv++) {
         float v = iv / (float)GRID_V;
         float dyLocalBase = (v - rootV) * wingH;
         float memBillowBand = smoothstep(0.22F, 0.82F, v);
         for (int iu = 0; iu <= GRID_U; iu++) {
            float u = iu / (float)GRID_U;
            // reach = 0 在右缘肩根，reach = 1 在最外侧翼尖
            float reach = Mth.clamp((0.96F - u) / 0.96F, 0.0F, 1.0F);
            float reachPow = reach * (float)Math.sqrt(reach);

            // 主扇动气动相位滞后波（翼根幅度小，外缘指尖延迟增大）
            float phase = time * 1.36F - reach * 1.42F - v * 0.48F - sideLag;
            float beatMain = Mth.sin(phase) + 0.16F * Mth.sin(2.0F * phase);
            float beatSlow = Mth.sin(time * 0.58F - reach * 0.72F + 0.9F) * 0.26F;
            float beat = (beatMain + beatSlow) * flapAmp;

            // 翼膜中下段迎风轻颤起伏
            float flutter = Mth.sin(time * 2.55F - u * 4.4F + v * 3.2F + sideLag)
               * (isFolded ? 0.9F : (1.5F + 2.2F * spreadU)) * reachPow * memBillowBand * sc;

            // 局部基准坐标（先在左翼空间计算，最后按 sideSign 映射左右）
            float lx = -(0.96F - u) * wingW;
            float ly = dyLocalBase;

            // 绕肩根轻度仰俯旋角
            float rx = lx * cosT - ly * sinT;
            float ry = lx * sinT + ly * cosT;

            // 叠加弹性扇动、物理弧长微缩、翼膜鼓风与鼠标俯仰视差
            float flapY = beat * (isFolded ? 5.2F : (8.8F + 7.2F * spreadU)) * reachPow * sc;
            float flapPullX = (Math.abs(beat) * (isFolded ? 1.2F : 3.2F) - beat * (isFolded ? 0.8F : 1.6F)) * reachPow * sc;
            float tiltParaY = -paraY * (isFolded ? 3.2F : 5.4F) * reach * sc;

            float finalLeftX = rx + flapPullX;
            float finalY = ry + flapY + flutter + tiltParaY;

            // sideSign = -1 时向左伸展（finalLeftX <= 0 直接相加）；sideSign = +1 时镜像向右
            px[iv][iu] = rootX + (-sideSign) * finalLeftX;
            py[iv][iu] = rootY + finalY;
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

            bb.vertex(mat, x00, y00, 0.0F).color(rByte, gByte, bByte, aByte).uv(u0, v0).endVertex();
            bb.vertex(mat, x01, y01, 0.0F).color(rByte, gByte, bByte, aByte).uv(u0, v1).endVertex();
            bb.vertex(mat, x11, y11, 0.0F).color(rByte, gByte, bByte, aByte).uv(u1, v1).endVertex();

            bb.vertex(mat, x00, y00, 0.0F).color(rByte, gByte, bByte, aByte).uv(u0, v0).endVertex();
            bb.vertex(mat, x11, y11, 0.0F).color(rByte, gByte, bByte, aByte).uv(u1, v1).endVertex();
            bb.vertex(mat, x10, y10, 0.0F).color(rByte, gByte, bByte, aByte).uv(u1, v0).endVertex();
         }
      }
   }

   /** 沿翼缘弧区缓缓飘散的柔和解析圆形龙烬 / 星屑微粒。 */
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
         float cycle = (time * (0.28F + (i % 3) * 0.07F) + seed) % 1.0F;
         if (cycle < 0.0F) {
            cycle += 1.0F;
         }
         float uFrac = 0.14F + 0.72F * ((i + 0.5F) / count);
         float vFrac = 0.36F + 0.54F * Mth.sin(seed * 2.3F) * 0.5F + 0.27F;

         float bx = rootX + sideSign * (wingW * uFrac + cycle * 12.0F * sc);
         float by = rootY + (vFrac - rootV) * wingH - cycle * 22.0F * sc + Mth.sin(time * 2.1F + seed) * 3.5F * sc;
         float env = Mth.sin(cycle * Mth.PI);
         float rad = (1.6F + 1.5F * (1.0F - cycle) + (i % 2) * 0.6F) * sc;
         int aByte = Mth.clamp(Math.round(env * strength * 255.0F), 0, 255);
         if (aByte <= 2) {
            continue;
         }
         int gByte = ((i & 1) == 0) ? 255 : 0; // 三态下交替紫/古金微星

         bb.vertex(mat, bx - rad, by - rad, 0.0F).color(255, gByte, 255, aByte).uv(0.0F, 0.0F).endVertex();
         bb.vertex(mat, bx - rad, by + rad, 0.0F).color(255, gByte, 255, aByte).uv(0.0F, 1.0F).endVertex();
         bb.vertex(mat, bx + rad, by + rad, 0.0F).color(255, gByte, 255, aByte).uv(1.0F, 1.0F).endVertex();

         bb.vertex(mat, bx - rad, by - rad, 0.0F).color(255, gByte, 255, aByte).uv(0.0F, 0.0F).endVertex();
         bb.vertex(mat, bx + rad, by + rad, 0.0F).color(255, gByte, 255, aByte).uv(1.0F, 1.0F).endVertex();
         bb.vertex(mat, bx + rad, by - rad, 0.0F).color(255, gByte, 255, aByte).uv(1.0F, 0.0F).endVertex();
      }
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
