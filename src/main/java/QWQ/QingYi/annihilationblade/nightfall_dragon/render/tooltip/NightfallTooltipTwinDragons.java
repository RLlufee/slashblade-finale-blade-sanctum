package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 魔龙夜陨 Tooltip 3.0 180 度中心对称前后穿插双东方盘龙 GPU 渲染器。
 * <p>
 * <ul>
 *   <li>72 节高密度平滑脊线沿石碑外框运行，按精确过零插值拆分为 Layer 0 碑后段（{@code z < 0}）与 Layer 4 碑前段（{@code z >= 0}）；</li>
 *   <li>全部件通过专用着色器 {@code nf_tooltip_dragon} 单次 {@code POSITION_COLOR_TEX} 合批提交：
 *       采样 {@code nf_dragon_scale.png} 构建圆柱叠瓦龙鳞、腹甲横纹、流焰锯齿背鳍、三叉尾鳍、
 *       三段带肘毛四肢龙爪、解析浮雕东方魔龙首、S 形骨节双鹿角、双层火焰鬃毛、飘逸灵气龙须与柔光龙烬。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipTwinDragons {
   private static final int SPINE_POINTS = 72;
   private static final float ARC_SPAN = 0.306F;

   // 着色器 Color.r 部件编码（与 nf_tooltip_dragon.fsh 分段阈值对齐）
   private static final int PART_SHADOW     = 10;  // < 0.08
   private static final int PART_BODY       = 38;  // 0.08..0.22
   private static final int PART_HEAD       = 76;  // 0.22..0.38
   private static final int PART_HORN       = 115; // 0.38..0.52
   private static final int PART_DORSAL_FIN = 143; // 0.52..0.60 连续起伏流焰背鳍带
   private static final int PART_FIN        = 163; // 0.60..0.68 独立流焰羽簇（鬃毛/肘毛/尾鳍）
   private static final int PART_WHISKER    = 191; // 0.68..0.82
   private static final int PART_EMBER      = 230; // >= 0.82

   /** 单帧复用的 72 节双龙脊线与平滑法向缓存。 */
   private static final class TwinSpines {
      final float[][] x = new float[2][SPINE_POINTS];
      final float[][] y = new float[2][SPINE_POINTS];
      final float[][] z = new float[2][SPINE_POINTS];
      final float[][] r = new float[2][SPINE_POINTS];
      final float[][] t = new float[2][SPINE_POINTS];
      final float[][] ang = new float[2][SPINE_POINTS];
      final float[][] outX = new float[2][SPINE_POINTS];
      final float[][] outY = new float[2][SPINE_POINTS];
   }

   private final TwinSpines spines = new TwinSpines();

   /** 求解本帧双东方盘龙 72 节脊线并在二/三态按概率释放飘升龙烬。 */
   public void computeSpines(
      NightfallTooltipLayout.ComputedLayout layout,
      int formId,
      NightfallTooltipState state
   ) {
      float sc = layout.scale();
      float time = state.elapsedSec();
      float detailAnim = state.detailAnim();

      NightfallTooltipLayout.SteleRect main = layout.main();
      NightfallTooltipLayout.SteleRect det = layout.detail();

      float bx0 = main.x();
      float by0 = main.y();
      float bx1 = main.x() + main.w();
      float by1 = main.y() + main.h();
      if (!layout.narrow() && detailAnim > 0.01F) {
         if (layout.detailOnLeft()) {
            bx0 = Mth.lerp(detailAnim, main.x(), det.x());
         } else {
            bx1 = Mth.lerp(detailAnim, main.x() + main.w(), det.x() + det.w());
         }
      }

      // 基准轨道对齐石碑外沿，由 sampleOrbit 按 3D 螺旋相位使 z=0 过零点位于框外透明空间
      float ox = bx0;
      float oy = by0;
      float ow = bx1 - bx0;
      float oh = by1 - by0;

      float baseHead = (formId == 0)
         ? (0.260F + Mth.sin(time * 0.72F) * 0.015F)
         : state.dragonPhase();

      // 双碑展开时按周长缩放弧长占比，使龙身实际长度维持一致
      float perimScale = (main.w() + main.h()) / Math.max(1.0F, ow + oh);
      float effArcSpan = ARC_SPAN * Mth.clamp(perimScale, 0.54F, 1.0F);

      for (int role = 0; role < 2; role++) {
         float offsetU = (role == 0) ? 0.0F : 0.5F;
         float salt = (role == 0) ? 0.0F : Mth.PI;
         for (int i = 0; i < SPINE_POINTS; i++) {
            float frac = i / (float)(SPINE_POINTS - 1);
            float u = baseHead + offsetU - (1.0F - frac) * effArcSpan;
            sampleOrbit(ox, oy, ow, oh, sc, u, time, salt, role, i);
            this.spines.t[role][i] = frac;
            this.spines.r[role][i] = evalBodyRadius(frac) * sc;
         }
         for (int i = 0; i < SPINE_POINTS; i++) {
            int ia = Math.max(0, i - 1);
            int ib = Math.min(SPINE_POINTS - 1, i + 1);
            float dx = this.spines.x[role][ib] - this.spines.x[role][ia];
            float dy = this.spines.y[role][ib] - this.spines.y[role][ia];
            float len = Math.max(0.001F, (float)Math.hypot(dx, dy));
            float tx = dx / len;
            float ty = dy / len;
            this.spines.ang[role][i] = (float)Mth.atan2(ty, tx);
            // GUI 坐标 Y 轴向下，顺时针外轨道的外侧法向（龙背方向）为 (ty, -tx)
            this.spines.outX[role][i] = ty;
            this.spines.outY[role][i] = -tx;
         }
      }

      if (formId != 0 && state.nextRand01() < 0.30F) {
         int dr = state.nextRand01() < 0.5F ? 0 : 1;
         int idx = 8 + Math.min(48, (int)(state.nextRand01() * 48.0F));
         boolean gold = (formId == 1 && dr == 1) || (formId == 2 && state.nextRand01() < 0.25F);
         state.spawnDragonEmber(this.spines.x[dr][idx], this.spines.y[dr][idx], this.spines.z[dr][idx], gold, sc);
      }
   }

   /**
    * 按前后深度分层合批绘制双东方盘龙及同层龙烬。
    *
    * @param frontPass {@code false}=Layer 0 碑后段 ({@code z < 0})，{@code true}=Layer 4 碑前段 ({@code z >= 0})
    */
   public void renderPass(
      GuiGraphics graphics,
      NightfallTooltipLayout.ComputedLayout layout,
      int formId,
      NightfallTooltipState state,
      boolean frontPass
   ) {
      ShaderInstance shader = NightfallShaders.tooltipDragon;
      if (shader == null) {
         return;
      }
      float sc = layout.scale();
      float time = state.elapsedSec();
      int scaleTex = NightfallShaders.vfxDragonScaleTexId();

      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(() -> shader);

      if (scaleTex > 0) {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, scaleTex);
         RenderSystem.setShaderTexture(0, scaleTex);
         shader.setSampler("Sampler0", scaleTex);
      }
      shader.safeGetUniform("DragonState").set(state.kGold(), state.fPurple(), time, scaleTex > 0 ? 1.0F : 0.0F);
      shader.safeGetUniform("DragonLight").set(state.lightDirX(), state.lightDirY(), state.transitionPulse(), sc);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);

      // 1. 同深度分层柔光龙烬
      List<NightfallTooltipState.DragonEmber> embers = state.dragonEmbers();
      for (int i = 0; i < embers.size(); i++) {
         NightfallTooltipState.DragonEmber em = embers.get(i);
         if (frontPass ? (em.z < 0.0F) : (em.z >= 0.0F)) {
            continue;
         }
         float rad = (frontPass ? 3.2F : 2.6F) * em.life * sc;
         int alpha = clampByte(Math.round(em.life * (frontPass ? 225.0F : 165.0F)));
         emitQuadBillboard(bb, mat, em.x, em.y, rad, PART_EMBER, em.gold ? 255 : 0, 255, alpha);
      }

      // 2. 双东方盘龙（0=渊紫主龙，1=二态熔金/一三态渊紫副龙）
      for (int role = 0; role < 2; role++) {
         emitOneDragon(bb, mat, role, formId, frontPass, sc, time, state);
      }

      BufferUploader.drawWithShader(bb.end());
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
   }

   private static float evalBodyRadius(float t) {
      if (t < 0.14F) {
         // 尾尖顺滑收束，从 0.55px 渐粗至 2.45px
         float u = t / 0.14F;
         return 0.55F + u * u * 1.90F;
      }
      if (t < 0.78F) {
         // 躯干饱满流线型（最粗约 6.3px）
         float u = (t - 0.14F) / 0.64F;
         return 2.45F + (float)Math.pow(u, 0.72) * 3.85F;
      }
      if (t < 0.93F) {
         // 龙颈略微收紧再平滑衔接后颅
         float u = (t - 0.78F) / 0.15F;
         return 6.30F - Mth.sin(u * Mth.PI) * 1.35F - u * 0.65F;
      }
      float u = (t - 0.93F) / 0.07F;
      return 5.65F - u * 0.65F;
   }

   private void sampleOrbit(float x0, float y0, float w, float h, float sc, float uRaw, float time, float phaseSalt, int role, int idx) {
      float u = ((uRaw % 1.0F) + 1.0F) % 1.0F;
      float r = Math.min(24.0F * sc, Math.min(w, h) * 0.25F);
      float topL = Math.max(1.0F, w - 2.0F * r);
      float sideL = Math.max(1.0F, h - 2.0F * r);
      float arcL = Mth.HALF_PI * r;
      float perim = 2.0F * topL + 2.0F * sideL + 4.0F * arcL;

      float s = u * perim;
      float px, py, tx, ty;

      if (s < topL) {
         px = x0 + r + s; py = y0; tx = 1.0F; ty = 0.0F;
      } else if ((s -= topL) < arcL) {
         float a = -Mth.HALF_PI + (s / arcL) * Mth.HALF_PI;
         px = x0 + w - r + Mth.cos(a) * r; py = y0 + r + Mth.sin(a) * r;
         tx = -Mth.sin(a); ty = Mth.cos(a);
      } else if ((s -= arcL) < sideL) {
         px = x0 + w; py = y0 + r + s; tx = 0.0F; ty = 1.0F;
      } else if ((s -= sideL) < arcL) {
         float a = (s / arcL) * Mth.HALF_PI;
         px = x0 + w - r + Mth.cos(a) * r; py = y0 + h - r + Mth.sin(a) * r;
         tx = -Mth.sin(a); ty = Mth.cos(a);
      } else if ((s -= arcL) < topL) {
         px = x0 + w - r - s; py = y0 + h; tx = -1.0F; ty = 0.0F;
      } else if ((s -= topL) < arcL) {
         float a = Mth.HALF_PI + (s / arcL) * Mth.HALF_PI;
         px = x0 + r + Mth.cos(a) * r; py = y0 + h - r + Mth.sin(a) * r;
         tx = -Mth.sin(a); ty = Mth.cos(a);
      } else if ((s -= arcL) < sideL) {
         px = x0; py = y0 + h - r - s; tx = 0.0F; ty = -1.0F;
      } else {
         s -= sideL;
         float a = Mth.PI + (s / arcL) * Mth.HALF_PI;
         px = x0 + r + Mth.cos(a) * r; py = y0 + r + Mth.sin(a) * r;
         tx = -Mth.sin(a); ty = Mth.cos(a);
      }

      float nx = ty;
      float ny = -tx;
      // 3D 螺旋环绕相位：相位中心 0.268 使四个 z=0 过零点避开魔龙首双角与左上圣环，
      // 稳定落在框外透明空间（+13.5*sc）；外扩魔焰与框外破框特效均已前置至 Layer 0b，换层无遮挡断口。
      //   z=+1（碑前 Layer 4）：-2.5*sc，跨行于精雕金属框正面外侧，不侵入文字区；
      //   z= 0（框外过零切换）：+13.5*sc，于框外空中绕转换层；
      //   z=-1（碑后 Layer 0c）：-14.5*sc，经金属框真实外边沿潜入石碑黑曜实体背后。
      float phi = (u - 0.268F) * Mth.PI * 4.0F;
      float zWave = Mth.cos(phi);
      float sinSq = 1.0F - zWave * zWave;
      float depthOffset = -8.5F + 6.0F * zWave + 22.0F * sinSq;
      // 在框外拐弯段抑制朝内剧烈摆动，防止龙躯在 z=0 过零瞬间意外触碰金属框实边
      float slitherAmp = (zWave >= 0.0F) ? 3.4F : 2.8F;
      float slither = Mth.sin(u * Mth.PI * 16.0F - time * 3.0F + phaseSalt) * slitherAmp * (1.0F - 0.55F * sinSq);

      this.spines.x[role][idx] = px + nx * (depthOffset + slither) * sc;
      this.spines.y[role][idx] = py + ny * (depthOffset + slither) * sc;
      this.spines.z[role][idx] = zWave;
   }

   private void emitOneDragon(
      BufferBuilder bb, Matrix4f mat, int role, int formId, boolean frontPass, float sc, float time, NightfallTooltipState state
   ) {
      boolean isSealed = (formId == 0);
      int goldFlag = (formId == 1 && role == 1) ? 255 : 0;
      // 过零点位于框外透明空间，碑前后明暗与透明度保持接近，避免深度切换处产生亮暗台阶
      int depthLight = frontPass ? 255 : 238;
      int baseAlpha = 250;

      float[] xs = this.spines.x[role];
      float[] ys = this.spines.y[role];
      float[] zs = this.spines.z[role];
      float[] rs = this.spines.r[role];
      float[] ts = this.spines.t[role];
      float[] angs = this.spines.ang[role];
      float[] oxs = this.spines.outX[role];
      float[] oys = this.spines.outY[role];

      // 1. 碑前段投射到石碑与边框上的柔和偏移阴影带
      if (frontPass) {
         emitContinuousBodyRibbon(bb, mat, xs, ys, zs, rs, ts, oxs, oys, true, PART_SHADOW, goldFlag, 255, 220, 4.2F * sc, 5.4F * sc, 1.38F);
      }

      // 2. 尾端三叉流焰尾鳍（按尾尖所在深度层绘制）
      if (frontPass ? (zs[0] >= -0.02F) : (zs[0] < 0.02F)) {
         emitTailFin(bb, mat, xs[0], ys[0], angs[0], sc, time, role, goldFlag, depthLight, baseAlpha);
      }

      // 3. 连续波浪锯齿流焰背鳍带（位于龙躯后外侧，精确 z=0 过零衔接，先于龙躯压底）
      emitContinuousDorsalFin(bb, mat, xs, ys, zs, rs, ts, oxs, oys, frontPass, sc, goldFlag, depthLight, Math.round(baseAlpha * 0.94F));

      // 4. 连续 72 节立体黑曜鳞甲龙躯带（精确 z=0 过零插值衔接）
      emitContinuousBodyRibbon(bb, mat, xs, ys, zs, rs, ts, oxs, oys, frontPass, PART_BODY, goldFlag, depthLight, baseAlpha, 0.0F, 0.0F, 1.0F);

      // 5. 腹侧攀碑立体四肢龙爪（画在龙躯之后，肩根压于龙腹侧缘，前肢扣框、后肢蹬边）
      emitDragonLimb(bb, mat, role, 52, true, frontPass, sc, time, goldFlag, depthLight, baseAlpha);
      emitDragonLimb(bb, mat, role, 25, false, frontPass, sc, time, goldFlag, depthLight, baseAlpha);

      // 6. 精雕东方魔龙首组（柔和偏移投射影 -> 腮后火焰鬃毛 -> 解析浮雕龙首 -> S 形弯曲分叉魔龙角 -> 外展飘逸龙须）
      int hIdx = SPINE_POINTS - 1;
      if (frontPass ? (zs[hIdx] >= 0.0F) : (zs[hIdx] < 0.0F)) {
         emitDragonHeadGroup(bb, mat, role, isSealed, frontPass, sc, time, state, goldFlag, depthLight, baseAlpha);
      }
   }

   /**
    * 将龙躯沿连续满足深度条件的子段拆分为平滑三角条带；
    * 在 {@code z} 符号翻转处通过线性插值精确对齐过零点，并在碑后段微延少许护垫消除视觉接缝。
    */
   private static void emitContinuousBodyRibbon(
      BufferBuilder bb, Matrix4f mat,
      float[] xs, float[] ys, float[] zs, float[] rs, float[] ts, float[] oxs, float[] oys,
      boolean frontPass, int partCode, int goldFlag, int depthLight, int alpha,
      float offX, float offY, float radScale
   ) {
      int i = 0;
      while (i < SPINE_POINTS) {
         boolean inPass = frontPass ? (zs[i] >= 0.0F) : (zs[i] < 0.0F);
         if (!inPass) {
            i++;
            continue;
         }
         int start = i;
         while (i < SPINE_POINTS && (frontPass ? (zs[i] >= 0.0F) : (zs[i] < 0.0F))) {
            i++;
         }
         int end = i - 1;

         boolean hasPrev = false;
         float pBx = 0, pBy = 0, pAx = 0, pAy = 0, pT = 0;

         // 若前一个点在另一深度层，先插入精确过零点（碑后段略向碑前微延 0.30 节作重叠护垫）
         if (start > 0) {
            float zA = zs[start - 1], zB = zs[start];
            float frac = Mth.clamp(-zA / (zB - zA), 0.0F, 1.0F);
            if (!frontPass) {
               frac = Math.max(0.0F, frac - 0.30F);
            }
            float cx = Mth.lerp(frac, xs[start - 1], xs[start]) + offX;
            float cy = Mth.lerp(frac, ys[start - 1], ys[start]) + offY;
            float cr = Mth.lerp(frac, rs[start - 1], rs[start]) * radScale;
            float ct = Mth.lerp(frac, ts[start - 1], ts[start]);
            float cOx = Mth.lerp(frac, oxs[start - 1], oxs[start]);
            float cOy = Mth.lerp(frac, oys[start - 1], oys[start]);
            float nLen = Math.max(0.001F, (float)Math.hypot(cOx, cOy));
            cOx /= nLen; cOy /= nLen;
            pBx = cx + cOx * cr; pBy = cy + cOy * cr;
            pAx = cx - cOx * cr; pAy = cy - cOy * cr;
            pT = ct;
            hasPrev = true;
         }

         for (int k = start; k <= end; k++) {
            float cx = xs[k] + offX;
            float cy = ys[k] + offY;
            float cr = rs[k] * radScale;
            float bx = cx + oxs[k] * cr;
            float by = cy + oys[k] * cr;
            float ax = cx - oxs[k] * cr;
            float ay = cy - oys[k] * cr;
            float ct = ts[k];
            if (hasPrev) {
               emitStripQuad(bb, mat, pAx, pAy, pBx, pBy, ax, ay, bx, by, pT, ct, -1.0F, 1.0F, partCode, goldFlag, depthLight, alpha);
            }
            pAx = ax; pAy = ay; pBx = bx; pBy = by; pT = ct;
            hasPrev = true;
         }

         // 若后一个点在另一深度层，补齐精确过零尾段
         if (end + 1 < SPINE_POINTS && hasPrev) {
            float zA = zs[end], zB = zs[end + 1];
            float frac = Mth.clamp(-zA / (zB - zA), 0.0F, 1.0F);
            if (!frontPass) {
               frac = Math.min(1.0F, frac + 0.30F);
            }
            float cx = Mth.lerp(frac, xs[end], xs[end + 1]) + offX;
            float cy = Mth.lerp(frac, ys[end], ys[end + 1]) + offY;
            float cr = Mth.lerp(frac, rs[end], rs[end + 1]) * radScale;
            float ct = Mth.lerp(frac, ts[end], ts[end + 1]);
            float cOx = Mth.lerp(frac, oxs[end], oxs[end + 1]);
            float cOy = Mth.lerp(frac, oys[end], oys[end + 1]);
            float nLen = Math.max(0.001F, (float)Math.hypot(cOx, cOy));
            cOx /= nLen; cOy /= nLen;
            float bx = cx + cOx * cr;
            float by = cy + cOy * cr;
            float ax = cx - cOx * cr;
            float ay = cy - cOy * cr;
            emitStripQuad(bb, mat, pAx, pAy, pBx, pBy, ax, ay, bx, by, pT, ct, -1.0F, 1.0F, partCode, goldFlag, depthLight, alpha);
         }
      }
   }

   /** 沿龙背外侧构建连贯连续的流焰锯齿背鳍带（与龙躯同步精确过零分段）。 */
   private static void emitContinuousDorsalFin(
      BufferBuilder bb, Matrix4f mat,
      float[] xs, float[] ys, float[] zs, float[] rs, float[] ts, float[] oxs, float[] oys,
      boolean frontPass, float sc, int goldFlag, int depthLight, int alpha
   ) {
      int i = 0;
      while (i < SPINE_POINTS) {
         if (!(frontPass ? (zs[i] >= 0.0F) : (zs[i] < 0.0F))) {
            i++;
            continue;
         }
         int start = i;
         while (i < SPINE_POINTS && (frontPass ? (zs[i] >= 0.0F) : (zs[i] < 0.0F))) {
            i++;
         }
         int end = i - 1;
         boolean hasPrev = false;
         float pRx = 0, pRy = 0, pTx = 0, pTy = 0, pT = 0;

         if (start > 0) {
            float f = Mth.clamp(-zs[start - 1] / (zs[start] - zs[start - 1]), 0.0F, 1.0F);
            if (!frontPass) {
               f = Math.max(0.0F, f - 0.25F);
            }
            float cx = Mth.lerp(f, xs[start - 1], xs[start]);
            float cy = Mth.lerp(f, ys[start - 1], ys[start]);
            float cr = Mth.lerp(f, rs[start - 1], rs[start]);
            float ct = Mth.lerp(f, ts[start - 1], ts[start]);
            float cOx = Mth.lerp(f, oxs[start - 1], oxs[start]);
            float cOy = Mth.lerp(f, oys[start - 1], oys[start]);
            float nLen = Math.max(0.001F, (float)Math.hypot(cOx, cOy));
            cOx /= nLen; cOy /= nLen;
            float finH = cr * 1.45F + 3.2F * sc;
            pRx = cx + cOx * (cr * 0.45F);
            pRy = cy + cOy * (cr * 0.45F);
            pTx = cx + cOx * (cr * 0.45F + finH);
            pTy = cy + cOy * (cr * 0.45F + finH);
            pT = ct;
            hasPrev = true;
         }

         for (int k = start; k <= end; k++) {
            float cr = rs[k];
            float finH = cr * 1.45F + 3.2F * sc;
            float rx = xs[k] + oxs[k] * (cr * 0.45F);
            float ry = ys[k] + oys[k] * (cr * 0.45F);
            float tx = xs[k] + oxs[k] * (cr * 0.45F + finH);
            float ty = ys[k] + oys[k] * (cr * 0.45F + finH);
            if (hasPrev) {
               emitStripQuad(bb, mat, pRx, pRy, pTx, pTy, rx, ry, tx, ty, pT, ts[k], 0.0F, 1.0F, PART_DORSAL_FIN, goldFlag, depthLight, alpha);
            }
            pRx = rx; pRy = ry; pTx = tx; pTy = ty; pT = ts[k];
            hasPrev = true;
         }

         if (end + 1 < SPINE_POINTS && hasPrev) {
            float f = Mth.clamp(-zs[end] / (zs[end + 1] - zs[end]), 0.0F, 1.0F);
            if (!frontPass) {
               f = Math.min(1.0F, f + 0.25F);
            }
            float cx = Mth.lerp(f, xs[end], xs[end + 1]);
            float cy = Mth.lerp(f, ys[end], ys[end + 1]);
            float cr = Mth.lerp(f, rs[end], rs[end + 1]);
            float ct = Mth.lerp(f, ts[end], ts[end + 1]);
            float cOx = Mth.lerp(f, oxs[end], oxs[end + 1]);
            float cOy = Mth.lerp(f, oys[end], oys[end + 1]);
            float nLen = Math.max(0.001F, (float)Math.hypot(cOx, cOy));
            cOx /= nLen; cOy /= nLen;
            float finH = cr * 1.45F + 3.2F * sc;
            emitStripQuad(
               bb, mat, pRx, pRy, pTx, pTy,
               cx + cOx * (cr * 0.45F), cy + cOy * (cr * 0.45F),
               cx + cOx * (cr * 0.45F + finH), cy + cOy * (cr * 0.45F + finH),
               pT, ct, 0.0F, 1.0F, PART_DORSAL_FIN, goldFlag, depthLight, alpha
            );
         }
      }
   }

   /** 尾端三叉飘逸流焰尾鳍（中央长锋 + 两侧羽翼尾鳍）。 */
   private static void emitTailFin(
      BufferBuilder bb, Matrix4f mat,
      float tx, float ty, float ang, float sc, float time, int role, int goldFlag, int depthLight, int baseAlpha
   ) {
      // 尾尖向后方向为 -fwd
      float backX = -Mth.cos(ang);
      float backY = -Mth.sin(ang);
      float sideX = -backY;
      float sideY = backX;

      float sway = Mth.sin(time * 4.2F + role * 2.4F) * 4.2F * sc;
      // 中央主尾羽（拉长飘逸流焰尾尖，清晰探出角外）
      float cLen = 23.0F * sc;
      emitTaperedQuadCurve(
         bb, mat,
         tx - backX * 3.0F * sc, ty - backY * 3.0F * sc,
         tx + backX * (cLen * 0.48F) + sideX * (sway * 0.45F), ty + backY * (cLen * 0.48F) + sideY * (sway * 0.45F),
         tx + backX * cLen + sideX * sway, ty + backY * cLen + sideY * sway,
         2.65F * sc, 0.20F * sc, 6, PART_FIN, goldFlag, depthLight, Math.round(baseAlpha * 0.96F)
      );
      // 左右两翼流焰尾鳍
      for (int sIdx = 0; sIdx < 2; sIdx++) {
         float s = (sIdx == 0) ? -1.0F : 1.0F;
         float wingLen = 17.0F * sc;
         float spread = s * 7.6F * sc + sway * 0.55F;
         emitTaperedQuadCurve(
            bb, mat,
            tx - backX * 2.0F * sc, ty - backY * 2.0F * sc,
            tx + backX * (wingLen * 0.48F) + sideX * (spread * 0.65F), ty + backY * (wingLen * 0.48F) + sideY * (spread * 0.65F),
            tx + backX * wingLen + sideX * spread, ty + backY * wingLen + sideY * spread,
            2.15F * sc, 0.18F * sc, 5, PART_FIN, goldFlag, depthLight, Math.round(baseAlpha * 0.88F)
         );
      }
   }

   /** 立体三段东方龙爪（上臂 -> 屈肘 -> 前臂 -> 肘后飘逸肘毛 -> 三根弯弧利爪）。 */
   private void emitDragonLimb(
      BufferBuilder bb, Matrix4f mat, int role, int idx, boolean isFrontLimb,
      boolean frontPass, float sc, float time, int goldFlag, int depthLight, int baseAlpha
   ) {
      float z = this.spines.z[role][idx];
      if (frontPass ? (z < 0.0F) : (z >= 0.0F)) {
         return;
      }
      float bx = this.spines.x[role][idx];
      float by = this.spines.y[role][idx];
      float rad = this.spines.r[role][idx];
      float ang = this.spines.ang[role][idx];
      float fwdX = Mth.cos(ang), fwdY = Mth.sin(ang);
      float outX = this.spines.outX[role][idx], outY = this.spines.outY[role][idx];

      // 四肢均自然生于龙腹侧（朝向石碑金属边框呈攀抓姿，不生于背脊）
      float latX = -outX;
      float latY = -outY;
      float stride = Mth.sin(time * 2.8F + (isFrontLimb ? 0.0F : 2.2F) + role * 1.7F) * 1.2F * sc;
      // 肩根起于龙腹侧缘
      float shX = bx + latX * (rad * 0.52F);
      float shY = by + latY * (rad * 0.52F);

      // 1. 肩 -> 屈肘（略向外后收折，蓄力感）
      float elbowX = shX + latX * (rad * 0.85F) - fwdX * (3.6F * sc);
      float elbowY = shY + latY * (rad * 0.85F) - fwdY * (3.6F * sc);
      // 2. 肘 -> 腕（前肢探前扣框，后肢微向后蹬抓）
      float wristX = elbowX + latX * (rad * 0.74F) + fwdX * ((isFrontLimb ? 7.4F : 3.2F) * sc + stride);
      float wristY = elbowY + latY * (rad * 0.74F) + fwdY * ((isFrontLimb ? 7.4F : 3.2F) * sc + stride);

      // 碑前段先投射一层紧贴边框的肢体软影
      if (frontPass) {
         float sdx = 2.6F * sc, sdy = 3.4F * sc;
         emitTaperedQuadCurve(bb, mat, shX + sdx, shY + sdy, elbowX + sdx, elbowY + sdy, wristX + sdx, wristY + sdy,
            3.2F * sc, 2.2F * sc, 4, PART_SHADOW, goldFlag, 255, 200);
      }

      // 肘后飘逸火焰肘毛（2 簇）
      for (int m = 0; m < 2; m++) {
         float mLen = (8.4F - m * 2.2F) * sc;
         float mShift = (m == 0 ? 0.95F : -0.42F) * 2.5F * sc;
         emitTaperedQuadCurve(
            bb, mat,
            elbowX, elbowY,
            elbowX - fwdX * (mLen * 0.55F) + latX * (mShift * 0.6F), elbowY - fwdY * (mLen * 0.55F) + latY * (mShift * 0.6F),
            elbowX - fwdX * mLen + latX * mShift, elbowY - fwdY * mLen + latY * mShift,
            1.60F * sc, 0.18F * sc, 3, PART_FIN, goldFlag, depthLight, Math.round(baseAlpha * 0.88F)
         );
      }

      // 上臂与前臂（粗壮有力黑曜龙肢）
      emitTaperedQuadCurve(bb, mat, shX, shY, (shX + elbowX) * 0.5F, (shY + elbowY) * 0.5F, elbowX, elbowY,
         2.95F * sc, 2.20F * sc, 3, PART_BODY, goldFlag, depthLight, baseAlpha);
      emitTaperedQuadCurve(bb, mat, elbowX, elbowY, (elbowX + wristX) * 0.5F, (elbowY + wristY) * 0.5F, wristX, wristY,
         2.30F * sc, 1.75F * sc, 3, PART_BODY, goldFlag, depthLight, baseAlpha);

      // 三根弧弯锋锐龙爪（扣握边框）
      float clawBaseAng = (float)Mth.atan2(wristY - elbowY, wristX - elbowX);
      for (int c = -1; c <= 1; c++) {
         float ca = clawBaseAng + c * 0.52F;
         float cLen = (c == 0 ? 6.4F : 5.2F) * sc;
         float cx1 = wristX + Mth.cos(ca) * (cLen * 0.55F);
         float cy1 = wristY + Mth.sin(ca) * (cLen * 0.55F);
         float cx2 = wristX + Mth.cos(ca + c * 0.28F) * cLen;
         float cy2 = wristY + Mth.sin(ca + c * 0.28F) * cLen;
         emitTaperedQuadCurve(bb, mat, wristX, wristY, cx1, cy1, cx2, cy2,
            1.05F * sc, 0.16F * sc, 3, PART_HORN, goldFlag, depthLight, baseAlpha);
      }
   }

   /** 精雕东方魔龙首组：偏移软影 -> 双层腮后火焰鬃毛 -> 解析浮雕龙首 -> 外弓内收 S 弯魔龙角 -> 外展飘逸龙须。 */
   private void emitDragonHeadGroup(
      BufferBuilder bb, Matrix4f mat, int role, boolean isSealed, boolean frontPass,
      float sc, float time, NightfallTooltipState state,
      int goldFlag, int depthLight, int baseAlpha
   ) {
      int hIdx = SPINE_POINTS - 1;
      float neckX = this.spines.x[role][hIdx];
      float neckY = this.spines.y[role][hIdx];
      float hAng = this.spines.ang[role][hIdx];

      if (!isSealed && state.isMouseActive()) {
         float dx = state.mouseGuiX() - neckX;
         float dy = state.mouseGuiY() - neckY;
         float dist = (float)Math.hypot(dx, dy);
         float maxDist = 145.0F * sc;
         if (dist < maxDist && dist > 10.0F * sc) {
            float diff = (float)Mth.atan2(dy, dx) - hAng;
            while (diff > Mth.PI) diff -= Mth.TWO_PI;
            while (diff < -Mth.PI) diff += Mth.TWO_PI;
            hAng += Mth.clamp(diff * 0.45F, -0.42F, 0.42F) * (1.0F - dist / maxDist);
         }
      }

      float cosA = Mth.cos(hAng);
      float sinA = Mth.sin(hAng);
      // 龙头中心前移 7.0*sc，使后颅三叉骨棘与颈部自然咬合
      float hx = neckX + cosA * 7.0F * sc;
      float hy = neckY + sinA * 7.0F * sc;

      // 0. 碑前段投射到边框上的龙首柔和暗影
      if (frontPass) {
         float shX = hx + 4.4F * sc;
         float shY = hy + 5.6F * sc;
         emitTaperedQuadCurve(
            bb, mat,
            shX - cosA * 12.0F * sc, shY - sinA * 12.0F * sc,
            shX, shY,
            shX + cosA * 16.0F * sc, shY + sinA * 16.0F * sc,
            10.5F * sc, 4.2F * sc, 5,
            PART_SHADOW, goldFlag, 255, 215
         );
      }

      // A. 腮后双层飘逸火焰鬃毛（左右各 3 簇弧弯羽簇，紧随腮甲骨棘后缘流向颈侧）
      for (int sIdx = 0; sIdx < 2; sIdx++) {
         float s = (sIdx == 0) ? -1.0F : 1.0F;
         for (int m = 0; m < 3; m++) {
            float wave = Mth.sin(time * 4.4F + m * 1.15F + s * 1.3F + role * 2.2F) * 2.2F;
            float rx0 = -5.2F - m * 2.6F;
            float ry0 = s * (6.2F - m * 0.9F);
            float rx1 = rx0 - (7.6F + m * 1.8F);
            float ry1 = s * (12.0F + m * 1.0F + wave * 0.45F);
            float rx2 = rx0 - (16.5F + m * 2.8F);
            float ry2 = s * (8.6F + m * 1.4F + wave);
            emitLocalTaperedCurve(
               bb, mat, hx, hy, cosA, sinA, sc,
               rx0, ry0, rx1, ry1, rx2, ry2,
               (2.20F - m * 0.30F) * sc, 0.20F * sc, 5,
               PART_FIN, goldFlag, depthLight, Math.round(baseAlpha * (0.88F - m * 0.08F))
            );
         }
      }

      // B. 精雕解析浮雕东方魔龙首（雄浑颧颊外刺 + 有力龙吻：halfL=19.2, halfW=16.8）
      float halfL = 19.2F * sc;
      float halfW = 16.8F * sc;
      emitHeadQuad(bb, mat, hx, hy, cosA, sinA, halfL, halfW, goldFlag, depthLight, baseAlpha);

      // C. 立体外弓内收 S 弯魔龙双角（起根于眉骨后方 x=-4.4，让开双眼与怒挑眉弓）
      for (int sIdx = 0; sIdx < 2; sIdx++) {
         float s = (sIdx == 0) ? -1.0F : 1.0F;
         emitLocalCubicRibbon(
            bb, mat, hx, hy, cosA, sinA, sc,
            -4.4F,  s * 4.4F,
            -12.0F, s * 13.8F,
            -22.5F, s * 15.0F,
            -31.2F, s * 10.2F,
            2.45F * sc, 0.24F * sc, 12,
            PART_HORN, goldFlag, depthLight, baseAlpha
         );
         // 外侧凌厉上扬分支角
         emitLocalTaperedCurve(
            bb, mat, hx, hy, cosA, sinA, sc,
            -12.6F, s * 11.4F,
            -17.8F, s * 16.2F,
            -23.8F, s * 17.8F,
            1.28F * sc, 0.18F * sc, 6,
            PART_HORN, goldFlag, depthLight, baseAlpha
         );
      }

      // D. 迎风后掠 S 形非对称流云龙须（吻侧外展舒扬 -> 颊旁轻柔回腰 -> 末梢随风外飘）
      for (int sIdx = 0; sIdx < 2; sIdx++) {
         float s = (sIdx == 0) ? -1.0F : 1.0F;
         float asym = (sIdx == 0) ? 0.0F : 2.35F;
         float w1 = Mth.sin(time * 4.2F + asym + role * 2.1F) * 4.2F;
         float w2 = Mth.cos(time * 3.5F + asym * 1.35F + role * 2.1F) * 5.6F;
         float spreadBias = (sIdx == 0) ? 1.08F : 0.92F;
         emitLocalCubicRibbon(
            bb, mat, hx, hy, cosA, sinA, sc,
            10.2F,  s * 2.8F,
            6.2F,   s * (15.2F * spreadBias + w1 * 0.45F),
            -10.5F, s * (7.2F  * spreadBias - w2 * 0.48F),
            -32.0F, s * (22.5F * spreadBias + w1 * 0.85F),
            1.28F * sc, 0.22F * sc, 16,
            PART_WHISKER, goldFlag, depthLight, Math.round(baseAlpha * 0.82F)
         );
         // 颌侧细副须（反向轻曲交织）
         emitLocalCubicRibbon(
            bb, mat, hx, hy, cosA, sinA, sc,
            6.5F,   s * 3.8F,
            1.5F,   s * (11.0F - w1 * 0.30F),
            -11.5F, s * (14.8F + w2 * 0.35F),
            -24.5F, s * (8.5F - w1 * 0.50F),
            0.80F * sc, 0.16F * sc, 10,
            PART_WHISKER, goldFlag, depthLight, Math.round(baseAlpha * 0.46F)
         );
      }
   }

   private static void emitHeadQuad(
      BufferBuilder bb, Matrix4f mat,
      float hx, float hy, float cosA, float sinA, float halfL, float halfW,
      int goldFlag, int depthLight, int alpha
   ) {
      // 四角局部坐标：(-halfL,-halfW), (+halfL,-halfW), (+halfL,+halfW), (-halfL,+halfW)
      float x0 = hx + (-halfL * cosA - (-halfW) * sinA);
      float y0 = hy + (-halfL * sinA + (-halfW) * cosA);
      float x1 = hx + (halfL * cosA - (-halfW) * sinA);
      float y1 = hy + (halfL * sinA + (-halfW) * cosA);
      float x2 = hx + (halfL * cosA - halfW * sinA);
      float y2 = hy + (halfL * sinA + halfW * cosA);
      float x3 = hx + (-halfL * cosA - halfW * sinA);
      float y3 = hy + (-halfL * sinA + halfW * cosA);

      vtx(bb, mat, x0, y0, PART_HEAD, goldFlag, depthLight, alpha, -1.0F, -1.0F);
      vtx(bb, mat, x1, y1, PART_HEAD, goldFlag, depthLight, alpha,  1.0F, -1.0F);
      vtx(bb, mat, x2, y2, PART_HEAD, goldFlag, depthLight, alpha,  1.0F,  1.0F);

      vtx(bb, mat, x0, y0, PART_HEAD, goldFlag, depthLight, alpha, -1.0F, -1.0F);
      vtx(bb, mat, x2, y2, PART_HEAD, goldFlag, depthLight, alpha,  1.0F,  1.0F);
      vtx(bb, mat, x3, y3, PART_HEAD, goldFlag, depthLight, alpha, -1.0F,  1.0F);
   }

   private static void emitLocalTaperedCurve(
      BufferBuilder bb, Matrix4f mat,
      float hx, float hy, float cosA, float sinA, float sc,
      float x0, float y0, float x1, float y1, float x2, float y2,
      float r0, float r1, int segs,
      int partCode, int goldFlag, int depthLight, int alpha
   ) {
      float wx0 = hx + (x0 * cosA - y0 * sinA) * sc;
      float wy0 = hy + (x0 * sinA + y0 * cosA) * sc;
      float wx1 = hx + (x1 * cosA - y1 * sinA) * sc;
      float wy1 = hy + (x1 * sinA + y1 * cosA) * sc;
      float wx2 = hx + (x2 * cosA - y2 * sinA) * sc;
      float wy2 = hy + (x2 * sinA + y2 * cosA) * sc;
      emitTaperedQuadCurve(bb, mat, wx0, wy0, wx1, wy1, wx2, wy2, r0, r1, segs, partCode, goldFlag, depthLight, alpha);
   }

   private static void emitTaperedQuadCurve(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float cx, float cy, float x1, float y1,
      float r0, float r1, int segs,
      int partCode, int goldFlag, int depthLight, int alpha
   ) {
      float pAx = 0, pAy = 0, pBx = 0, pBy = 0, pU = 0;
      for (int i = 0; i <= segs; i++) {
         float u = i / (float)segs;
         float mu = 1.0F - u;
         float px = mu * mu * x0 + 2.0F * mu * u * cx + u * u * x1;
         float py = mu * mu * y0 + 2.0F * mu * u * cy + u * u * y1;
         float dx = 2.0F * mu * (cx - x0) + 2.0F * u * (x1 - cx);
         float dy = 2.0F * mu * (cy - y0) + 2.0F * u * (y1 - cy);
         float len = Math.max(0.001F, (float)Math.hypot(dx, dy));
         float nx = -dy / len;
         float ny = dx / len;
         float rad = Mth.lerp((float)Math.pow(u, 0.85), r0, r1);
         float ax = px - nx * rad;
         float ay = py - ny * rad;
         float bx = px + nx * rad;
         float by = py + ny * rad;
         if (i > 0) {
            emitStripQuad(bb, mat, pAx, pAy, pBx, pBy, ax, ay, bx, by, pU, u, -1.0F, 1.0F, partCode, goldFlag, depthLight, alpha);
         }
         pAx = ax; pAy = ay; pBx = bx; pBy = by; pU = u;
      }
   }

   private static void emitLocalCubicRibbon(
      BufferBuilder bb, Matrix4f mat,
      float hx, float hy, float cosA, float sinA, float sc,
      float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
      float r0, float r1, int segs,
      int partCode, int goldFlag, int depthLight, int alpha
   ) {
      float pAx = 0, pAy = 0, pBx = 0, pBy = 0, pU = 0;
      for (int i = 0; i <= segs; i++) {
         float u = i / (float)segs;
         float mu = 1.0F - u;
         float lx = mu * mu * mu * x0 + 3.0F * mu * mu * u * x1 + 3.0F * mu * u * u * x2 + u * u * u * x3;
         float ly = mu * mu * mu * y0 + 3.0F * mu * mu * u * y1 + 3.0F * mu * u * u * y2 + u * u * u * y3;
         float dlx = 3.0F * mu * mu * (x1 - x0) + 6.0F * mu * u * (x2 - x1) + 3.0F * u * u * (x3 - x2);
         float dly = 3.0F * mu * mu * (y1 - y0) + 6.0F * mu * u * (y2 - y1) + 3.0F * u * u * (y3 - y2);
         float px = hx + (lx * cosA - ly * sinA) * sc;
         float py = hy + (lx * sinA + ly * cosA) * sc;
         float dx = (dlx * cosA - dly * sinA);
         float dy = (dlx * sinA + dly * cosA);
         float len = Math.max(0.001F, (float)Math.hypot(dx, dy));
         float nx = -dy / len;
         float ny = dx / len;
         float rad = Mth.lerp(u, r0, r1);
         float ax = px - nx * rad;
         float ay = py - ny * rad;
         float bx = px + nx * rad;
         float by = py + ny * rad;
         if (i > 0) {
            emitStripQuad(bb, mat, pAx, pAy, pBx, pBy, ax, ay, bx, by, pU, u, -1.0F, 1.0F, partCode, goldFlag, depthLight, alpha);
         }
         pAx = ax; pAy = ay; pBx = bx; pBy = by; pU = u;
      }
   }

   private static void emitQuadBillboard(
      BufferBuilder bb, Matrix4f mat, float cx, float cy, float rad,
      int partCode, int goldFlag, int depthLight, int alpha
   ) {
      vtx(bb, mat, cx - rad, cy - rad, partCode, goldFlag, depthLight, alpha, 0.0F, 0.0F);
      vtx(bb, mat, cx - rad, cy + rad, partCode, goldFlag, depthLight, alpha, 0.0F, 1.0F);
      vtx(bb, mat, cx + rad, cy + rad, partCode, goldFlag, depthLight, alpha, 1.0F, 1.0F);

      vtx(bb, mat, cx - rad, cy - rad, partCode, goldFlag, depthLight, alpha, 0.0F, 0.0F);
      vtx(bb, mat, cx + rad, cy + rad, partCode, goldFlag, depthLight, alpha, 1.0F, 1.0F);
      vtx(bb, mat, cx + rad, cy - rad, partCode, goldFlag, depthLight, alpha, 1.0F, 0.0F);
   }

   private static void emitStripQuad(
      BufferBuilder bb, Matrix4f mat,
      float ax0, float ay0, float bx0, float by0,
      float ax1, float ay1, float bx1, float by1,
      float u0, float u1, float v0, float v1,
      int partCode, int goldFlag, int depthLight, int alpha
   ) {
      vtx(bb, mat, ax0, ay0, partCode, goldFlag, depthLight, alpha, u0, v0);
      vtx(bb, mat, bx0, by0, partCode, goldFlag, depthLight, alpha, u0, v1);
      vtx(bb, mat, bx1, by1, partCode, goldFlag, depthLight, alpha, u1, v1);

      vtx(bb, mat, ax0, ay0, partCode, goldFlag, depthLight, alpha, u0, v0);
      vtx(bb, mat, bx1, by1, partCode, goldFlag, depthLight, alpha, u1, v1);
      vtx(bb, mat, ax1, ay1, partCode, goldFlag, depthLight, alpha, u1, v0);
   }

   private static void vtx(
      BufferBuilder bb, Matrix4f mat, float x, float y,
      int r, int g, int b, int a, float u, float v
   ) {
      bb.vertex(mat, x, y, 0.0F).color(r, g, b, a).uv(u, v).endVertex();
   }

   private static int clampByte(int v) {
      return Math.max(0, Math.min(255, v));
   }
}
