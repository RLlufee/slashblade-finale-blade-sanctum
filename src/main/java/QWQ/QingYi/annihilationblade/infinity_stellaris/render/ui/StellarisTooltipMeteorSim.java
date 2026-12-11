package QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui;

import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * 掌中观测终端 16 槽物理弯曲流星群模拟、角动量拖拽、水波纹池与多边形/走廊命中检测器（Step 9.2 自 {@link StellarisStickyTooltipController} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisTooltipMeteorSim {
   private StellarisTooltipMeteorSim() {
   }

   /** 预分配零 GC 的物理弯曲流星实体（维护 8 节点轨迹历史以精确提取二次贝塞尔 head/ctrl/tail）。 */
   static final class MeteorSlot {
      private static final int HIST = 8;
      boolean active;
      boolean captured;
      float x;
      float y;
      float vx;
      float vy;
      float age;
      float maxAge;
      float intensity;
      float colorTint;
      float histTimer;
      final float[] histX = new float[HIST];
      final float[] histY = new float[HIST];

      void spawn(float sx, float sy, float svx, float svy, float maxAgeSec, float baseInten, float tint) {
         this.active = true;
         this.captured = false;
         this.x = sx;
         this.y = sy;
         this.vx = svx;
         this.vy = svy;
         this.age = 0.0F;
         this.maxAge = maxAgeSec;
         this.intensity = baseInten;
         this.colorTint = tint;
         this.histTimer = 0.0F;
         for (int i = 0; i < HIST; i++) {
            this.histX[i] = sx;
            this.histY[i] = sy;
         }
      }

      void clear() {
         this.active = false;
         this.captured = false;
         this.intensity = 0.0F;
      }

      void pushHistory(float px, float py) {
         for (int i = HIST - 1; i > 0; i--) {
            this.histX[i] = this.histX[i - 1];
            this.histY[i] = this.histY[i - 1];
         }
         this.histX[0] = px;
         this.histY[0] = py;
      }
   }

   // ─────────────────────── 16 槽物理弯曲流星群（左上斜贯 + 成对伴生流星 + 右上黑洞引力偏折） ───────────────────────

   static void tickMeteors(StellarisStickyTooltipController ctrl, float dt, StellarisStickyTooltipController.PinnedGeometry g, boolean allowSpawn, float gravityBoost, float timeScale) {
      float effScale = Mth.clamp(timeScale, 0.05F, 2.0F);
      float simDt = dt * effScale;
      if (allowSpawn && effScale > 0.22F) {
         // 锁定序幕齐射（7 颗错落流星，其中第 2 颗与第 5 颗精准掠近右上黑洞舱上演引力偏折！）
         if (ctrl.prologueRemaining > 0) {
            ctrl.prologueTimer -= simDt;
            if (ctrl.prologueTimer <= 0.0F) {
               int idx = 7 - ctrl.prologueRemaining;
               ctrl.prologueRemaining--;
               ctrl.prologueTimer = 0.055F + nextRand01(ctrl) * 0.045F;
               spawnMeteor(ctrl, g, idx == 1 || idx == 4, idx == 0 || idx == 1 || idx == 4);
            }
         } else {
            // 常态锁定欣赏期：每 0.24 ~ 0.50s 稳定滑落流星（同屏常驻 4~7 颗，含 26% 成对并行伴生双流星）
            ctrl.ambientMeteorTimer -= simDt;
            if (ctrl.ambientMeteorTimer <= 0.0F) {
               ctrl.ambientMeteorTimer = 0.24F + nextRand01(ctrl) * 0.26F;
               boolean aimNearBh = g.blackHoleEnabled() && nextRand01(ctrl) < 0.34F;
               boolean heroTier = aimNearBh || nextRand01(ctrl) < 0.46F;
               spawnMeteor(ctrl, g, aimNearBh, heroTier);
               if (!aimNearBh && nextRand01(ctrl) < 0.26F) {
                  spawnTwinCompanion(ctrl, g);
               }
            }
         }
      }

      boolean hasBh = g.blackHoleEnabled();
      float bhX = g.podCenterX();
      float bhY = g.podCenterY();
      float bhR = Math.max(20.0F, g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius());
      // 经散射角公式 Δθ≈2GM/(b·v²) 实算校准：擦边距离 ~1.45*bhR 时真实偏折 30°~50° 优雅相对论弧线
      // 真空衰变·坍缩演播期间 gravityBoost 跃升至 3.6×，全池流星向黑洞视界螺旋弯折坠入！
      float effBoost = Math.max(1.0F, gravityBoost);
      float gm = bhR * bhR * 1650.0F * effBoost;
      float softR2 = bhR * bhR * 0.35F;
      float captureR = bhR * 0.96F;
      float pullReach = bhR * (4.6F + (effBoost - 1.0F) * 2.4F);

      for (MeteorSlot m : ctrl.meteors) {
         if (!m.active) {
            continue;
         }
         m.age += simDt;
         if (m.age >= m.maxAge) {
            m.clear();
            continue;
         }

         if (!m.captured) {
            // 两子步欧拉-半隐式积分，确保高曲率黑洞近星点轨道绝对平滑不折角
            float subDt = simDt * 0.5F;
            for (int step = 0; step < 2; step++) {
               if (hasBh) {
                  float dx = bhX - m.x;
                  float dy = bhY - m.y;
                  float r2 = dx * dx + dy * dy;
                  float r = Mth.sqrt(r2);
                  if (r < pullReach && r > 1.0F) {
                     float invDen = 1.0F / ((r2 + softR2) * Mth.sqrt(r2 + softR2));
                     float accel = gm * invDen;
                     m.vx += dx * accel * subDt;
                     m.vy += dy * accel * subDt;
                     // 限制近星点极端弹射速度上限，确保弯折弧线始终从容可读
                     float spdSq = m.vx * m.vx + m.vy * m.vy;
                     if (spdSq > 820.0F * 820.0F) {
                        float scale = 820.0F / Mth.sqrt(spdSq);
                        m.vx *= scale;
                        m.vy *= scale;
                     }
                     // 靠近黑洞潮汐加速增亮并略向星金偏色
                     if (r < bhR * 2.1F) {
                        m.intensity = Math.min(1.55F, m.intensity + simDt * 0.65F);
                        m.colorTint = Math.min(1.0F, m.colorTint + simDt * 0.55F);
                     }
                     if (r <= captureR) {
                        m.captured = true;
                        m.maxAge = Math.min(m.maxAge, m.age + 0.24F);
                        ctrl.podCaptureFlash = 1.0F;
                        pushRipple(ctrl, m.x, m.y, 0.58F);
                        StellarisTooltipShowcaseController.INSTANCE.onMeteorCaptured();
                        break;
                     }
                  }
               }
               m.x += m.vx * subDt;
               m.y += m.vy * subDt;
            }
         }

         // 每 0.032s 推入一个真实弯曲轨迹节点（7 段约 0.224s 修长拖尾，让黑洞引力弯折弧线清晰可读）
         m.histTimer += simDt;
         while (m.histTimer >= 0.032F) {
            m.histTimer -= 0.032F;
            m.pushHistory(m.x, m.y);
         }

         // 飞离屏幕右下远边界自动回收
         if (m.x > g.screenW() + 180.0F || m.y > g.screenH() + 180.0F || m.x < -220.0F || m.y < -220.0F) {
            m.clear();
         }
      }
   }

   static void spawnMeteor(StellarisStickyTooltipController ctrl, StellarisStickyTooltipController.PinnedGeometry g, boolean aimNearBlackHole, boolean heroTier) {
      int slotIdx = ctrl.nextMeteorSlot;
      ctrl.nextMeteorSlot = (ctrl.nextMeteorSlot + 1) % StellarisStickyTooltipController.MAX_METEORS;
      MeteorSlot m = ctrl.meteors[slotIdx];

      float sw = Math.max(320.0F, g.screenW());
      float sh = Math.max(200.0F, g.screenH());
      float sx;
      float sy;
      float vx;
      float vy;

      if (aimNearBlackHole && g.blackHoleEnabled()) {
         // 精心规划自屏幕左上方射出、擦掠黑洞观测舱上方/左侧 1.25~1.75 倍半径的轨道，上演惊艳引力偏折弧线！
         sx = -18.0F + nextRand01(ctrl) * (sw * 0.36F);
         sy = -16.0F + nextRand01(ctrl) * (sh * 0.16F);
         float bhR = Math.max(22.0F, g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius());
         float sideSign = (nextRand01(ctrl) < 0.65F) ? -1.0F : 1.0F;
         float aimX = g.podCenterX() + sideSign * bhR * (0.25F + nextRand01(ctrl) * 0.35F);
         float aimY = g.podCenterY() - bhR * (1.15F + nextRand01(ctrl) * 0.55F);
         float dx = aimX - sx;
         float dy = aimY - sy;
         float len = Math.max(1.0F, Mth.sqrt(dx * dx + dy * dy));
         float speed = 355.0F + nextRand01(ctrl) * 105.0F;
         vx = (dx / len) * speed;
         vy = (dy / len) * speed;
      } else {
         // 标准左上 → 右下对角切伦科夫流星雨（62% 自顶偏左出生，38% 自左偏上出生，斜掠液态玻璃面板背后！）
         if (nextRand01(ctrl) < 0.62F) {
            sx = -20.0F + nextRand01(ctrl) * (sw * 0.68F);
            sy = -18.0F;
         } else {
            sx = -20.0F;
            sy = -10.0F + nextRand01(ctrl) * (sh * 0.54F);
         }
         float angleDeg = 27.0F + nextRand01(ctrl) * 13.0F; // 优雅统一的 27°~40° 对角雨势
         float rad = angleDeg * Mth.DEG_TO_RAD;
         float speed = heroTier ? (360.0F + nextRand01(ctrl) * 145.0F) : (265.0F + nextRand01(ctrl) * 125.0F);
         vx = Mth.cos(rad) * speed;
         vy = Mth.sin(rad) * speed;
      }

      float maxAge = heroTier ? (1.55F + nextRand01(ctrl) * 0.65F) : (1.65F + nextRand01(ctrl) * 0.70F);
      float baseInten = heroTier ? (0.86F + nextRand01(ctrl) * 0.42F) : (0.44F + nextRand01(ctrl) * 0.32F);
      float rTint = nextRand01(ctrl);
      float tint = (rTint < 0.34F) ? 0.12F : (rTint < 0.78F ? 0.50F : 0.92F);
      m.spawn(sx, sy, vx, vy, maxAge, baseInten, tint);
   }

   /** 基于刚生成的主流星，错位 14~32 GUI px 生成一颗并行伴生细流星，营造真实流星雨分叉纵深。 */
   private static void spawnTwinCompanion(StellarisStickyTooltipController ctrl, StellarisStickyTooltipController.PinnedGeometry g) {
      int prevIdx = (ctrl.nextMeteorSlot - 1 + StellarisStickyTooltipController.MAX_METEORS) % StellarisStickyTooltipController.MAX_METEORS;
      MeteorSlot lead = ctrl.meteors[prevIdx];
      if (!lead.active) {
         return;
      }
      int slotIdx = ctrl.nextMeteorSlot;
      ctrl.nextMeteorSlot = (ctrl.nextMeteorSlot + 1) % StellarisStickyTooltipController.MAX_METEORS;
      MeteorSlot twin = ctrl.meteors[slotIdx];

      float spd = Math.max(1.0F, Mth.sqrt(lead.vx * lead.vx + lead.vy * lead.vy));
      float nx = -lead.vy / spd;
      float ny = lead.vx / spd;
      float latOff = ((nextRand01(ctrl) < 0.5F) ? -1.0F : 1.0F) * (14.0F + nextRand01(ctrl) * 18.0F);
      float lagOff = -(18.0F + nextRand01(ctrl) * 24.0F);
      float sx = lead.x + nx * latOff + (lead.vx / spd) * lagOff;
      float sy = lead.y + ny * latOff + (lead.vy / spd) * lagOff;
      float velMul = 0.88F + nextRand01(ctrl) * 0.16F;
      float twinInten = Mth.clamp(lead.intensity * (0.58F + nextRand01(ctrl) * 0.22F), 0.38F, 0.92F);
      float twinTint = Mth.clamp(lead.colorTint + (nextRand01(ctrl) - 0.5F) * 0.35F, 0.08F, 0.96F);
      twin.spawn(sx, sy, lead.vx * velMul, lead.vy * velMul, lead.maxAge * 0.95F, twinInten, twinTint);
   }

   /** Step 8.6 熵增蚀解 0.84s 碎裂彩蛋：自芯片原点向外迸射 5 颗极寒冰白/冰青细流星。 */
   static void spawnCryoShardMeteors(StellarisStickyTooltipController ctrl, float originGuiX, float originGuiY) {
      float[] angles = new float[]{-2.55F, -1.35F, -0.35F, 0.68F, 2.08F};
      for (int i = 0; i < 5; i++) {
         int slotIdx = ctrl.nextMeteorSlot;
         ctrl.nextMeteorSlot = (ctrl.nextMeteorSlot + 1) % StellarisStickyTooltipController.MAX_METEORS;
         float ang = angles[i] + (nextRand01(ctrl) - 0.5F) * 0.28F;
         float spd = 330.0F + nextRand01(ctrl) * 145.0F;
         ctrl.meteors[slotIdx].spawn(
            originGuiX + Mth.cos(ang) * 12.0F,
            originGuiY + Mth.sin(ang) * 12.0F,
            Mth.cos(ang) * spd,
            Mth.sin(ang) * spd,
            1.25F + nextRand01(ctrl) * 0.35F,
            1.20F,
            (i % 2 == 0) ? 0.06F : 0.44F
         );
      }
   }

   /** 伽马霆爆压轴双龙王交叉引爆：自爆心 360° 炸射 14 颗高速星金/切伦科夫火花流星（含 3 颗掠黑洞引力弹弓偏折）。 */
   static void spawnGammaVolleyMeteors(StellarisStickyTooltipController ctrl, StellarisStickyTooltipController.PinnedGeometry g, float originGuiX, float originGuiY) {
      int total = 14;
      float basePhase = nextRand01(ctrl) * Mth.TWO_PI;
      for (int i = 0; i < total; i++) {
         int slotIdx = ctrl.nextMeteorSlot;
         ctrl.nextMeteorSlot = (ctrl.nextMeteorSlot + 1) % StellarisStickyTooltipController.MAX_METEORS;
         boolean grazeBh = g.blackHoleEnabled() && (i == 2 || i == 7 || i == 11);
         float vx;
         float vy;
         float sx;
         float sy;
         if (grazeBh) {
            float bhR = Math.max(22.0F, g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius());
            float side = (i == 7) ? -1.0F : 1.0F;
            float aimX = g.podCenterX() + side * bhR * 0.86F;
            float aimY = g.podCenterY() + ((i == 11) ? bhR * 0.62F : -bhR * 0.58F);
            float dx = aimX - originGuiX;
            float dy = aimY - originGuiY;
            float len = Math.max(1.0F, Mth.sqrt(dx * dx + dy * dy));
            float spd = 520.0F + nextRand01(ctrl) * 140.0F;
            sx = originGuiX + (dx / len) * 10.0F;
            sy = originGuiY + (dy / len) * 10.0F;
            vx = (dx / len) * spd;
            vy = (dy / len) * spd;
         } else {
            float ang = basePhase + (i * Mth.TWO_PI / total) + (nextRand01(ctrl) - 0.5F) * 0.24F;
            float spd = 460.0F + nextRand01(ctrl) * 220.0F;
            sx = originGuiX + Mth.cos(ang) * (8.0F + nextRand01(ctrl) * 10.0F);
            sy = originGuiY + Mth.sin(ang) * (8.0F + nextRand01(ctrl) * 10.0F);
            vx = Mth.cos(ang) * spd;
            vy = Mth.sin(ang) * spd;
         }
         float tint = (i % 3 == 0) ? 0.46F : 0.95F; // 星金为主，夹杂切伦科夫冰青电离星火
         ctrl.meteors[slotIdx].spawn(
            sx, sy, vx, vy,
            1.15F + nextRand01(ctrl) * 0.42F,
            1.35F,
            tint
         );
      }
   }

   /** Step 8.6 伽马霆爆 2.0：单门星穹龙骸炮开火瞬间顺炮轴侧翼迸发的高能星金/冰青伴射流星。 */
   static void spawnGammaBeamSparkMeteors(StellarisStickyTooltipController ctrl, 
      StellarisStickyTooltipController.PinnedGeometry g,
      float cannonGuiX,
      float cannonGuiY,
      float dirGuiX,
      float dirGuiY,
      int count,
      boolean grazeBlackHole
   ) {
      int n = Mth.clamp(count, 1, 6);
      float baseAng = (float)Math.atan2(dirGuiY, dirGuiX);
      float perpX = -dirGuiY;
      float perpY = dirGuiX;
      for (int i = 0; i < n; i++) {
         int slotIdx = ctrl.nextMeteorSlot;
         ctrl.nextMeteorSlot = (ctrl.nextMeteorSlot + 1) % StellarisStickyTooltipController.MAX_METEORS;
         float side = ((i & 1) == 0) ? 1.0F : -1.0F;
         float sx = cannonGuiX + dirGuiX * 16.0F + perpX * side * (10.0F + nextRand01(ctrl) * 14.0F);
         float sy = cannonGuiY + dirGuiY * 16.0F + perpY * side * (10.0F + nextRand01(ctrl) * 14.0F);
         float vx;
         float vy;
         if (grazeBlackHole && i == 0 && g.blackHoleEnabled()) {
            float bhR = Math.max(22.0F, g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius());
            float aimX = g.podCenterX() + side * bhR * 0.88F;
            float aimY = g.podCenterY() - bhR * 0.65F;
            float dx = aimX - sx;
            float dy = aimY - sy;
            float len = Math.max(1.0F, Mth.sqrt(dx * dx + dy * dy));
            float spd = 480.0F + nextRand01(ctrl) * 110.0F;
            vx = (dx / len) * spd;
            vy = (dy / len) * spd;
         } else {
            float spread = side * (0.06F + nextRand01(ctrl) * 0.14F);
            float ang = baseAng + spread;
            float spd = 500.0F + nextRand01(ctrl) * 150.0F;
            vx = Mth.cos(ang) * spd;
            vy = Mth.sin(ang) * spd;
         }
         ctrl.meteors[slotIdx].spawn(
            sx, sy, vx, vy,
            1.10F + nextRand01(ctrl) * 0.30F,
            1.28F,
            (i % 2 == 0) ? 0.94F : 0.48F
         );
      }
   }

   /** Step 8.6 真空衰变·坍缩内吸拍：于黑洞观测舱外围生成 7 颗伴旋陨落流星，在 3.6× 引力下螺旋坠入视界。 */
   static void spawnVacuumInfallMeteors(StellarisStickyTooltipController ctrl, StellarisStickyTooltipController.PinnedGeometry g) {
      float cx = g.blackHoleEnabled() ? g.podCenterX() : (g.mainX() + g.mainW() * 0.5F);
      float cy = g.blackHoleEnabled() ? g.podCenterY() : (g.mainY() + g.mainH() * 0.5F);
      float bhR = Math.max(26.0F, g.dualBodyPod() ? g.podOuterRadius() : 42.0F);
      for (int i = 0; i < 7; i++) {
         int slotIdx = ctrl.nextMeteorSlot;
         ctrl.nextMeteorSlot = (ctrl.nextMeteorSlot + 1) % StellarisStickyTooltipController.MAX_METEORS;
         float ang = i * (Mth.TWO_PI / 7.0F) + nextRand01(ctrl) * 0.38F;
         float dist = bhR * (2.20F + nextRand01(ctrl) * 1.35F);
         float sx = cx + Mth.cos(ang) * dist;
         float sy = cy + Mth.sin(ang) * dist;
         float tangX = -Mth.sin(ang);
         float tangY = Mth.cos(ang);
         float inX = -Mth.cos(ang);
         float inY = -Mth.sin(ang);
         float spd = 210.0F + nextRand01(ctrl) * 80.0F;
         ctrl.meteors[slotIdx].spawn(
            sx, sy,
            (tangX * 0.74F + inX * 0.67F) * spd,
            (tangY * 0.74F + inY * 0.67F) * spd,
            1.45F + nextRand01(ctrl) * 0.35F,
            1.28F,
            (i % 2 == 0) ? 0.50F : 0.92F
         );
      }
   }

   /** Step 8.6 真空衰变·坍缩 0.80s 超新星爆发瞬间：自爆心向全屏 360° 齐射 8 颗高速星白/冰青/星金逃逸流星。 */
   static void spawnVacuumEscapeMeteors(StellarisStickyTooltipController ctrl, StellarisStickyTooltipController.PinnedGeometry g, float originGuiX, float originGuiY) {
      float bhR = Math.max(24.0F, g.dualBodyPod() ? g.podOuterRadius() : 34.0F);
      for (int i = 0; i < 8; i++) {
         int slotIdx = ctrl.nextMeteorSlot;
         ctrl.nextMeteorSlot = (ctrl.nextMeteorSlot + 1) % StellarisStickyTooltipController.MAX_METEORS;
         float ang = i * (Mth.TWO_PI / 8.0F) + (nextRand01(ctrl) - 0.5F) * 0.24F;
         float spd = 430.0F + nextRand01(ctrl) * 165.0F;
         float startR = bhR * 1.08F;
         ctrl.meteors[slotIdx].spawn(
            originGuiX + Mth.cos(ang) * startR,
            originGuiY + Mth.sin(ang) * startR,
            Mth.cos(ang) * spd,
            Mth.sin(ang) * spd,
            1.25F + nextRand01(ctrl) * 0.38F,
            1.36F,
            (i % 3 == 0) ? 0.08F : ((i % 3 == 1) ? 0.50F : 0.92F)
         );
      }
   }

   static int packMeteors(StellarisStickyTooltipController ctrl) {
      int out = 0;
      for (MeteorSlot m : ctrl.meteors) {
         if (!m.active) {
            continue;
         }
         float fadeIn = Mth.clamp(m.age / 0.08F, 0.0F, 1.0F);
         float fadeOut = Mth.clamp((m.maxAge - m.age) / 0.24F, 0.0F, 1.0F);
         float effInten = m.intensity * fadeIn * fadeOut;
         if (effInten <= 0.005F) {
            continue;
         }
         int base = out * 8;
         // [0..3]: headX, headY, tailX, tailY
         // [4..7]: ctrlX, ctrlY, intensity, colorTint
         ctrl.meteorPackedBuf[base] = m.x;
         ctrl.meteorPackedBuf[base + 1] = m.y;
         ctrl.meteorPackedBuf[base + 2] = m.histX[MeteorSlot.HIST - 1];
         ctrl.meteorPackedBuf[base + 3] = m.histY[MeteorSlot.HIST - 1];
         ctrl.meteorPackedBuf[base + 4] = m.histX[MeteorSlot.HIST / 2];
         ctrl.meteorPackedBuf[base + 5] = m.histY[MeteorSlot.HIST / 2];
         ctrl.meteorPackedBuf[base + 6] = effInten;
         ctrl.meteorPackedBuf[base + 7] = m.colorTint;
         out++;
      }
      return out;
   }

   static void clearMeteors(StellarisStickyTooltipController ctrl) {
      for (MeteorSlot m : ctrl.meteors) {
         m.clear();
      }
      for (int i = 0; i < ctrl.meteorPackedBuf.length; i++) {
         ctrl.meteorPackedBuf[i] = 0.0F;
      }
   }

   private static float nextRand01(StellarisStickyTooltipController ctrl) {
      int x = ctrl.meteorRngState;
      x ^= x << 13;
      x ^= x >>> 17;
      x ^= x << 5;
      ctrl.meteorRngState = x;
      return (x & 0x7FFFFFFF) / (float)0x7FFFFFFF;
   }

   static void updateGlassDragRotation(StellarisStickyTooltipController ctrl, StellarisStickyTooltipController.PinnedGeometry g, float mouseX, float mouseY) {
      long nowNs = System.nanoTime();
      float dragDt = ctrl.lastDragStepNs == 0L
         ? 0.016F
         : Mth.clamp((float)((nowNs - ctrl.lastDragStepNs) * 1.0e-9), 0.004F, 0.08F);
      ctrl.lastDragStepNs = nowNs;

      float cx = g.mainX() + g.mainW() * 0.5F;
      float cy = g.mainY() + g.mainH() * 0.5F;
      float rx0 = ctrl.lastDragMouseX - cx;
      float ry0 = ctrl.lastDragMouseY - cy;
      float rx1 = mouseX - cx;
      float ry1 = mouseY - cy;
      ctrl.lastDragMouseX = mouseX;
      ctrl.lastDragMouseY = mouseY;

      float r0 = Mth.sqrt(rx0 * rx0 + ry0 * ry0);
      float r1 = Mth.sqrt(rx1 * rx1 + ry1 * ry1);
      float effDelta = 0.0F;
      if (r0 > 1.0e-3F && r1 > 1.0e-3F) {
         // GUI 坐标系(+X右,+Y下)中 cross = rx0*ry1 - ry0*rx1 > 0 严格对应屏幕顺时针旋转角
         float cross = rx0 * ry1 - ry0 * rx1;
         float dot = rx0 * rx1 + ry0 * ry1;
         float deltaCwRad = (float)Math.atan2(cross, dot);
         // 面板中心奇异点平滑抑制（r<=6px 归零，r>=20px 全量响应）
         float radialWeight = Mth.clamp((Math.min(r0, r1) - 6.0F) / 14.0F, 0.0F, 1.0F);
         float freezeScale = 1.0F - Mth.clamp(
            StellarisTooltipShowcaseController.INSTANCE.snapshotState().hexFreezeFactor(),
            0.0F,
            0.96F
         );
         effDelta = deltaCwRad * radialWeight * freezeScale;
      }

      if (Math.abs(effDelta) > 1.0e-5F) {
         // st_tooltip_armillary 主环为 ang - spinOffset（递减=顺时针）；st_liquid_glass 为 R(+starRotRad)（递增=顺时针）
         ctrl.armSpinOffsetRad = wrapSpinAngle(ctrl.armSpinOffsetRad - effDelta);
         ctrl.starRotRad = wrapSpinAngle(ctrl.starRotRad + effDelta * 0.72F);
      }

      float instCwVel = Mth.clamp(effDelta / dragDt, -9.5F, 9.5F);
      float velSmooth = 1.0F - (float)Math.exp(-dragDt * 18.0);
      ctrl.armSpinVel += (-instCwVel - ctrl.armSpinVel) * velSmooth;
      ctrl.starAngularImpulse += (instCwVel * 0.72F - ctrl.starAngularImpulse) * velSmooth;
   }

   private static float wrapSpinAngle(float rad) {
      float limit = Mth.TWO_PI * 64.0F;
      if (rad > limit) {
         return rad - limit;
      }
      if (rad < -limit) {
         return rad + limit;
      }
      return rad;
   }

   static void advanceStarRotation(StellarisStickyTooltipController ctrl, float dt, float baseOmega, float freezeFactor) {
      if (dt <= 0.0F) {
         return;
      }
      float speedScale = 1.0F - Mth.clamp(freezeFactor, 0.0F, 0.96F);
      if (ctrl.draggingGlass) {
         ctrl.starRotRad = wrapSpinAngle(ctrl.starRotRad + baseOmega * speedScale * dt);
         return;
      }
      ctrl.starRotRad = wrapSpinAngle(ctrl.starRotRad + (baseOmega + ctrl.starAngularImpulse) * speedScale * dt);
      if (Math.abs(ctrl.starAngularImpulse) > 0.001F) {
         ctrl.starAngularImpulse *= (float)Math.exp(-dt * 2.8);
         if (Math.abs(ctrl.starAngularImpulse) < 0.002F) {
            ctrl.starAngularImpulse = 0.0F;
         }
      }
   }

   static void advanceArmillarySpin(StellarisStickyTooltipController ctrl, float dt, float freezeFactor) {
      if (dt <= 0.0F || ctrl.draggingGlass) {
         return;
      }
      float speedScale = 1.0F - Mth.clamp(freezeFactor, 0.0F, 0.96F);
      ctrl.armSpinOffsetRad = wrapSpinAngle(ctrl.armSpinOffsetRad + ctrl.armSpinVel * speedScale * dt);
      if (Math.abs(ctrl.armSpinVel) > 0.001F) {
         ctrl.armSpinVel *= (float)Math.exp(-dt * 2.6);
         if (Math.abs(ctrl.armSpinVel) < 0.002F) {
            ctrl.armSpinVel = 0.0F;
         }
      }
   }

   static void advanceRippleAges(StellarisStickyTooltipController ctrl, float dt) {
      if (dt <= 0.0F) {
         return;
      }
      for (int i = 0; i < StellarisStickyTooltipController.MAX_RIPPLES; i++) {
         int base = i * 4;
         if (ctrl.rippleBuf[base + 3] > 0.005F) {
            float nextAge = ctrl.rippleBuf[base + 2] + dt;
            if (nextAge > StellarisStickyTooltipController.MAX_RIPPLE_AGE_SEC) {
               ctrl.rippleBuf[base + 3] = 0.0F;
               ctrl.rippleBuf[base + 2] = 0.0F;
            } else {
               ctrl.rippleBuf[base + 2] = nextAge;
            }
         }
      }
   }

   static void emitWakeRippleIfMoved(StellarisStickyTooltipController ctrl, float mouseX, float mouseY) {
      if (Float.isNaN(ctrl.lastWakeMouseX) || Float.isNaN(ctrl.lastWakeMouseY)) {
         ctrl.lastWakeMouseX = mouseX;
         ctrl.lastWakeMouseY = mouseY;
         return;
      }
      float dx = mouseX - ctrl.lastWakeMouseX;
      float dy = mouseY - ctrl.lastWakeMouseY;
      float dist = Mth.sqrt(dx * dx + dy * dy);
      if (dist >= StellarisStickyTooltipController.WAKE_STEP_GUI_PX) {
         float strength = Mth.clamp(0.28F + (dist - StellarisStickyTooltipController.WAKE_STEP_GUI_PX) * 0.006F, 0.28F, 0.48F);
         pushRipple(ctrl, mouseX, mouseY, strength);
         ctrl.lastWakeMouseX = mouseX;
         ctrl.lastWakeMouseY = mouseY;
      }
   }

   static void pushRipple(StellarisStickyTooltipController ctrl, float guiX, float guiY, float strength) {
      int slot = ctrl.nextRippleSlot;
      ctrl.nextRippleSlot = (ctrl.nextRippleSlot + 1) % StellarisStickyTooltipController.MAX_RIPPLES;
      int base = slot * 4;
      ctrl.rippleBuf[base] = guiX;
      ctrl.rippleBuf[base + 1] = guiY;
      ctrl.rippleBuf[base + 2] = 0.0F;
      ctrl.rippleBuf[base + 3] = Mth.clamp(strength, 0.05F, 1.0F);
   }

   static void clearRipples(StellarisStickyTooltipController ctrl) {
      for (int i = 0; i < ctrl.rippleBuf.length; i++) {
         ctrl.rippleBuf[i] = 0.0F;
      }
      ctrl.nextRippleSlot = 0;
      ctrl.lastWakeMouseX = Float.NaN;
      ctrl.lastWakeMouseY = Float.NaN;
   }

   static boolean isInsideSourceZone(StellarisStickyTooltipController ctrl, float mx, float my) {
      return Math.abs(mx - ctrl.sourceAnchorX) <= StellarisStickyTooltipController.SOURCE_HALF_EXTENT
         && Math.abs(my - ctrl.sourceAnchorY) <= StellarisStickyTooltipController.SOURCE_HALF_EXTENT;
   }

   static boolean isInsideGlassBody(StellarisStickyTooltipController ctrl, StellarisStickyTooltipController.PinnedGeometry g, float mx, float my, float pad) {
      if (mx >= g.mainX() - pad && mx <= g.mainX() + g.mainW() + pad
         && my >= g.mainY() - pad && my <= g.mainY() + g.mainH() + pad) {
         return true;
      }
      // Step 8.5：锁定态将下方（或贴底时上方）悬浮微玻璃读数条纳入保持区，阅读底栏绝不误解锁
      if (ctrl.isPinned()) {
         int barY = StellarisStickyTooltipController.computeReadoutBarY(g);
         if (mx >= g.mainX() - pad && mx <= g.mainX() + g.mainW() + pad
            && my >= Math.min(g.mainY() + g.mainH(), barY) - 2.0F
            && my <= Math.max(g.mainY(), barY + StellarisStickyTooltipController.READOUT_BAR_HEIGHT) + pad) {
            return true;
         }
      }
      if (g.dualBodyPod() && g.podOuterRadius() > 1.0F) {
         float dx = mx - g.podCenterX();
         float dy = my - g.podCenterY();
         float r = g.podOuterRadius() + pad;
         if (dx * dx + dy * dy <= r * r) {
            return true;
         }
         float neckMinX = g.podOnRight() ? (g.mainX() + g.mainW() - 6.0F) : (g.podCenterX() - 4.0F);
         float neckMaxX = g.podOnRight() ? (g.podCenterX() + 4.0F) : (g.mainX() + 6.0F);
         float neckMinY = g.podCenterY() - g.podOuterRadius() * 0.72F - pad;
         float neckMaxY = g.podCenterY() + g.podOuterRadius() * 0.72F + pad;
         if (mx >= neckMinX && mx <= neckMaxX && my >= neckMinY && my <= neckMaxY) {
            return true;
         }
      }
      return false;
   }

   static boolean isInsideBlackHolePod(StellarisStickyTooltipController ctrl, StellarisStickyTooltipController.PinnedGeometry g, float mx, float my) {
      float radius = g.dualBodyPod() ? g.podOuterRadius() : (g.podInnerRadius() + 4.5F);
      if (radius <= 2.0F) {
         return false;
      }
      float dx = mx - g.podCenterX();
      float dy = my - g.podCenterY();
      return dx * dx + dy * dy <= radius * radius;
   }

   static boolean isInsideCorridor(StellarisStickyTooltipController ctrl, StellarisStickyTooltipController.PinnedGeometry g, float mx, float my) {
      float ax = ctrl.sourceAnchorX;
      float ay = ctrl.sourceAnchorY;
      float edgeX;
      float apexX;
      if (ax < g.mainX()) {
         edgeX = g.mainX() + 2.0F;
         apexX = ax - 14.0F;
      } else if (ax > g.mainX() + g.mainW()) {
         edgeX = g.mainX() + g.mainW() - 2.0F;
         apexX = ax + 14.0F;
      } else {
         float minY = Math.min(ay - 12.0F, g.mainY() - 8.0F);
         float maxY = Math.max(ay + 12.0F, g.mainY() + g.mainH() + 8.0F);
         return mx >= g.mainX() - 12.0F && mx <= g.mainX() + g.mainW() + 12.0F && my >= minY && my <= maxY;
      }

      float topY = g.mainY() - 12.0F;
      float botY = g.mainY() + g.mainH() + 12.0F;
      return pointInTriangle(mx, my, apexX, ay, edgeX, topY, edgeX, botY);
   }

   private static boolean pointInTriangle(
      float px, float py,
      float ax, float ay,
      float bx, float by,
      float cx, float cy
   ) {
      float d1 = sign2D(px, py, ax, ay, bx, by);
      float d2 = sign2D(px, py, bx, by, cx, cy);
      float d3 = sign2D(px, py, cx, cy, ax, ay);
      boolean hasNeg = (d1 < 0.0F) || (d2 < 0.0F) || (d3 < 0.0F);
      boolean hasPos = (d1 > 0.0F) || (d2 > 0.0F) || (d3 > 0.0F);
      return !(hasNeg && hasPos);
   }

   private static float sign2D(float px, float py, float x1, float y1, float x2, float y2) {
      return (px - x2) * (y1 - y2) - (x1 - x2) * (py - y2);
   }
}
