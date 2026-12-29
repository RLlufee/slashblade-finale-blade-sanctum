package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * 魔龙夜陨 Tooltip 3.0 Layer 2b 碑内 X 形多层囚龙重链、碑外压龙短链与 Layer 4 破链崩飞物理渲染器。
 * <p>
 * <ul>
 *   <li>碑内 6 条囚龙重链通过物理像素 {@code glScissor} 裁切在雕花金属内窗范围之内，不刺穿边框外缘；</li>
 *   <li>每枚链环合批绘制投射阴影、锻铁主体、上缘金属反光半弧与重链封印紫印，进入文字区后渐隐以维持文字对比度；</li>
 *   <li>一态切至二/三态时按各链节真实位置释放 42 枚抛物线重力铁环，于 Layer 4 顶层合批飞散消隐。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipChainsRenderer {
   private static final int ELLIPSE_SEGS = 14;
   private static final int ARC_SEGS = 8;

   private record ChainSeg(
      float x1, float y1, float x2, float y2,
      float sag, boolean heavy, boolean dimUnderText, float baseAlpha
   ) {
   }

   private NightfallTooltipChainsRenderer() {
   }

   /** 从一态破链瞬间沿 6 条碑内链与 2 条碑外压龙链释放崩断铁环粒子。 */
   public static void triggerBreakBurst(
      NightfallTooltipLayout.SteleRect box,
      float sc,
      NightfallTooltipState state
   ) {
      ChainSeg[] inner = buildInnerChains(box, sc);
      ChainSeg[] outer = buildOuterChains(box, sc);
      float midX = box.x() + box.w() * 0.50F;
      emitBurstForArray(inner, midX, sc, state);
      emitBurstForArray(outer, midX, sc, state);
   }

   private static void emitBurstForArray(
      ChainSeg[] segs,
      float midX,
      float sc,
      NightfallTooltipState state
   ) {
      for (ChainSeg seg : segs) {
         int cnt = seg.heavy() ? 9 : 4;
         for (int i = 1; i <= cnt; i++) {
            float t = i / (float)(cnt + 1);
            float px = evalX(seg, t);
            float py = evalY(seg, t);
            float dirX = (px < midX) ? -1.0F : 1.0F;
            float vx = dirX * (1.8F + state.nextRand01() * 4.2F) * 60.0F * sc;
            float vy = -(1.8F + state.nextRand01() * 3.6F) * 60.0F * sc;
            float rot = state.nextRand01() * Mth.TWO_PI;
            float vr = (state.nextRand01() - 0.5F) * 26.0F;
            state.spawnBrokenLink(px, py, vx, vy, rot, vr, sc);
         }
      }
   }

   /** 在 Layer 2b 绘制碑内囚龙重链（裁切至内窗）与一态碑外两角压龙短斜链。 */
   public static void renderSteleChains(
      GuiGraphics graphics,
      NightfallTooltipLayout.ComputedLayout layout,
      int formId,
      NightfallTooltipState state,
      float shakePxX,
      float shakePxY
   ) {
      if (formId != 0 && formId != 1) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      int fbW = mc != null && mc.getWindow() != null ? mc.getWindow().getWidth() : layout.guiW();
      int fbH = mc != null && mc.getWindow() != null ? mc.getWindow().getHeight() : layout.guiH();
      renderSteleChains(graphics, layout, formId, state, shakePxX, shakePxY, fbW, fbH);
   }

   /** 指定物理帧缓冲尺寸的 Layer 2b 链条渲染入口（便于离屏校验复用）。 */
   public static void renderSteleChains(
      GuiGraphics graphics,
      NightfallTooltipLayout.ComputedLayout layout,
      int formId,
      NightfallTooltipState state,
      float shakePxX,
      float shakePxY,
      int fbW,
      int fbH
   ) {
      if (formId != 0 && formId != 1) {
         return;
      }
      NightfallTooltipLayout.SteleRect box = layout.main();
      float sc = layout.scale();
      float time = state.elapsedSec();
      float chOffX = state.paraX() * 2.5F * sc;
      float chOffY = state.paraY() * 1.9F * sc;
      float shOffX = (2.6F + state.paraX() * 2.8F) * sc;
      float shOffY = (4.6F + state.paraY() * 2.2F) * sc;

      // 计算内窗物理像素裁切区域（叠加整碑震动位移，原点为左下角）
      float clipX0 = box.x() + 13.0F * sc + shakePxX;
      float clipY0 = box.y() + 13.0F * sc + shakePxY;
      float clipX1 = box.x() + box.w() - 13.0F * sc + shakePxX;
      float clipY1 = box.y() + box.h() - 13.0F * sc + shakePxY;
      float scaleX = fbW / Math.max(1.0F, (float)layout.guiW());
      float scaleY = fbH / Math.max(1.0F, (float)layout.guiH());
      int scx = Mth.floor(clipX0 * scaleX);
      int scy = Mth.floor((layout.guiH() - clipY1) * scaleY);
      int scw = Math.max(0, Mth.ceil(clipX1 * scaleX) - scx);
      int sch = Math.max(0, Mth.ceil((layout.guiH() - clipY0) * scaleY) - scy);

      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();

      // 1. 碑内链条、四壁承力锚环与龙吻菱形锁扣（物理像素 Scissor 裁切）
      if (scw > 0 && sch > 0) {
         GL11.glEnable(GL11.GL_SCISSOR_TEST);
         GL11.glScissor(scx, scy, scw, sch);
         try {
            bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            if (formId == 0) {
               ChainSeg[] innerSegs = buildInnerChains(box, sc);
               for (ChainSeg seg : innerSegs) {
                  float len = Mth.sqrt((seg.x2() - seg.x1()) * (seg.x2() - seg.x1()) + (seg.y2() - seg.y1()) * (seg.y2() - seg.y1()));
                  int links = Math.max(7, Math.round(len / ((seg.heavy() ? 12.2F : 11.2F) * sc)));
                  float rx = (len / links) * 0.68F;
                  for (int i = 1; i < links; i++) {
                     float t0 = i / (float)links;
                     float t1 = Math.min(1.0F, t0 + 0.03F);
                     float p0x = evalX(seg, t0);
                     float p0y = evalY(seg, t0);
                     float p1x = evalX(seg, t1);
                     float p1y = evalY(seg, t1);
                     float ang = (float)Mth.atan2(p1y - p0y, p1x - p0x);

                     float textFade = 1.0F;
                     if (seg.dimUnderText()) {
                        float dy = p0y - (box.y() + 130.0F * sc);
                        if (dy > 0.0F) {
                           textFade = Math.max(0.30F, 1.0F - dy / (115.0F * sc));
                        }
                     }
                     boolean flat = (i % 2 == 0);
                     float ry = (flat ? (seg.heavy() ? 3.6F : 2.6F) : 1.45F) * sc;
                     float glowA = (seg.heavy() && i % 3 == 0) ? (0.30F * textFade) : 0.0F;
                     float alpha = seg.baseAlpha() * textFade;
                     emitIronLink(bb, mat, p0x + chOffX, p0y + chOffY, ang, rx, ry, flat, glowA, alpha, shOffX, shOffY, sc);
                  }
               }

               // 左右碑壁 4 枚承力暗铁锚环
               float[][] anchors = {
                  { box.x() + 12.0F * sc, box.y() + 24.0F * sc },
                  { box.x() + box.w() - 12.0F * sc, box.y() + 24.0F * sc },
                  { box.x() + 12.0F * sc, box.y() + 64.0F * sc },
                  { box.x() + box.w() - 12.0F * sc, box.y() + 64.0F * sc }
               };
               for (float[] anc : anchors) {
                  float ax = anc[0] + chOffX;
                  float ay = anc[1] + chOffY;
                  emitFilledDisk(bb, mat, ax, ay, 5.2F * sc, 20, 15, 29, 255);
                  emitEllipseStroke(bb, mat, ax, ay, 0.0F, 5.2F * sc, 5.2F * sc, 1.1F * sc, 170, 156, 198, 108);
                  emitFilledDisk(bb, mat, ax, ay, 1.8F * sc, 164, 72, 248, 108);
               }

               // 主 X 正中（龙吻位置）锻铁菱形封印锁扣 + 投射暗影 + 呼吸紫芯
               float cx = box.x() + box.w() * 0.50F + chOffX;
               float cy = box.y() + 116.5F * sc + chOffY;
               emitDiamondFilled(bb, mat, cx + shOffX * 0.85F, cy + shOffY * 0.85F, 10.5F * sc, 2, 0, 7, 199);
               emitDiamondFilled(bb, mat, cx, cy, 9.5F * sc, 24, 19, 34, 255);
               emitDiamondStroke(bb, mat, cx, cy, 9.5F * sc, 1.15F * sc, 176, 162, 204, 115);
               float sealPulse = 0.55F + 0.45F * Mth.sin(time * 2.1F);
               emitDiamondFilled(bb, mat, cx, cy, 3.6F * sc, 172, 76, 255, Math.round(133.0F * sealPulse));
            } else {
               // 二态破链后，内腔上侧两壁残留 3 节短截断链随风轻晃
               float[] sides = { 1.0F, -1.0F };
               float[] axArr = { box.x() + 11.0F * sc, box.x() + box.w() - 11.0F * sc };
               float ay = box.y() + 28.0F * sc;
               for (int idx = 0; idx < 2; idx++) {
                  float side = sides[idx];
                  float ax = axArr[idx];
                  float sway = Mth.sin(time * 2.1F + side * 1.7F) * 0.09F;
                  for (int k = 1; k <= 3; k++) {
                     boolean flat = (k % 2 == 0);
                     float lx = ax + (side * 4.0F + Mth.sin(sway) * k * 7.0F) * sc + chOffX;
                     float ly = ay + (k * 8.6F) * sc + chOffY;
                     emitIronLink(
                        bb, mat, lx, ly, Mth.HALF_PI + sway,
                        4.5F * sc, (flat ? 2.8F : 1.4F) * sc, flat,
                        0.0F, 0.72F, shOffX * 0.7F, shOffY * 0.7F, sc
                     );
                  }
               }
            }
            BufferUploader.drawWithShader(bb.end());
         } finally {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
         }
      }

      // 2. 碑外两角压龙短斜链（仅一态，不裁切以衔接外框角落与蛰伏双盘龙）
      if (formId == 0) {
         bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
         ChainSeg[] outerSegs = buildOuterChains(box, sc);
         for (ChainSeg seg : outerSegs) {
            float len = Mth.sqrt((seg.x2() - seg.x1()) * (seg.x2() - seg.x1()) + (seg.y2() - seg.y1()) * (seg.y2() - seg.y1()));
            int links = Math.max(6, Math.round(len / (11.0F * sc)));
            float rx = (len / links) * 0.68F;
            for (int i = 1; i < links; i++) {
               float t0 = i / (float)links;
               float t1 = Math.min(1.0F, t0 + 0.03F);
               float p0x = evalX(seg, t0);
               float p0y = evalY(seg, t0);
               float p1x = evalX(seg, t1);
               float p1y = evalY(seg, t1);
               float ang = (float)Mth.atan2(p1y - p0y, p1x - p0x);
               float endFade = Math.min(1.0F, t0 * 3.8F);
               boolean flat = (i % 2 == 0);
               float ry = (flat ? 2.8F : 1.4F) * sc;
               float glowA = (i % 3 == 0) ? 0.28F : 0.0F;
               emitIronLink(bb, mat, p0x, p0y, ang, rx, ry, flat, glowA, endFade, 0.0F, 2.5F * sc, sc);
            }
         }
         BufferUploader.drawWithShader(bb.end());
      }
   }

   /** 在 Layer 4 最顶层合批绘制所有处于抛物线飞行中的崩断铁环。 */
   public static void renderBrokenLinks(GuiGraphics graphics, NightfallTooltipState state) {
      List<NightfallTooltipState.BrokenLink> links = state.brokenLinks();
      if (links.isEmpty()) {
         return;
      }

      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      for (int i = 0; i < links.size(); i++) {
         NightfallTooltipState.BrokenLink lk = links.get(i);
         float alpha = Mth.clamp(lk.life, 0.0F, 1.0F);
         if (alpha <= 0.02F) {
            continue;
         }
         float sc = lk.scale;
         // 崩飞铁环保留炽热熔金微印，随寿命淡出
         float glowA = 0.42F * alpha;
         emitIronLink(bb, mat, lk.x, lk.y, lk.rot, 5.4F * sc, 2.8F * sc, true, glowA, alpha, 1.5F * sc, 3.2F * sc, sc);
      }
      BufferUploader.drawWithShader(bb.end());
   }

   private static ChainSeg[] buildInnerChains(NightfallTooltipLayout.SteleRect box, float sc) {
      float x0 = box.x();
      float y0 = box.y();
      float w = box.w();
      return new ChainSeg[] {
         // 深层交叉底网（低对比度，位于文字层下方强化纵深）
         new ChainSeg(x0 + 6.0F * sc, y0 + 168.0F * sc, x0 + w - 6.0F * sc, y0 + 298.0F * sc, 3.0F * sc, false, true, 0.40F),
         new ChainSeg(x0 + w - 6.0F * sc, y0 + 168.0F * sc, x0 + 6.0F * sc, y0 + 298.0F * sc, 3.0F * sc, false, true, 0.40F),
         // 上方倒 V 压角链（高于魔龙双眼）
         new ChainSeg(x0 + 6.0F * sc, y0 + 62.0F * sc, x0 + w * 0.78F, y0 + 5.0F * sc, 1.8F * sc, false, false, 0.88F),
         new ChainSeg(x0 + w - 6.0F * sc, y0 + 62.0F * sc, x0 + w * 0.22F, y0 + 5.0F * sc, 1.8F * sc, false, false, 0.88F),
         // 核心大 X 囚龙重链（交锁于龙吻处）
         new ChainSeg(x0 + 5.0F * sc, y0 + 20.0F * sc, x0 + w - 5.0F * sc, y0 + 206.0F * sc, 3.0F * sc, true, true, 0.96F),
         new ChainSeg(x0 + w - 5.0F * sc, y0 + 20.0F * sc, x0 + 5.0F * sc, y0 + 206.0F * sc, 3.0F * sc, true, true, 0.96F)
      };
   }

   private static ChainSeg[] buildOuterChains(NightfallTooltipLayout.SteleRect box, float sc) {
      float x0 = box.x();
      float y0 = box.y();
      float w = box.w();
      float h = box.h();
      return new ChainSeg[] {
         new ChainSeg(x0 + w + 34.0F * sc, y0 + 44.0F * sc, x0 + w - 40.0F * sc, y0 - 2.0F * sc, 1.4F * sc, false, false, 1.0F),
         new ChainSeg(x0 - 34.0F * sc, y0 + h - 44.0F * sc, x0 + 42.0F * sc, y0 + h + 2.0F * sc, 1.4F * sc, false, false, 1.0F)
      };
   }

   private static float evalX(ChainSeg s, float t) {
      return s.x1() + (s.x2() - s.x1()) * t;
   }

   private static float evalY(ChainSeg s, float t) {
      return s.y1() + (s.y2() - s.y1()) * t + Mth.sin(t * Mth.PI) * s.sag();
   }

   private static void emitIronLink(
      BufferBuilder bb,
      Matrix4f mat,
      float x, float y, float ang,
      float rx, float ry,
      boolean flat,
      float glowAlpha,
      float alphaMul,
      float shadowOffX, float shadowOffY,
      float sc
   ) {
      if (alphaMul <= 0.02F) {
         return;
      }
      // 1. 偏移深阴影（投射在下层龙头与黑曜石底片上）
      int shadA = clampByte(Math.round(199.0F * alphaMul));
      emitEllipseStroke(bb, mat, x + shadowOffX, y + shadowOffY, ang, rx, ry, (flat ? 5.2F : 3.4F) * sc, 2, 0, 7, shadA);

      // 2. 锻铁环本体
      int bodyR = flat ? 32 : 19;
      int bodyG = flat ? 26 : 14;
      int bodyB = flat ? 42 : 27;
      int bodyA = clampByte(Math.round(255.0F * alphaMul));
      emitEllipseStroke(bb, mat, x, y, ang, rx, ry, (flat ? 3.5F : 2.3F) * sc, bodyR, bodyG, bodyB, bodyA);

      // 3. 上缘金属反光弧（局部坐标 y 偏 -0.5*sc，角度 PI*1.05..PI*1.95）
      int hiR = flat ? 182 : 130;
      int hiG = flat ? 170 : 120;
      int hiB = flat ? 206 : 152;
      int hiA = clampByte(Math.round((flat ? 117.0F : 72.0F) * alphaMul));
      emitEllipseArcStroke(
         bb, mat, x, y, ang, 0.0F, -0.5F * sc,
         rx * 0.90F, ry * 0.85F, 0.85F * sc,
         Mth.PI * 1.05F, Mth.PI * 1.95F,
         hiR, hiG, hiB, hiA
      );

      // 4. 重链与崩断环微紫封印内印
      if (glowAlpha > 0.02F) {
         int glA = clampByte(Math.round(glowAlpha * 255.0F * alphaMul));
         emitEllipseStroke(bb, mat, x, y, ang, rx * 0.76F, ry * 0.68F, 0.72F * sc, 182, 86, 255, glA);
      }
   }

   private static void emitEllipseStroke(
      BufferBuilder bb,
      Matrix4f mat,
      float cx, float cy, float rot,
      float rx, float ry, float width,
      int r, int g, int b, int a
   ) {
      if (a <= 1) {
         return;
      }
      float cosR = Mth.cos(rot);
      float sinR = Mth.sin(rot);
      float hw = width * 0.5F;
      float rxIn = Math.max(0.1F, rx - hw);
      float ryIn = Math.max(0.1F, ry - hw);
      float rxOut = rx + hw;
      float ryOut = ry + hw;

      float prevIx = 0.0F, prevIy = 0.0F, prevOx = 0.0F, prevOy = 0.0F;
      for (int i = 0; i <= ELLIPSE_SEGS; i++) {
         float th = (i / (float)ELLIPSE_SEGS) * Mth.TWO_PI;
         float ct = Mth.cos(th);
         float st = Mth.sin(th);
         float lix = ct * rxIn;
         float liy = st * ryIn;
         float lox = ct * rxOut;
         float loy = st * ryOut;

         float ix = cx + lix * cosR - liy * sinR;
         float iy = cy + lix * sinR + liy * cosR;
         float ox = cx + lox * cosR - loy * sinR;
         float oy = cy + lox * sinR + loy * cosR;

         if (i > 0) {
            emitTri(bb, mat, prevIx, prevIy, prevOx, prevOy, ox, oy, r, g, b, a);
            emitTri(bb, mat, prevIx, prevIy, ox, oy, ix, iy, r, g, b, a);
         }
         prevIx = ix;
         prevIy = iy;
         prevOx = ox;
         prevOy = oy;
      }
   }

   private static void emitEllipseArcStroke(
      BufferBuilder bb,
      Matrix4f mat,
      float cx, float cy, float rot,
      float localOffX, float localOffY,
      float rx, float ry, float width,
      float aStart, float aEnd,
      int r, int g, int b, int a
   ) {
      if (a <= 1) {
         return;
      }
      float cosR = Mth.cos(rot);
      float sinR = Mth.sin(rot);
      float hw = width * 0.5F;
      float rxIn = Math.max(0.1F, rx - hw);
      float ryIn = Math.max(0.1F, ry - hw);
      float rxOut = rx + hw;
      float ryOut = ry + hw;

      float prevIx = 0.0F, prevIy = 0.0F, prevOx = 0.0F, prevOy = 0.0F;
      for (int i = 0; i <= ARC_SEGS; i++) {
         float th = Mth.lerp(i / (float)ARC_SEGS, aStart, aEnd);
         float ct = Mth.cos(th);
         float st = Mth.sin(th);
         float lix = localOffX + ct * rxIn;
         float liy = localOffY + st * ryIn;
         float lox = localOffX + ct * rxOut;
         float loy = localOffY + st * ryOut;

         float ix = cx + lix * cosR - liy * sinR;
         float iy = cy + lix * sinR + liy * cosR;
         float ox = cx + lox * cosR - loy * sinR;
         float oy = cy + lox * sinR + loy * cosR;

         if (i > 0) {
            emitTri(bb, mat, prevIx, prevIy, prevOx, prevOy, ox, oy, r, g, b, a);
            emitTri(bb, mat, prevIx, prevIy, ox, oy, ix, iy, r, g, b, a);
         }
         prevIx = ix;
         prevIy = iy;
         prevOx = ox;
         prevOy = oy;
      }
   }

   private static void emitFilledDisk(
      BufferBuilder bb,
      Matrix4f mat,
      float cx, float cy, float radius,
      int r, int g, int b, int a
   ) {
      if (a <= 1 || radius <= 0.05F) {
         return;
      }
      int segs = 12;
      float prevX = cx + radius;
      float prevY = cy;
      for (int i = 1; i <= segs; i++) {
         float th = (i / (float)segs) * Mth.TWO_PI;
         float nx = cx + Mth.cos(th) * radius;
         float ny = cy + Mth.sin(th) * radius;
         emitTri(bb, mat, cx, cy, prevX, prevY, nx, ny, r, g, b, a);
         prevX = nx;
         prevY = ny;
      }
   }

   private static void emitDiamondFilled(
      BufferBuilder bb,
      Matrix4f mat,
      float cx, float cy, float rad,
      int r, int g, int b, int a
   ) {
      if (a <= 1) {
         return;
      }
      emitTri(bb, mat, cx, cy - rad, cx + rad, cy, cx, cy + rad, r, g, b, a);
      emitTri(bb, mat, cx, cy - rad, cx, cy + rad, cx - rad, cy, r, g, b, a);
   }

   private static void emitDiamondStroke(
      BufferBuilder bb,
      Matrix4f mat,
      float cx, float cy, float rad, float width,
      int r, int g, int b, int a
   ) {
      float inR = Math.max(0.2F, rad - width * 0.7F);
      float outR = rad + width * 0.7F;
      float[] vxI = { cx, cx + inR, cx, cx - inR };
      float[] vyI = { cy - inR, cy, cy + inR, cy };
      float[] vxO = { cx, cx + outR, cx, cx - outR };
      float[] vyO = { cy - outR, cy, cy + outR, cy };
      for (int i = 0; i < 4; i++) {
         int j = (i + 1) & 3;
         emitTri(bb, mat, vxI[i], vyI[i], vxO[i], vyO[i], vxO[j], vyO[j], r, g, b, a);
         emitTri(bb, mat, vxI[i], vyI[i], vxO[j], vyO[j], vxI[j], vyI[j], r, g, b, a);
      }
   }

   private static void emitTri(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float x1, float y1, float x2, float y2,
      int r, int g, int b, int a
   ) {
      bb.vertex(mat, x0, y0, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x1, y1, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x2, y2, 0.0F).color(r, g, b, a).endVertex();
   }

   private static int clampByte(int v) {
      return Math.max(0, Math.min(255, v));
   }
}
