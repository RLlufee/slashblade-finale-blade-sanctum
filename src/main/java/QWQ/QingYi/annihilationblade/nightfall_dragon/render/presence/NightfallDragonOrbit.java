package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * 二态双神龙独立盘天轨道求解器。
 * <p>
 * 采样坐标位于玩家脊背正交基空间（+X 向左、+Y 向上、+Z 朝前，原点为躯干锚点），
 * 双龙分居左右半域并错相 180 度，在高空巨轮外域与广角两翼间形成 6.60m 级闭合双螺旋盘升轨迹。
 */
final class NightfallDragonOrbit {
   private static final float BASE_LENGTH = 6.60F;
   private static final float ANGLE_STEP = 0.028F;
   private static final int MAX_STEPS = 280;

   private final Vector3f current = new Vector3f();
   private final Vector3f next = new Vector3f();
   private final Vector3f delta = new Vector3f();
   private final Vector3f offset = new Vector3f();

   /**
    * 从龙头至龙尾按定长弦距采样闭合轨迹点。
    *
    * @param points 输出脊点数组（至少包含 {@code segments + 1} 项）
    * @param segments 龙躯段数
    * @param orbitPhase 连续轨道相位（弧度）
    * @param dragon 龙索引（0=左侧紫渊苍龙，1=右侧熔金苍龙）
    * @param combat 战斗俯冲权重（0..1）
    * @param radialScale 水平外扩与景深缩放系数（随净空与形态权变化）
    * @param heightScale 垂向升腾高度缩放系数
    * @param lengthScale 龙体总长缩放系数
    */
   void sample(
      Vector3f[] points,
      int segments,
      float orbitPhase,
      int dragon,
      float combat,
      float radialScale,
      float heightScale,
      float lengthScale
   ) {
      float side = (dragon == 0) ? 1.0F : -1.0F;
      float phase = orbitPhase + dragon * Mth.PI + 0.72F;
      float step = (BASE_LENGTH * Math.max(0.28F, lengthScale)) / segments;
      float lengthSq = step * step;

      point(this.current, phase, side, combat, radialScale, heightScale);
      points[0].set(this.current);
      int index = 1;
      for (int i = 1; i <= MAX_STEPS && index <= segments; i++) {
         point(this.next, phase - i * ANGLE_STEP, side, combat, radialScale, heightScale);
         this.delta.set(this.next).sub(this.current);
         float a = this.delta.lengthSquared();
         while (index <= segments && a > 1.0E-10F && points[index - 1].distanceSquared(this.next) >= lengthSq) {
            this.offset.set(this.current).sub(points[index - 1]);
            float b = this.offset.dot(this.delta);
            float c = this.offset.lengthSquared() - lengthSq;
            float u = (-b + Mth.sqrt(Math.max(0.0F, b * b - a * c))) / a;
            points[index++].set(this.current).fma(Mth.clamp(u, 0.0F, 1.0F), this.delta);
         }
         this.current.set(this.next);
      }
      while (index <= segments) {
         points[index++].set(this.current);
      }
   }

   private static void point(
      Vector3f out, float angle, float side, float combat, float radialScale, float heightScale
   ) {
      float c = Mth.cos(angle);
      float s = Mth.sin(angle);
      float s2 = Mth.sin(2.0F * angle + 1.65F);
      float forward = Math.max(0.0F, s);
      float dive = forward * forward * combat;
      // 外侧下掠于巨型圣阵与高悬龙珠外缘，内侧弧顶高扬至巨轮上方并偏后，避开巨剑翼面与正面视野。
      float highArc = 0.5F * (1.0F - c);
      float rawX = 2.65F + 0.92F * c + 0.36F * forward * (1.0F - c);
      float rawY = -0.35F + 4.15F * highArc + 0.58F * s2 + 0.24F * s + 0.30F * dive;
      float rawZ = -0.78F - 1.15F * highArc + 1.65F * s + 0.42F * forward * highArc + 2.45F * dive;
      out.set(side * rawX * radialScale, rawY * heightScale, rawZ * radialScale);
   }
}
