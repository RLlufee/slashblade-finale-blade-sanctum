package QWQ.QingYi.annihilationblade.annihilation_blade.render.judgement;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」三阶 3D 刃体与基础立体图元发射器（Step T4.2）。
 * <p>
 * 独立承载三阶层层解离刃体（母刃 8 段反曲太刀 / 子刃 4 段折面晶刃 / 追踪 2 段崩裂针刃）与
 * 物理镰刃断弧、斜接黑曜三角、斩绝线、立式残缝、超锐内凹 4 芒星及顶点打包辅助，
 * 确保 {@link TerminusJudgementMeshBuilder} 专注调度与 VBO 生命周期且单类严格 {@code < 1,000} 行。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusJudgementPrimitives {
   private static final Vector3f KEY_LIGHT = new Vector3f(0.32F, 0.82F, 0.46F).normalize();

   private TerminusJudgementPrimitives() {
   }

   /** 母刃（Role 0）：8 段平滑反曲东方太刀（黑曜皇家蓝背脊 + 铂银冷星白切锋 + 紧凑菱形小护手）。返回追加顶点数。 */
   static int emitMasterKatana(
      BufferBuilder buf,
      float ox, float oy, float oz, Vec3 dir, float rollRad, float scale,
      float phase, float overload, float bp, float alpha, float seed, float dissolve, float speedGlow, float splitFlash
   ) {
      float[] b = rolledBasis(dir, rollRad);
      float rX = b[0], rY = b[1], rZ = b[2], uX = b[3], uY = b[4], uZ = b[5], fX = b[6], fY = b[7], fZ = b[8];

      float bladeLen = 1.92F * scale;
      float hiltLen = 0.30F * scale;
      float maxHalfW = 0.078F * scale;
      float maxHalfT = 0.032F * scale;
      float sori = 0.115F * scale;

      int cr = toByte(phase), cg = toByte(overload), cb = toByte(bp), ca = toByte(alpha);
      int uv1y = packU14(dissolve), uv2x = packU14(speedGlow), uv2y = packU14(splitFlash);
      int pSpine = packUv1(0, seed), pEdge = packUv1(1, seed), pGuard = packUv1(2, seed);

      int verts = 0;
      int segs = 8;
      float prevT = 0.0F;
      for (int s = 1; s <= segs; s++) {
         float t0 = prevT, t1 = (float)s / segs;
         prevT = t1;
         float w0 = maxHalfW * (1.0F - 0.16F * t0) * (t0 > 0.84F ? (1.0F - (t0 - 0.84F) / 0.16F) : 1.0F);
         float w1 = maxHalfW * (1.0F - 0.16F * t1) * (t1 > 0.84F ? Math.max(0.0F, 1.0F - (t1 - 0.84F) / 0.16F) : 1.0F);
         float th0 = maxHalfT * (1.0F - 0.48F * t0), th1 = maxHalfT * (1.0F - 0.48F * t1);
         float z0 = t0 * bladeLen, z1 = t1 * bladeLen;
         float y0 = sori * t0 * t0, y1 = sori * t1 * t1;

         float sp0x = ox + fX * z0 + uX * (y0 + w0 * 0.78F), sp0y = oy + fY * z0 + uY * (y0 + w0 * 0.78F), sp0z = oz + fZ * z0 + uZ * (y0 + w0 * 0.78F);
         float ed0x = ox + fX * z0 + uX * (y0 - w0), ed0y = oy + fY * z0 + uY * (y0 - w0), ed0z = oz + fZ * z0 + uZ * (y0 - w0);
         float lf0x = ox + fX * z0 + uX * (y0 + w0 * 0.12F) + rX * th0, lf0y = oy + fY * z0 + uY * (y0 + w0 * 0.12F) + rY * th0, lf0z = oz + fZ * z0 + uZ * (y0 + w0 * 0.12F) + rZ * th0;
         float rt0x = ox + fX * z0 + uX * (y0 + w0 * 0.12F) - rX * th0, rt0y = oy + fY * z0 + uY * (y0 + w0 * 0.12F) - rY * th0, rt0z = oz + fZ * z0 + uZ * (y0 + w0 * 0.12F) - rZ * th0;

         if (s == segs) {
            float tipX = ox + fX * bladeLen + uX * (sori + 0.012F * scale);
            float tipY = oy + fY * bladeLen + uY * (sori + 0.012F * scale);
            float tipZ = oz + fZ * bladeLen + uZ * (sori + 0.012F * scale);
            emitTri(buf, sp0x, sp0y, sp0z, t0, 0.0F, lf0x, lf0y, lf0z, t0, 0.54F, tipX, tipY, tipZ, 1.0F, 0.54F, rX * 0.85F + uX * 0.52F, rY * 0.85F + uY * 0.52F, rZ * 0.85F + uZ * 0.52F, cr, cg, cb, ca, pSpine, uv1y, uv2x, uv2y);
            emitTri(buf, lf0x, lf0y, lf0z, t0, 0.54F, ed0x, ed0y, ed0z, t0, 1.0F, tipX, tipY, tipZ, 1.0F, 1.0F, rX * 0.82F - uX * 0.57F, rY * 0.82F - uY * 0.57F, rZ * 0.82F - uZ * 0.57F, cr, cg, cb, ca, pEdge, uv1y, uv2x, uv2y);
            emitTri(buf, rt0x, rt0y, rt0z, t0, 0.54F, sp0x, sp0y, sp0z, t0, 0.0F, tipX, tipY, tipZ, 1.0F, 0.54F, -rX * 0.85F + uX * 0.52F, -rY * 0.85F + uY * 0.52F, -rZ * 0.85F + uZ * 0.52F, cr, cg, cb, ca, pSpine, uv1y, uv2x, uv2y);
            emitTri(buf, ed0x, ed0y, ed0z, t0, 1.0F, rt0x, rt0y, rt0z, t0, 0.54F, tipX, tipY, tipZ, 1.0F, 1.0F, -rX * 0.82F - uX * 0.57F, -rY * 0.82F - uY * 0.57F, -rZ * 0.82F - uZ * 0.57F, cr, cg, cb, ca, pEdge, uv1y, uv2x, uv2y);
            verts += 12;
         } else {
            float sp1x = ox + fX * z1 + uX * (y1 + w1 * 0.78F), sp1y = oy + fY * z1 + uY * (y1 + w1 * 0.78F), sp1z = oz + fZ * z1 + uZ * (y1 + w1 * 0.78F);
            float ed1x = ox + fX * z1 + uX * (y1 - w1), ed1y = oy + fY * z1 + uY * (y1 - w1), ed1z = oz + fZ * z1 + uZ * (y1 - w1);
            float lf1x = ox + fX * z1 + uX * (y1 + w1 * 0.12F) + rX * th1, lf1y = oy + fY * z1 + uY * (y1 + w1 * 0.12F) + rY * th1, lf1z = oz + fZ * z1 + uZ * (y1 + w1 * 0.12F) + rZ * th1;
            float rt1x = ox + fX * z1 + uX * (y1 + w1 * 0.12F) - rX * th1, rt1y = oy + fY * z1 + uY * (y1 + w1 * 0.12F) - rY * th1, rt1z = oz + fZ * z1 + uZ * (y1 + w1 * 0.12F) - rZ * th1;

            emitQuad(buf, sp0x, sp0y, sp0z, lf0x, lf0y, lf0z, lf1x, lf1y, lf1z, sp1x, sp1y, sp1z, t0, 0.0F, t0, 0.54F, t1, 0.54F, t1, 0.0F, rX * 0.85F + uX * 0.52F, rY * 0.85F + uY * 0.52F, rZ * 0.85F + uZ * 0.52F, cr, cg, cb, ca, pSpine, uv1y, uv2x, uv2y);
            emitQuad(buf, rt0x, rt0y, rt0z, sp0x, sp0y, sp0z, sp1x, sp1y, sp1z, rt1x, rt1y, rt1z, t0, 0.54F, t0, 0.0F, t1, 0.0F, t1, 0.54F, -rX * 0.85F + uX * 0.52F, -rY * 0.85F + uY * 0.52F, -rZ * 0.85F + uZ * 0.52F, cr, cg, cb, ca, pSpine, uv1y, uv2x, uv2y);
            emitQuad(buf, lf0x, lf0y, lf0z, ed0x, ed0y, ed0z, ed1x, ed1y, ed1z, lf1x, lf1y, lf1z, t0, 0.54F, t0, 1.0F, t1, 1.0F, t1, 0.54F, rX * 0.82F - uX * 0.57F, rY * 0.82F - uY * 0.57F, rZ * 0.82F - uZ * 0.57F, cr, cg, cb, ca, pEdge, uv1y, uv2x, uv2y);
            emitQuad(buf, ed0x, ed0y, ed0z, rt0x, rt0y, rt0z, rt1x, rt1y, rt1z, ed1x, ed1y, ed1z, t0, 1.0F, t0, 0.54F, t1, 0.54F, t1, 1.0F, -rX * 0.82F - uX * 0.57F, -rY * 0.82F - uY * 0.57F, -rZ * 0.82F - uZ * 0.57F, cr, cg, cb, ca, pEdge, uv1y, uv2x, uv2y);
            verts += 24;
         }
      }

      float gw = 0.072F * scale, gh = 0.115F * scale, gt = 0.024F * scale;
      emitQuad(buf, ox + fX * gt + uX * gh, oy + fY * gt + uY * gh, oz + fZ * gt + uZ * gh,
         ox + fX * gt + rX * gw, oy + fY * gt + rY * gw, oz + fZ * gt + rZ * gw,
         ox + fX * gt - uX * gh, oy + fY * gt - uY * gh, oz + fZ * gt - uZ * gh,
         ox + fX * gt - rX * gw, oy + fY * gt - rY * gw, oz + fZ * gt - rZ * gw,
         0.0F, 0.0F, 0.0F, 0.5F, 0.0F, 1.0F, 0.0F, 0.5F, fX, fY, fZ, cr, cg, cb, ca, pGuard, uv1y, uv2x, uv2y);
      float tailX = ox - fX * hiltLen, tailY = oy - fY * hiltLen, tailZ = oz - fZ * hiltLen;
      float hw = 0.022F * scale, ht = 0.014F * scale;
      emitQuad(buf, ox + uX * hw, oy + uY * hw, oz + uZ * hw, ox + rX * ht, oy + rY * ht, oz + rZ * ht, tailX + rX * ht, tailY + rY * ht, tailZ + rZ * ht, tailX + uX * hw, tailY + uY * hw, tailZ + uZ * hw, 0, 0, 0, 0.5F, 0.2F, 0.5F, 0.2F, 0, rX + uX, rY + uY, rZ + uZ, cr, cg, cb, ca, pGuard, uv1y, uv2x, uv2y);
      emitQuad(buf, ox - rX * ht, oy - rY * ht, oz - rZ * ht, ox + uX * hw, oy + uY * hw, oz + uZ * hw, tailX + uX * hw, tailY + uY * hw, tailZ + uZ * hw, tailX - rX * ht, tailY - rY * ht, tailZ - rZ * ht, 0, 0.5F, 0, 0, 0.2F, 0, 0.2F, 0.5F, -rX + uX, -rY + uY, -rZ + uZ, cr, cg, cb, ca, pGuard, uv1y, uv2x, uv2y);
      emitQuad(buf, ox - uX * hw, oy - uY * hw, oz - uZ * hw, ox - rX * ht, oy - rY * ht, oz - rZ * ht, tailX - rX * ht, tailY - rY * ht, tailZ - rZ * ht, tailX - uX * hw, tailY - uY * hw, tailZ - uZ * hw, 0, 1, 0, 0.5F, 0.2F, 0.5F, 0.2F, 1, -rX - uX, -rY - uY, -rZ - uZ, cr, cg, cb, ca, pGuard, uv1y, uv2x, uv2y);
      emitQuad(buf, ox + rX * ht, oy + rY * ht, oz + rZ * ht, ox - uX * hw, oy - uY * hw, oz - uZ * hw, tailX - uX * hw, tailY - uY * hw, tailZ - uZ * hw, tailX + rX * ht, tailY + rY * ht, tailZ + rZ * ht, 0, 0.5F, 0, 1, 0.2F, 1, 0.2F, 0.5F, rX - uX, rY - uY, rZ - uZ, cr, cg, cb, ca, pGuard, uv1y, uv2x, uv2y);
      return verts + 30;
   }

   /** 子刃（Role 1）：4 段不对称双棱折面长晶刃（空间冰青单锋，告别胖菱形）。返回 24。 */
   static int emitSubCrystalBlade(
      BufferBuilder buf,
      float ox, float oy, float oz, Vec3 dir, float rollRad, float scale,
      float phase, float overload, float bp, float alpha, float seed, float dissolve, float speedGlow, float splitFlash
   ) {
      float[] b = rolledBasis(dir, rollRad);
      float rX = b[0], rY = b[1], rZ = b[2], uX = b[3], uY = b[4], uZ = b[5], fX = b[6], fY = b[7], fZ = b[8];
      float frontLen = 1.24F * scale, backLen = 0.28F * scale, hw = 0.098F * scale, ht = 0.036F * scale, curve = 0.066F * scale;
      int cr = toByte(phase), cg = toByte(overload), cb = toByte(bp), ca = toByte(alpha);
      int uv1y = packU14(dissolve), uv2x = packU14(speedGlow), uv2y = packU14(splitFlash);
      int pSpine = packUv1(3, seed), pEdge = packUv1(4, seed);

      float tipX = ox + fX * frontLen + uX * curve, tipY = oy + fY * frontLen + uY * curve, tipZ = oz + fZ * frontLen + uZ * curve;
      float backX = ox - fX * backLen, backY = oy - fY * backLen, backZ = oz - fZ * backLen;
      float midZ = frontLen * 0.42F, midC = curve * 0.25F;
      float mSpX = ox + fX * midZ + uX * (midC + hw * 0.65F), mSpY = oy + fY * midZ + uY * (midC + hw * 0.65F), mSpZ = oz + fZ * midZ + uZ * (midC + hw * 0.65F);
      float mEdX = ox + fX * midZ + uX * (midC - hw * 1.10F), mEdY = oy + fY * midZ + uY * (midC - hw * 1.10F), mEdZ = oz + fZ * midZ + uZ * (midC - hw * 1.10F);
      float mLfX = ox + fX * midZ + rX * ht, mLfY = oy + fY * midZ + rY * ht, mLfZ = oz + fZ * midZ + rZ * ht;
      float mRtX = ox + fX * midZ - rX * ht, mRtY = oy + fY * midZ - rY * ht, mRtZ = oz + fZ * midZ - rZ * ht;

      emitTri(buf, mSpX, mSpY, mSpZ, 0.42F, 0.0F, mLfX, mLfY, mLfZ, 0.42F, 0.54F, tipX, tipY, tipZ, 1.0F, 0.54F, rX + uX, rY + uY, rZ + uZ, cr, cg, cb, ca, pSpine, uv1y, uv2x, uv2y);
      emitTri(buf, mLfX, mLfY, mLfZ, 0.42F, 0.54F, mEdX, mEdY, mEdZ, 0.42F, 1.0F, tipX, tipY, tipZ, 1.0F, 1.0F, rX - uX, rY - uY, rZ - uZ, cr, cg, cb, ca, pEdge, uv1y, uv2x, uv2y);
      emitTri(buf, mRtX, mRtY, mRtZ, 0.42F, 0.54F, mSpX, mSpY, mSpZ, 0.42F, 0.0F, tipX, tipY, tipZ, 1.0F, 0.54F, -rX + uX, -rY + uY, -rZ + uZ, cr, cg, cb, ca, pSpine, uv1y, uv2x, uv2y);
      emitTri(buf, mEdX, mEdY, mEdZ, 0.42F, 1.0F, mRtX, mRtY, mRtZ, 0.42F, 0.54F, tipX, tipY, tipZ, 1.0F, 1.0F, -rX - uX, -rY - uY, -rZ - uZ, cr, cg, cb, ca, pEdge, uv1y, uv2x, uv2y);
      emitTri(buf, backX, backY, backZ, 0.0F, 0.54F, mLfX, mLfY, mLfZ, 0.42F, 0.54F, mSpX, mSpY, mSpZ, 0.42F, 0.0F, rX + uX, rY + uY, rZ + uZ, cr, cg, cb, ca, pSpine, uv1y, uv2x, uv2y);
      emitTri(buf, backX, backY, backZ, 0.0F, 0.54F, mEdX, mEdY, mEdZ, 0.42F, 1.0F, mLfX, mLfY, mLfZ, 0.42F, 0.54F, rX - uX, rY - uY, rZ - uZ, cr, cg, cb, ca, pEdge, uv1y, uv2x, uv2y);
      emitTri(buf, backX, backY, backZ, 0.0F, 0.54F, mSpX, mSpY, mSpZ, 0.42F, 0.0F, mRtX, mRtY, mRtZ, 0.42F, 0.54F, -rX + uX, -rY + uY, -rZ + uZ, cr, cg, cb, ca, pSpine, uv1y, uv2x, uv2y);
      emitTri(buf, backX, backY, backZ, 0.0F, 0.54F, mRtX, mRtY, mRtZ, 0.42F, 0.54F, mEdX, mEdY, mEdZ, 0.42F, 1.0F, -rX - uX, -rY - uY, -rZ - uZ, cr, cg, cb, ca, pEdge, uv1y, uv2x, uv2y);
      return 24;
   }

   /** 追踪碎刃（Role 2）：极锐微缩黑曜崩裂针刃（暗曜紫晶 + 克制洋红刃尖）。返回 24。 */
   static int emitTrackerNeedle(
      BufferBuilder buf,
      float ox, float oy, float oz, Vec3 dir, float rollRad, float scale,
      float phase, float overload, float bp, float alpha, float seed, float dissolve, float speedGlow, float splitFlash
   ) {
      float[] b = rolledBasis(dir, rollRad);
      float rX = b[0], rY = b[1], rZ = b[2], uX = b[3], uY = b[4], uZ = b[5], fX = b[6], fY = b[7], fZ = b[8];
      float fLen = 0.84F * scale, bLen = 0.22F * scale, hw = 0.068F * scale, ht = 0.028F * scale;
      int cr = toByte(phase), cg = toByte(overload), cb = toByte(bp), ca = toByte(alpha);
      int p = packUv1(5, seed), uv1y = packU14(dissolve), uv2x = packU14(speedGlow), uv2y = packU14(splitFlash);

      float tipX = ox + fX * fLen, tipY = oy + fY * fLen, tipZ = oz + fZ * fLen;
      float bkX = ox - fX * bLen, bkY = oy - fY * bLen, bkZ = oz - fZ * bLen;
      float aX = ox + uX * hw * 0.72F, aY = oy + uY * hw * 0.72F, aZ = oz + uZ * hw * 0.72F;
      float cX = ox - uX * hw * 1.15F, cY = oy - uY * hw * 1.15F, cZ = oz - uZ * hw * 1.15F;
      float lX = ox + rX * ht, lY = oy + rY * ht, lZ = oz + rZ * ht;
      float rtX = ox - rX * ht, rtY = oy - rY * ht, rtZ = oz - rZ * ht;

      emitTri(buf, aX, aY, aZ, 0.28F, 0.1F, lX, lY, lZ, 0.28F, 0.55F, tipX, tipY, tipZ, 1.0F, 0.9F, rX + uX, rY + uY, rZ + uZ, cr, cg, cb, ca, p, uv1y, uv2x, uv2y);
      emitTri(buf, lX, lY, lZ, 0.28F, 0.55F, cX, cY, cZ, 0.28F, 1.0F, tipX, tipY, tipZ, 1.0F, 1.0F, rX - uX, rY - uY, rZ - uZ, cr, cg, cb, ca, p, uv1y, uv2x, uv2y);
      emitTri(buf, rtX, rtY, rtZ, 0.28F, 0.55F, aX, aY, aZ, 0.28F, 0.1F, tipX, tipY, tipZ, 1.0F, 0.9F, -rX + uX, -rY + uY, -rZ + uZ, cr, cg, cb, ca, p, uv1y, uv2x, uv2y);
      emitTri(buf, cX, cY, cZ, 0.28F, 1.0F, rtX, rtY, rtZ, 0.28F, 0.55F, tipX, tipY, tipZ, 1.0F, 1.0F, -rX - uX, -rY - uY, -rZ - uZ, cr, cg, cb, ca, p, uv1y, uv2x, uv2y);
      emitTri(buf, bkX, bkY, bkZ, 0.0F, 0.5F, lX, lY, lZ, 0.28F, 0.55F, aX, aY, aZ, 0.28F, 0.1F, rX + uX, rY + uY, rZ + uZ, cr, cg, cb, ca, p, uv1y, uv2x, uv2y);
      emitTri(buf, bkX, bkY, bkZ, 0.0F, 0.5F, cX, cY, cZ, 0.28F, 1.0F, lX, lY, lZ, 0.28F, 0.55F, rX - uX, rY - uY, rZ - uZ, cr, cg, cb, ca, p, uv1y, uv2x, uv2y);
      emitTri(buf, bkX, bkY, bkZ, 0.0F, 0.5F, aX, aY, aZ, 0.28F, 0.1F, rtX, rtY, rtZ, 0.28F, 0.55F, -rX + uX, -rY + uY, -rZ + uZ, cr, cg, cb, ca, p, uv1y, uv2x, uv2y);
      emitTri(buf, bkX, bkY, bkZ, 0.0F, 0.5F, rtX, rtY, rtZ, 0.28F, 0.55F, cX, cY, cZ, 0.28F, 1.0F, -rX - uX, -rY - uY, -rZ - uZ, cr, cg, cb, ca, p, uv1y, uv2x, uv2y);
      return 24;
   }

   /** 物理镰刃收尖双斜坡 3D 黑曜断弧（仅迎光段亮冷锋）。 */
   static int emitCrescentArc(
      BufferBuilder buf, FxFrame frame, Vec3 center, Vector3f normal, float radius, float halfWidth, float ridgeHeight,
      float startAng, float endAng, int segs, float phase, float overload, float bp, float alpha, float seed, float tickMode
   ) {
      float cx = (float)(center.x - frame.camera.x), cy = (float)(center.y - frame.camera.y), cz = (float)(center.z - frame.camera.z);
      float nf = FxMath.window((float)Math.sqrt(cx * cx + cy * cy + cz * cz), 0.95F, 2.2F);
      if (nf <= 0.01F) {
         return 0;
      }
      Vector3f uAx = FxMath.perpendicular(normal).normalize();
      Vector3f vAx = new Vector3f(normal).cross(uAx).normalize();
      int cr = toByte(phase), cg = toByte(overload), cb = toByte(bp), ca = toByte(alpha * nf);
      int uv1x = packUv1(1, seed), uv1y = packU14(1.0F), uv2y = packU14(tickMode);
      float span = endAng - startAng;

      float midA = 0.5F * (startAng + endAng);
      float mrx = uAx.x * Mth.cos(midA) + vAx.x * Mth.sin(midA);
      float mry = uAx.y * Mth.cos(midA) + vAx.y * Mth.sin(midA);
      float mrz = uAx.z * Mth.cos(midA) + vAx.z * Mth.sin(midA);
      float arcLit = Mth.clamp((mrx * KEY_LIGHT.x + mry * KEY_LIGHT.y + mrz * KEY_LIGHT.z) * 0.58F + 0.62F, 0.45F, 1.0F);
      int uv2x = packU14(arcLit);

      for (int s = 0; s < segs; s++) {
         float u0 = (float)s / segs, u1 = (float)(s + 1) / segs;
         float taper0 = (float)Math.pow(Math.sin(u0 * Math.PI), 0.72);
         float taper1 = (float)Math.pow(Math.sin(u1 * Math.PI), 0.72);
         float hw0 = halfWidth * taper0, hw1 = halfWidth * taper1;
         float rh0 = ridgeHeight * taper0, rh1 = ridgeHeight * taper1;
         float a0 = startAng + span * u0, a1 = startAng + span * u1;
         float r0x = uAx.x * Mth.cos(a0) + vAx.x * Mth.sin(a0), r0y = uAx.y * Mth.cos(a0) + vAx.y * Mth.sin(a0), r0z = uAx.z * Mth.cos(a0) + vAx.z * Mth.sin(a0);
         float r1x = uAx.x * Mth.cos(a1) + vAx.x * Mth.sin(a1), r1y = uAx.y * Mth.cos(a1) + vAx.y * Mth.sin(a1), r1z = uAx.z * Mth.cos(a1) + vAx.z * Mth.sin(a1);

         float o0x = cx + r0x * (radius + hw0), o0y = cy + r0y * (radius + hw0), o0z = cz + r0z * (radius + hw0);
         float m0x = cx + r0x * radius + normal.x * rh0, m0y = cy + r0y * radius + normal.y * rh0, m0z = cz + r0z * radius + normal.z * rh0;
         float i0x = cx + r0x * (radius - hw0), i0y = cy + r0y * (radius - hw0), i0z = cz + r0z * (radius - hw0);

         float o1x = cx + r1x * (radius + hw1), o1y = cy + r1y * (radius + hw1), o1z = cz + r1z * (radius + hw1);
         float m1x = cx + r1x * radius + normal.x * rh1, m1y = cy + r1y * radius + normal.y * rh1, m1z = cz + r1z * radius + normal.z * rh1;
         float i1x = cx + r1x * (radius - hw1), i1y = cy + r1y * (radius - hw1), i1z = cz + r1z * (radius - hw1);

         emitQuad(buf, o0x, o0y, o0z, m0x, m0y, m0z, m1x, m1y, m1z, o1x, o1y, o1z, u0, 0.0F, u0, 0.5F, u1, 0.5F, u1, 0.0F, normal.x + r0x * 0.65F, normal.y + r0y * 0.65F, normal.z + r0z * 0.65F, cr, cg, cb, ca, uv1x, uv1y, uv2x, uv2y);
         emitQuad(buf, m0x, m0y, m0z, i0x, i0y, i0z, i1x, i1y, i1z, m1x, m1y, m1z, u0, 0.5F, u0, 1.0F, u1, 1.0F, u1, 0.5F, normal.x - r0x * 0.55F, normal.y - r0y * 0.55F, normal.z - r0z * 0.55F, cr, cg, cb, ca, uv1x, uv1y, uv2x, uv2y);
      }
      return segs * 12;
   }

   /** 贴地 3D 斜接黑曜蓝钢等边三角形（两座错角 60° 组成立体六芒星阵）。 */
   static int emitBeveledTriangle(
      BufferBuilder buf, FxFrame frame, Vec3 center, float radius, float rot, float halfWidth, float ridgeHeight,
      float phase, float overload, float bp, float alpha, float seed
   ) {
      float cx = (float)(center.x - frame.camera.x), cy = (float)(center.y - frame.camera.y), cz = (float)(center.z - frame.camera.z);
      float nf = FxMath.window((float)Math.sqrt(cx * cx + cy * cy + cz * cz), 0.95F, 2.2F);
      if (nf <= 0.01F) {
         return 0;
      }
      int cr = toByte(phase), cg = toByte(overload), cb = toByte(bp), ca = toByte(alpha * nf);
      int uv1x = packUv1(1, seed), uv1y = packU14(1.0F), uv2y = packU14(0.0F);
      for (int i = 0; i < 3; i++) {
         float a0 = rot + i * (FxMath.TAU / 3.0F);
         float a1 = rot + ((i + 1) % 3) * (FxMath.TAU / 3.0F);
         float p0x = cx + Mth.cos(a0) * radius, p0z = cz + Mth.sin(a0) * radius;
         float p1x = cx + Mth.cos(a1) * radius, p1z = cz + Mth.sin(a1) * radius;
         float dx = p1x - p0x, dz = p1z - p0z;
         float inv = 1.0F / Math.max(1.0E-4F, (float)Math.sqrt(dx * dx + dz * dz));
         float nx = dz * inv, nz = -dx * inv;
         float lit = Mth.clamp((nx * KEY_LIGHT.x + nz * KEY_LIGHT.z) * 0.58F + 0.60F, 0.42F, 1.0F);
         int uv2x = packU14(lit);
         emitQuad(buf, p0x + nx * halfWidth, cy, p0z + nz * halfWidth, p0x, cy + ridgeHeight, p0z, p1x, cy + ridgeHeight, p1z, p1x + nx * halfWidth, cy, p1z + nz * halfWidth,
            0.0F, 0.0F, 0.0F, 0.5F, 1.0F, 0.5F, 1.0F, 0.0F, nx * 0.6F, 0.8F, nz * 0.6F, cr, cg, cb, ca, uv1x, uv1y, uv2x, uv2y);
         emitQuad(buf, p0x, cy + ridgeHeight, p0z, p0x - nx * halfWidth, cy, p0z - nz * halfWidth, p1x - nx * halfWidth, cy, p1z - nz * halfWidth, p1x, cy + ridgeHeight, p1z,
            0.0F, 0.5F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.5F, -nx * 0.6F, 0.8F, -nz * 0.6F, cr, cg, cb, ca, uv1x, uv1y, uv2x, uv2y);
      }
      return 36;
   }

   static int emitSlashString(
      BufferBuilder buf, FxFrame frame, Vec3 a, Vec3 b, float reveal, float halfWidth, boolean major,
      float tint01, float phase, float overload, float bp, float alpha, float seed
   ) {
      float ax = (float)(a.x - frame.camera.x), ay = (float)(a.y - frame.camera.y), az = (float)(a.z - frame.camera.z);
      float bx = (float)(b.x - frame.camera.x), by = (float)(b.y - frame.camera.y), bz = (float)(b.z - frame.camera.z);
      float dx = bx - ax, dy = by - ay, dz = bz - az;
      if (dx * dx + dy * dy + dz * dz < 1.0E-5F) {
         return 0;
      }
      float mx = 0.5F * (ax + bx), my = 0.5F * (ay + by), mz = 0.5F * (az + bz);
      float sx = dy * (-mz) - dz * (-my), sy = dz * (-mx) - dx * (-mz), sz = dx * (-my) - dy * (-mx);
      float sl2 = sx * sx + sy * sy + sz * sz;
      if (sl2 < 1.0E-6F) {
         return 0;
      }
      float inv = halfWidth / (float)Math.sqrt(sl2);
      sx *= inv; sy *= inv; sz *= inv;
      float nf = 0.25F + 0.75F * FxMath.window((float)Math.sqrt(mx * mx + my * my + mz * mz), 0.9F, 2.2F);
      emitQuad(buf, ax - sx, ay - sy, az - sz, ax + sx, ay + sy, az + sz, bx + sx, by + sy, bz + sz, bx - sx, by - sy, bz - sz,
         0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F,
         0.0F, 1.0F, 0.0F, toByte(phase), toByte(overload), toByte(bp), toByte(alpha * nf),
         packUv1(3, seed), packU14(reveal), packU14(major ? 1.0F : 0.0F), packU14(tint01));
      return 6;
   }

   static int emitVerticalScar(
      BufferBuilder buf, FxFrame frame, Vec3 bot, Vec3 top, float halfWidth, float openF, float phase, float bp, float alpha, float seed
   ) {
      float ax = (float)(bot.x - frame.camera.x), ay = (float)(bot.y - frame.camera.y), az = (float)(bot.z - frame.camera.z);
      float bx = (float)(top.x - frame.camera.x), by = (float)(top.y - frame.camera.y), bz = (float)(top.z - frame.camera.z);
      float dx = bx - ax, dy = by - ay, dz = bz - az;
      float mx = 0.5F * (ax + bx), my = 0.5F * (ay + by), mz = 0.5F * (az + bz);
      float sx = dy * (-mz) - dz * (-my), sy = dz * (-mx) - dx * (-mz), sz = dx * (-my) - dy * (-mx);
      float sl2 = sx * sx + sy * sy + sz * sz;
      if (sl2 < 1.0E-6F) {
         return 0;
      }
      float inv = halfWidth / (float)Math.sqrt(sl2);
      sx *= inv; sy *= inv; sz *= inv;
      float nf = FxMath.window((float)Math.sqrt(mx * mx + my * my + mz * mz), 0.9F, 2.2F);
      if (nf <= 0.01F) {
         return 0;
      }
      emitQuad(buf, ax - sx, ay - sy, az - sz, ax + sx, ay + sy, az + sz, bx + sx, by + sy, bz + sz, bx - sx, by - sy, bz - sz,
         0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F,
         0.0F, 0.0F, 1.0F, toByte(phase), 0, toByte(bp), toByte(alpha * nf),
         packUv1(5, seed), packU14(openF), 0, 0);
      return 6;
   }

   static int emitPinStar(
      BufferBuilder buf, FxFrame frame, Vec3 pos, float size, float rot, float tint01, float phase, float overload, float bp, float alpha
   ) {
      float cx = (float)(pos.x - frame.camera.x), cy = (float)(pos.y - frame.camera.y), cz = (float)(pos.z - frame.camera.z);
      float nf = FxMath.window((float)Math.sqrt(cx * cx + cy * cy + cz * cz), 0.75F, 1.85F);
      if (nf <= 0.01F || alpha <= 0.008F) {
         return 0;
      }
      float c = Mth.cos(rot), s = Mth.sin(rot);
      float ux = (frame.left.x * c + frame.up.x * s) * size;
      float uy = (frame.left.y * c + frame.up.y * s) * size;
      float uz = (frame.left.z * c + frame.up.z * s) * size;
      float vx = (frame.up.x * c - frame.left.x * s) * size;
      float vy = (frame.up.y * c - frame.left.y * s) * size;
      float vz = (frame.up.z * c - frame.left.z * s) * size;
      emitQuad(buf, cx - ux - vx, cy - uy - vy, cz - uz - vz, cx + ux - vx, cy + uy - vy, cz + uz - vz,
         cx + ux + vx, cy + uy + vy, cz + uz + vz, cx - ux + vx, cy - uy + vy, cz - uz + vz,
         -1.0F, -1.0F, 1.0F, -1.0F, 1.0F, 1.0F, -1.0F, 1.0F,
         0.0F, 0.0F, 1.0F, toByte(phase), toByte(overload), toByte(bp), toByte(alpha * nf),
         packUv1(4, 0.5F), 0, packU14(tint01), 0);
      return 6;
   }

   /** 贴地深渊星影压底盘（partId=6，写入 flowBuilder 不写深度，将亮绿草地衬出高反差夜空舞台）。 */
   static int emitGroundPool(
      BufferBuilder buf, FxFrame frame, Vec3 center, float radius, float phase, float overload, float bp, float alpha, float seed
   ) {
      float cx = (float)(center.x - frame.camera.x), cy = (float)(center.y - frame.camera.y), cz = (float)(center.z - frame.camera.z);
      float nf = FxMath.window((float)Math.sqrt(cx * cx + cy * cy + cz * cz), 0.85F, 2.0F);
      if (nf <= 0.01F || alpha <= 0.01F || radius <= 0.1F) {
         return 0;
      }
      emitQuad(buf, cx - radius, cy, cz - radius, cx + radius, cy, cz - radius, cx + radius, cy, cz + radius, cx - radius, cy, cz + radius,
         0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F,
         0.0F, 1.0F, 0.0F, toByte(phase), toByte(overload), toByte(bp), toByte(alpha * nf),
         packUv1(6, seed), packU14(1.0F), 0, 0);
      return 6;
   }

   static int packUv1(int partId, float seed01) { return (partId & 15) | (toByte(seed01) << 4); }
   static int packU14(float v) { return Mth.clamp(Math.round(v * 16383.0F), 0, 16383); }
   static int toByte(float v) { return Mth.clamp(Math.round(v * 255.0F), 0, 255); }

   static void emitQuad(
      BufferBuilder buf,
      float x0, float y0, float z0, float x1, float y1, float z1,
      float x2, float y2, float z2, float x3, float y3, float z3,
      float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3,
      float nx, float ny, float nz, int r, int g, int b, int a, int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      emitTri(buf, x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2, nx, ny, nz, r, g, b, a, uv1x, uv1y, uv2x, uv2y);
      emitTri(buf, x0, y0, z0, u0, v0, x2, y2, z2, u2, v2, x3, y3, z3, u3, v3, nx, ny, nz, r, g, b, a, uv1x, uv1y, uv2x, uv2y);
   }

   static void emitTri(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float nx, float ny, float nz, int r, int g, int b, int a,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      emitTriAlpha3(buf, x0, y0, z0, u0, v0, a, x1, y1, z1, u1, v1, a, x2, y2, z2, u2, v2, a, nx, ny, nz, r, g, b, uv1x, uv1y, uv2x, uv2y);
   }

   static void emitTriAlpha3(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0, int a0,
      float x1, float y1, float z1, float u1, float v1, int a1,
      float x2, float y2, float z2, float u2, float v2, int a2,
      float nx, float ny, float nz, int r, int g, int b,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      buf.vertex(x0, y0, z0).color(r, g, b, a0).uv(u0, v0).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      buf.vertex(x1, y1, z1).color(r, g, b, a1).uv(u1, v1).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      buf.vertex(x2, y2, z2).color(r, g, b, a2).uv(u2, v2).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
   }

   private static float[] rolledBasis(Vec3 dir, float rollRad) {
      double fx = dir.x, fy = dir.y, fz = dir.z;
      double fl = Math.sqrt(fx * fx + fy * fy + fz * fz);
      if (fl < 1.0E-5) { fx = 0; fy = 0; fz = 1; } else { fx /= fl; fy /= fl; fz /= fl; }
      double rx0, ry0, rz0;
      if (Math.abs(fy) < 0.94) {
         rx0 = fz; ry0 = 0.0; rz0 = -fx;
      } else {
         rx0 = 0.0; ry0 = -fz; rz0 = fy;
      }
      double rl = Math.sqrt(rx0 * rx0 + ry0 * ry0 + rz0 * rz0);
      rx0 /= rl; ry0 /= rl; rz0 /= rl;
      double ux0 = fy * rz0 - fz * ry0, uy0 = fz * rx0 - fx * rz0, uz0 = fx * ry0 - fy * rx0;
      float c = Mth.cos(rollRad), s = Mth.sin(rollRad);
      return new float[]{
         (float)(rx0 * c + ux0 * s), (float)(ry0 * c + uy0 * s), (float)(rz0 * c + uz0 * s),
         (float)(-rx0 * s + ux0 * c), (float)(-ry0 * s + uy0 * c), (float)(-rz0 * s + uz0 * c),
         (float)fx, (float)fy, (float)fz
      };
   }
}
