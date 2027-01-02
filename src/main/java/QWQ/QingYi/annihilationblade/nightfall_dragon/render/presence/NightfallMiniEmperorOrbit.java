package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * 三态「太古小龙皇」非周期变速 360 度外域分层巡航轨道求解器。
 * <p>
 * 使用解析原函数 {@code ∫(0.5 + 0.5*sin(a))^4 da} 叠加非公度双频率 {@code f1 = 0.57, f2 = 0.371}
 * 驱动「悠然舒翼滑翔 ↔ 不定时 3x~4.8x 振翅疾掠」，并在脊背正交基空间中通过等弦长迭代维持 7.40m 体长恒定。
 * 外巡航道绕开主巨翼中腹与黑蚀吸积星环：过正前越顶不挡面容，过两翼低掠神柱外缘，过正后高越吸积环后上方，
 * 3 格矿洞下随净空深收拢压回 3x3x3m 界内。
 */
final class NightfallMiniEmperorOrbit {
   private static final float BASE_LENGTH = 7.40F;
   private static final float F1 = 0.57F;
   private static final float F2 = 0.371F;
   private static final float PHASE_STEP = 0.032F;
   private static final int MAX_STEPS = 280;

   private final Vector3f current = new Vector3f();
   private final Vector3f next = new Vector3f();
   private final Vector3f delta = new Vector3f();
   private final Vector3f offset = new Vector3f();

   private float lastHeadTheta;
   private float lastSurge01;

   /** 解析原函数：∫(0.5 + 0.5*sin(a))^4 da。 */
   private static float intSin4(float a) {
      return (35.0F / 128.0F) * a
         - (7.0F / 16.0F) * Mth.cos(a)
         - (7.0F / 64.0F) * Mth.sin(2.0F * a)
         + (1.0F / 48.0F) * Mth.cos(3.0F * a)
         + (1.0F / 512.0F) * Mth.sin(4.0F * a);
   }

   /** 返回最近一次采样求得的爆发疾掠权重（0=悠然滑翔，1=高速疾掠）。 */
   float lastSurge01() {
      return this.lastSurge01;
   }

   /** 返回最近一次采样求得的龙头轨道总相位（用于微缩双翼拍频与蛇行同步）。 */
   float lastHeadTheta() {
      return this.lastHeadTheta;
   }

   /**
    * 沿当前帧 360 度缓慢进动倾斜外环按等弦长采样太古小龙皇脊点。
    *
    * @param points 输出脊点数组（位于玩家脊背正交基局部空间：+X 左、+Y 上、+Z 前）
    * @param segments 龙躯段数
    * @param timeSec 周期模拟时间（秒）
    * @param clearance 空间净空（0.35..1.0）
    * @param combat 战斗俯冲权重（0..1）
    * @param weight 形态与坐骑总缩放
    * @param seedPhase 个体起始相位偏移（弧度）
    */
   void sample(
      Vector3f[] points,
      int segments,
      float timeSec,
      float clearance,
      float combat,
      float weight,
      float seedPhase
   ) {
      float t = timeSec + seedPhase;
      float s1 = 0.5F + 0.5F * Mth.sin(F1 * t);
      float s2 = 0.5F + 0.5F * Mth.sin(F2 * t + 2.1F);
      float w1 = s1 * s1 * s1 * s1;
      float w2 = s2 * s2 * s2 * s2;
      float omega = 0.44F + 0.96F * w1 + 0.84F * w2;
      float surge = Mth.clamp((omega - 0.54F) / 1.18F, 0.0F, 1.0F);
      float headTheta = 0.44F * t + (0.96F / F1) * intSin4(F1 * t) + (0.84F / F2) * intSin4(F2 * t + 2.1F) + 0.35F;

      this.lastHeadTheta = headTheta;
      this.lastSurge01 = surge;

      // 矿洞深收拢曲线：cl=1.0 释放 7.40m 外域分层航道，cl=0.42 收至 r<=1.16m、y<=2.43m。
      float cl2 = clearance * clearance;
      float spX = (0.020F + 0.980F * cl2) * weight;
      float spY = (0.012F + 0.988F * cl2) * weight;
      float spZ = (0.020F + 0.980F * cl2) * weight;
      float lenScale = (0.20F + 0.80F * cl2) * weight;

      float precessA = t * 0.17F;
      float precessB = t * 0.23F;
      float combatWave = combat * (0.5F + 0.5F * Mth.sin(t * 3.0F));
      float diveTight = 0.18F + 0.82F * cl2;
      float step = (BASE_LENGTH * Math.max(0.24F, lenScale)) / segments;
      float lengthSq = step * step;

      evalOrbitPoint(this.current, headTheta, headTheta, 0.0F, surge, precessA, precessB, spX, spY, spZ, combatWave * diveTight);
      points[0].set(this.current);

      int index = 1;
      for (int i = 1; i <= MAX_STEPS && index <= segments; i++) {
         float uApprox = Math.min(1.0F, (float)index / segments);
         evalOrbitPoint(this.next, headTheta - i * PHASE_STEP, headTheta, uApprox, surge, precessA, precessB, spX, spY, spZ, combatWave * diveTight);
         this.delta.set(this.next).sub(this.current);
         float a = this.delta.lengthSquared();
         while (index <= segments && a > 1.0E-10F && points[index - 1].distanceSquared(this.next) >= lengthSq) {
            this.offset.set(this.current).sub(points[index - 1]);
            float b = this.offset.dot(this.delta);
            float c = this.offset.lengthSquared() - lengthSq;
            float frac = (-b + Mth.sqrt(Math.max(0.0F, b * b - a * c))) / a;
            points[index++].set(this.current).fma(Mth.clamp(frac, 0.0F, 1.0F), this.delta);
         }
         this.current.set(this.next);
      }
      while (index <= segments) {
         points[index++].set(this.current);
      }
   }

   private static void evalOrbitPoint(
      Vector3f out,
      float ang,
      float headTheta,
      float u,
      float surge,
      float precessA,
      float precessB,
      float spX,
      float spY,
      float spZ,
      float combatWave
   ) {
      float ca = Mth.cos(ang);
      float sa = Mth.sin(ang);
      float rBreath = 1.0F + 0.055F * Mth.sin(ang * 2.0F - precessA) + 0.045F * surge;
      // 脊背正交基 +X 为左，+Z 为前；外扩航道绕开 11m 巨翼中腹与 Ø7.4m 倾斜吸积星环后缘。
      float rx = 4.95F * rBreath;
      float rz = (sa >= 0.0F ? 3.65F : 5.05F) * rBreath;

      float bodyEnv = Mth.sin(u * Mth.PI);
      float swimLat = Mth.sin(headTheta * 3.0F - u * 6.6F) * (0.16F + 0.12F * surge) * bodyEnv;
      float swimVer = Mth.cos(headTheta * 2.6F - u * 5.8F) * (0.14F + 0.10F * surge) * bodyEnv;

      float tiltWave = 0.32F * Mth.sin(ang - precessA) + 0.16F * Mth.cos(ang * 2.0F + precessB);
      float frontForward = Math.max(0.0F, sa);
      float frontClear = (float)Math.pow(frontForward, 1.35D) * 2.45F;
      float backAxis = (float)Math.exp(-(double)(ca * ca * 3.40F));
      float backClear = backAxis * Math.max(0.0F, -sa) * 4.05F;
      float sideDip = -(float)Math.pow(Math.abs(ca), 1.8D) * 0.48F;

      float mx = (-ca * rx + sa * swimLat) * spX;
      float mz = (sa * rz + ca * swimLat) * spZ;
      float my = (1.42F + tiltWave + frontClear + backClear + sideDip + swimVer + surge * 0.22F * frontForward) * spY;

      // 挥刀或锁敌时前段顺势切出，向正前上方俯冲逼近。
      if (combatWave > 0.01F) {
         float pull = Math.max(0.0F, 1.0F - u * 2.0F) * combatWave;
         float sideSign = Mth.cos(headTheta) >= 0.0F ? -1.0F : 1.0F;
         mx = mx * (1.0F - pull * 0.35F) + sideSign * 2.20F * pull * spX;
         my = my * (1.0F - pull * 0.28F) + 1.85F * pull * spY;
         mz = mz * (1.0F - pull * 0.35F) + 3.50F * pull * spZ;
      }
      out.set(mx, my, mz);
   }
}
