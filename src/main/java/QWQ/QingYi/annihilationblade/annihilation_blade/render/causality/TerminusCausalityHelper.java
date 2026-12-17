package QWQ.QingYi.annihilationblade.annihilation_blade.render.causality;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.CausalityCollapsePattern;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SE 3「因果坍缩·时空裂痕」双端/离屏复用纯数学工具集（Step T3.3）。
 * <p>
 * 零 Minecraft 客户端单例依赖，提供：
 * <ul>
 *   <li>与 GLSL {@code ab_causality_rift} 1:1 锁步的 3D 正交基滚转角编解码（零动态分支、无限多裂痕单 VBO 批处理核心）；</li>
 *   <li>三频非对称锯齿裂口曲线与次级崩折采样；</li>
 *   <li>四拍裂痕生命周期包络（骤裂 → 呼吸滞留 → 合缝封刃 → 3.0 秒透明空间愈合残疤）；</li>
 *   <li>喉心潮汐拉丝吞噬（Spaghettification）变形与宿主痉挛过载曲线。</li>
 * </ul>
 */
public final class TerminusCausalityHelper {
   /** 裂痕合缝后在原位残留的透明空间折射愈合残疤持续时长（tick，60 tick = 3.0 秒）。 */
   public static final int RESIDUAL_SCAR_TICKS = 60;
   /** 滚转角编码精度：14 bit（0..16383），角度误差 < 0.022°。 */
   public static final int ROLL_RESOLUTION = 16384;

   private TerminusCausalityHelper() {
   }

   /**
    * 将满足右手正交关系（{@code across × spine = +faceNormal}）的局部基底编码为 {@code [0, 16383]} 整数，
    * 与 GLSL {@code stSafeOrthoBasis(N, t0, b0)} + {@code vRollRad} 精确位级互逆。
    */
   public static int encodeRollIndex(Vector3f across, Vector3f spine, Vector3f faceNormal) {
      float nx = faceNormal.x;
      float ny = faceNormal.y;
      float nz = faceNormal.z;
      float nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      if (nLen > 1.0E-6F) {
         nx /= nLen;
         ny /= nLen;
         nz /= nLen;
      } else {
         nx = 0.0F;
         ny = 0.0F;
         nz = 1.0F;
      }

      // 与 st_common.glsl#stSafeOrthoBasis 逐行等价
      float ux = Math.abs(ny) < 0.92F ? 0.0F : 1.0F;
      float uy = Math.abs(ny) < 0.92F ? 1.0F : 0.0F;
      float uz = 0.0F;

      // t0 = normalize(cross(up, n))
      float t0x = uy * nz - uz * ny;
      float t0y = uz * nx - ux * nz;
      float t0z = ux * ny - uy * nx;
      float tLen = (float)Math.sqrt(t0x * t0x + t0y * t0y + t0z * t0z);
      if (tLen > 1.0E-6F) {
         t0x /= tLen;
         t0y /= tLen;
         t0z /= tLen;
      } else {
         t0x = 1.0F;
         t0y = 0.0F;
         t0z = 0.0F;
      }

      // b0 = cross(n, t0)
      float b0x = ny * t0z - nz * t0y;
      float b0y = nz * t0x - nx * t0z;
      float b0z = nx * t0y - ny * t0x;

      float cr = spine.x * b0x + spine.y * b0y + spine.z * b0z;
      float sr = spine.x * t0x + spine.y * t0y + spine.z * t0z;
      double ang = Math.atan2(sr, cr);
      if (ang < 0.0) {
         ang += Math.PI * 2.0;
      }
      int idx = (int)Math.round((ang / (Math.PI * 2.0)) * ROLL_RESOLUTION) % ROLL_RESOLUTION;
      return idx < 0 ? idx + ROLL_RESOLUTION : idx;
   }

   /** 与 GLSL 完全等价的正交基解码辅助（供单元测试验真与离屏校验复用）。 */
   public static void decodeOrthoBasis(Vector3f faceNormal, int rollIndex, Vector3f outAcross, Vector3f outSpine) {
      float nx = faceNormal.x;
      float ny = faceNormal.y;
      float nz = faceNormal.z;
      float nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      if (nLen > 1.0E-6F) {
         nx /= nLen;
         ny /= nLen;
         nz /= nLen;
      } else {
         nx = 0.0F;
         ny = 0.0F;
         nz = 1.0F;
      }
      float ux = Math.abs(ny) < 0.92F ? 0.0F : 1.0F;
      float uy = Math.abs(ny) < 0.92F ? 1.0F : 0.0F;
      float t0x = uy * nz;
      float t0y = -ux * nz;
      float t0z = ux * ny - uy * nx;
      float tLen = (float)Math.sqrt(t0x * t0x + t0y * t0y + t0z * t0z);
      if (tLen > 1.0E-6F) {
         t0x /= tLen;
         t0y /= tLen;
         t0z /= tLen;
      }
      float b0x = ny * t0z - nz * t0y;
      float b0y = nz * t0x - nx * t0z;
      float b0z = nx * t0y - ny * t0x;

      float rad = ((rollIndex & (ROLL_RESOLUTION - 1)) / (float)ROLL_RESOLUTION) * FxMath.TAU;
      float cr = (float)Math.cos(rad);
      float sr = (float)Math.sin(rad);
      outAcross.set(cr * t0x - sr * b0x, cr * t0y - sr * b0y, cr * t0z - sr * b0z).normalize();
      outSpine.set(sr * t0x + cr * b0x, sr * t0y + cr * b0y, sr * t0z + cr * b0z).normalize();
   }

   /** 非对称三频裂口锯齿脊线偏移（归一化至 halfH，自带两处自然崩折角，告别对称纺锤）。 */
   public static float evalRiftJag(float u, float seedPhase) {
      float mainWave = (float)Math.sin(u * 3.6 + seedPhase) * 0.052F;
      float midKink = (float)Math.sin(u * 9.8 + seedPhase * 2.13) * 0.024F;
      float fineTooth = (float)Math.cos(u * 19.5 + seedPhase * 3.41) * 0.011F;
      // 非对称腰部硬折角（让每道裂痕如同被利刃崩开的厚玻璃断口）
      float kinkPos = 0.22F * (float)Math.sin(seedPhase * 1.37);
      float hardKink = (u > kinkPos ? 1.0F : -1.0F) * 0.018F * (float)Math.exp(-Math.abs(u - kinkPos) * 4.5);
      return mainWave + midKink + fineTooth + hardKink;
   }

   /** 裂痕吞噬目标后的痉挛过载脉动曲线（0..1，瞬时暴冲后阻尼衰减）。 */
   public static float devourPulseCurve(float elapsedSincePulse) {
      if (elapsedSincePulse < 0.0F || elapsedSincePulse > CausalityCollapsePattern.DEVOUR_PULSE_TICKS) {
         return 0.0F;
      }
      float k = elapsedSincePulse / (float)CausalityCollapsePattern.DEVOUR_PULSE_TICKS;
      return FxMath.envelope(k, 0.16F, 0.34F) * (1.0F + 0.16F * (float)Math.sin(elapsedSincePulse * 1.48F));
   }

   /** 裂痕开合度曲线（0..1.32）：0..3.5t 骤裂弹性微过冲 → 滞留期冷峻呼吸 → 尾声干脆合缝归零。 */
   public static float crackOpenCurve(float localAge, int duration, float seedPhase, float devourPulse) {
      if (localAge < 0.0F || localAge > duration) {
         return 0.0F;
      }
      float openEnd = Math.max(2.5F, CausalityCollapsePattern.OPEN_TICKS * 0.9F);
      float openK = FxMath.clamp01(localAge / openEnd);
      float open = FxMath.easeOutCubic(openK) * (1.0F + 0.14F * (float)Math.sin(Math.PI * openK));
      float closeStart = Math.max(openEnd + 4.0F, duration - CausalityCollapsePattern.CLOSE_TICKS);
      float close = 1.0F - FxMath.easeInCubic(FxMath.window(localAge, closeStart, duration - 0.8F));
      float breathe = 0.94F + 0.06F * (float)Math.sin(localAge * 0.34F + seedPhase);
      return open * close * breathe * (1.0F + 0.34F * devourPulse);
   }

   /** 裂痕纵向长度包络（初裂瞬间从中心疾速撕向两端，合缝尾声自两端压紧收束）。 */
   public static float lengthScaleCurve(float localAge, int duration) {
      if (localAge < 0.0F || localAge > duration) {
         return 0.0F;
      }
      float open = FxMath.easeOutCubic(FxMath.window(localAge, 0.0F, 2.4F));
      float closeStart = Math.max(8.0F, duration - CausalityCollapsePattern.CLOSE_TICKS + 4.5F);
      float close = 1.0F - FxMath.easeInCubic(FxMath.window(localAge, closeStart, duration));
      return open * close;
   }

   /** 初裂爆发瞬闪曲线（0..5.5t）。 */
   public static float openFlashCurve(float localAge) {
      if (localAge < 0.0F || localAge > 5.5F) {
         return 0.0F;
      }
      return FxMath.envelope(localAge / 5.5F, 0.14F, 0.34F);
   }

   /** 临终合缝封刃线闪光曲线（最后 2.8t 裂口收紧合缝瞬间闪出一道冷白细针封口，绝不在裂口大张时提前穿帮）。 */
   public static float sealGlintCurve(float localAge, int duration) {
      float start = duration - 2.8F;
      float end = duration + 1.4F;
      if (localAge < start || localAge > end) {
         return 0.0F;
      }
      return FxMath.envelope((localAge - start) / Math.max(1.0F, end - start), 0.32F, 0.52F);
   }

   /**
    * 闭合后 3.0 秒透明空间愈合残疤强度曲线（0..1）：
    * 在裂痕刚合拢归缝时平滑接棒（{@code localAge = duration - 1.2 .. duration + RESIDUAL_SCAR_TICKS}），
    * 随时间自两端向中心柔和愈合抹平。
    */
   public static float residualScarAlpha(float localAge, int duration) {
      float start = duration - 1.2F;
      float end = duration + RESIDUAL_SCAR_TICKS;
      if (localAge <= start || localAge >= end) {
         return 0.0F;
      }
      float fadeIn = FxMath.window(localAge, start, duration + 1.2F);
      float k = FxMath.clamp01((localAge - duration) / (float)RESIDUAL_SCAR_TICKS);
      float fadeOut = (1.0F - k) * (1.0F - 0.35F * k);
      return fadeIn * fadeOut;
   }

   /** 闭合愈合残疤纵向收缩长度因子（由 0.92 随愈合缓收至 0.28）。 */
   public static float residualScarLengthScale(float localAge, int duration) {
      float k = FxMath.clamp01((localAge - duration) / (float)RESIDUAL_SCAR_TICKS);
      return Mth.lerp(k * k, 0.92F, 0.28F);
   }

   /** 吞噬演出总进度（0..1）。 */
   public static float devourProgress(float localAge) {
      return FxMath.clamp01(localAge / (float)CausalityCollapsePattern.DEVOUR_FX_TICKS);
   }

   /** 吞噬第 1 拍：沿裂口脊线错位剪裂开合度（0..3.5t 骤裂，随后被吸拢归零）。 */
   public static float devourShearOpen(float localAge) {
      float open = FxMath.easeOutCubic(FxMath.window(localAge, 0.0F, 2.2F));
      float close = 1.0F - FxMath.easeInCubic(FxMath.window(localAge, 4.0F, 12.2F));
      return open * close;
   }

   /** 吞噬第 2 拍：沿裂口长轴潮汐拉丝倍率（Spaghettification：先拉长至 1.62×，后随吞没急剧抽缩至 0）。 */
   public static float devourSpineStretch(float localAge) {
      float stretchArch = (float)Math.sin(Math.PI * FxMath.window(localAge, 0.5F, 10.6F));
      float collapse = 1.0F - FxMath.easeInCubic(FxMath.window(localAge, 6.8F, 13.8F));
      return (1.0F + 0.62F * stretchArch) * collapse;
   }

   /** 吞噬第 2 拍：法向/横向压扁系数（采用凌厉二次加速曲线，1.2..12.2t 内果断收薄成丝带钻入狭缝）。 */
   public static float devourFlattenScale(float localAge) {
      float w = FxMath.window(localAge, 1.2F, 12.2F);
      float k = w * w;
      return Mth.lerp(k, 1.0F, 0.025F);
   }

   /** 吞噬第 2 拍：向异界镜廊深处潜入偏移（2.0..12.5t 沿 -faceNormal 深度抽吸至共享 D24 腔室完成硬件深度吞噬）。 */
   public static float devourDepthPush(float localAge) {
      float w = FxMath.window(localAge, 2.0F, 12.5F);
      float k = w * w;
      return k * 0.72F;
   }
}
