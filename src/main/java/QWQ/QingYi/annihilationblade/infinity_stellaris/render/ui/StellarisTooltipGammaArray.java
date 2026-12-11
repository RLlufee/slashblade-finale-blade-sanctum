package QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui;

import java.util.Locale;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中观测终端「伽马霆爆」8 槽星穹龙骸轨道炮阵列模拟器与安全避让打包器（Step 9.2 自 {@link StellarisTooltipShowcaseController} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisTooltipGammaArray {
   private StellarisTooltipGammaArray() {
   }

   /** 伽马霆爆 2.0 预分配 0-GC 星穹龙骸轨道炮槽位（驱动滑入急停、追鼠锁敌、张颚蓄力、脉动爆射与后坐力弹飞）。 */
   static final class GammaCannonSlot {
      boolean active;
      int tier; // 0 = 追猎/环阵星穹龙骸炮, 1 = 压轴双子星穹龙王重炮
      boolean trackMouse;
      boolean locked;
      boolean fired;
      float age;
      float enterDur;
      float fireTime;
      float lockLeadSec;
      float beamDur;
      float totalLife;
      float startX;
      float startY;
      float anchorX;
      float anchorY;
      float posX;
      float posY;
      float targetX;
      float targetY;
      float angleGuiRad;
      float baseScale;
      float seed;
      float recoilVel0;
      float recoilAccel;
      float targetBiasX;
      float targetBiasY;

      void clear() {
         this.active = false;
         this.locked = false;
         this.fired = false;
         this.age = 0.0F;
      }

      void spawn(
         int tier,
         boolean trackMouse,
         float startX,
         float startY,
         float anchorX,
         float anchorY,
         float initTargetX,
         float initTargetY,
         float targetBiasX,
         float targetBiasY,
         float enterDur,
         float fireTime,
         float lockLeadSec,
         float beamDur,
         float totalLife,
         float baseScale,
         float seed,
         float recoilVel0,
         float recoilAccel
      ) {
         this.active = true;
         this.tier = tier;
         this.trackMouse = trackMouse;
         this.locked = false;
         this.fired = false;
         this.age = 0.0F;
         this.enterDur = enterDur;
         this.fireTime = fireTime;
         this.lockLeadSec = lockLeadSec;
         this.beamDur = beamDur;
         this.totalLife = totalLife;
         this.startX = startX;
         this.startY = startY;
         this.anchorX = anchorX;
         this.anchorY = anchorY;
         this.posX = startX;
         this.posY = startY;
         this.targetX = initTargetX + targetBiasX;
         this.targetY = initTargetY + targetBiasY;
         this.targetBiasX = targetBiasX;
         this.targetBiasY = targetBiasY;
         this.baseScale = baseScale;
         this.seed = seed;
         this.recoilVel0 = recoilVel0;
         this.recoilAccel = recoilAccel;
         // 入场初始朝向略偏，滑入过程顺势旋停锁敌更具动感
         float aim = (float)Math.atan2(this.targetY - anchorY, this.targetX - anchorX);
         this.angleGuiRad = aim + ((seed > 0.5F) ? 0.55F : -0.55F);
      }
   }

   static void clearGammaArray(StellarisTooltipShowcaseController ctrl) {
      for (int i = 0; i < StellarisTooltipShowcaseController.MAX_GAMMA_CANNONS; i++) {
         ctrl.gammaCannons[i].clear();
      }
      for (int i = 0; i < ctrl.gammaCannonBuf.length; i++) {
         ctrl.gammaCannonBuf[i] = 0.0F;
      }
      ctrl.gammaWaveMask = 0;
      ctrl.gammaImpactAgeSec = -1.0F;
      ctrl.gammaImpactStrength = 0.0F;
      ctrl.gammaCursorHitFlash = 0.0F;
      ctrl.gammaCursorSparkCooldown = 0.0F;
      ctrl.gammaKickShakeX = 0.0F;
      ctrl.gammaKickShakeY = 0.0F;
      ctrl.gammaKickShakeAge = 1.0F;
      ctrl.gammaKickShakeAmp = 0.0F;
      ctrl.gammaOverlayPulse = 0.0F;
      ctrl.gammaOverdriveFired = false;
      ctrl.gammaUserMovedMouse = false;
   }

   static void tickGammaArray(StellarisTooltipShowcaseController ctrl, float dt, @Nullable StellarisStickyTooltipController.PinnedGeometry geom, StellarisTooltipShowcaseController.StageCallback cb) {
      float t = ctrl.lawAgeSec;
      if (ctrl.gammaImpactAgeSec >= 0.0F) {
         ctrl.gammaImpactAgeSec += dt;
      }
      if (ctrl.gammaCursorHitFlash > 0.001F) {
         ctrl.gammaCursorHitFlash *= (float)Math.exp(-dt * 7.2F);
         if (ctrl.gammaCursorHitFlash < 0.002F) {
            ctrl.gammaCursorHitFlash = 0.0F;
         }
      }
      if (ctrl.gammaCursorSparkCooldown > 0.0F) {
         ctrl.gammaCursorSparkCooldown = Math.max(0.0F, ctrl.gammaCursorSparkCooldown - dt);
      }
      if (ctrl.gammaKickShakeAge < 0.25F) {
         ctrl.gammaKickShakeAge += dt;
      }
      if (ctrl.gammaOverlayPulse > 0.001F) {
         ctrl.gammaOverlayPulse *= (float)Math.exp(-dt * 9.5F);
         if (ctrl.gammaOverlayPulse < 0.002F) {
            ctrl.gammaOverlayPulse = 0.0F;
         }
      }

      // 确定本帧实时追踪目标（支持玩家真实光标实时引导，以及无人值守调试态的平滑 8 字巡游光标）
      float sw = geom != null ? Math.max(320.0F, geom.screenW()) : 640.0F;
      float sh = geom != null ? Math.max(200.0F, geom.screenH()) : 360.0F;
      float panelCx = geom != null ? (geom.mainX() + geom.mainW() * 0.5F) : (sw * 0.5F);
      float panelCy = geom != null ? (geom.mainY() + geom.mainH() * 0.5F) : (sh * 0.5F);
      float aimCursorX = Float.isNaN(ctrl.gammaLiveMouseX) ? ctrl.lawOriginGuiX : ctrl.gammaLiveMouseX;
      float aimCursorY = Float.isNaN(ctrl.gammaLiveMouseY) ? ctrl.lawOriginGuiY : ctrl.gammaLiveMouseY;
      if (ctrl.gammaDebugSyntheticCursor && !ctrl.gammaUserMovedMouse && geom != null) {
         // 调试循环模式：构造自然优雅的 8 字巡游虚光标，直观演示追鼠旋转与交错集火
         float phase = t * 2.15F + ctrl.lawSeed * Mth.TWO_PI;
         aimCursorX = panelCx + Mth.sin(phase) * Math.min(geom.mainW() * 0.58F, sw * 0.26F);
         aimCursorY = panelCy + Mth.sin(phase * 2.0F) * Math.min(geom.mainH() * 0.36F, sh * 0.20F);
      }

      // ── 分拍精准生成各幕星穹龙骸炮（使用位掩码确保每门严格只生成一次） ──
      // 第一幕：4 门追鼠星穹龙骸炮（Slots 0..3，按本场洗牌后的随机外域方位依次突袭）
      float[] wave1Times = new float[]{0.00F, 0.27F, 0.54F, 0.81F};
      for (int i = 0; i < 4; i++) {
         int bit = 1 << i;
         if ((ctrl.gammaWaveMask & bit) == 0 && t >= wave1Times[i]) {
            ctrl.gammaWaveMask |= bit;
            float biasScale = ctrl.gammaUserMovedMouse ? 0.0F : 1.0F;
            float angB = ctrl.gammaWave1Angles[i] + 1.15F;
            float bx = Mth.cos(angB) * 24.0F * biasScale;
            float by = Mth.sin(angB) * 18.0F * biasScale;
            spawnGammaCannonSlot(ctrl, 
               i, 0, true, i, geom,
               aimCursorX, aimCursorY,
               bx, by,
               0.16F, 0.34F, 0.09F, 0.36F, 1.00F,
               0.94F, fract01(ctrl.lawSeed + i * 0.237F + ctrl.gammaWave1Angles[i] * 0.11F),
               62.0F, 520.0F
            );
         }
      }

      // 第二幕前段：4 门环阵星穹卫炮（Slots 4..7，随机整体偏转角 + 随机顺/逆时针多米诺连射，2.03s 前干脆净场！）
      float[] wave2Times = new float[]{1.22F, 1.29F, 1.36F, 1.43F};
      for (int i = 0; i < 4; i++) {
         int bit = 1 << (4 + i);
         if ((ctrl.gammaWaveMask & bit) == 0 && t >= wave2Times[i]) {
            ctrl.gammaWaveMask |= bit;
            float ringTargetX = Mth.lerp(0.55F, panelCx, aimCursorX);
            float ringTargetY = Mth.lerp(0.55F, panelCy, aimCursorY);
            float ringAng = resolveRingCannonAngle(ctrl, i);
            // 沿环阵切线方向给微小交错偏置，形成凌厉斜交星阵而非挤死中心
            float tangX = -Mth.sin(ringAng) * 28.0F * ctrl.gammaRingDir;
            float tangY = Mth.cos(ringAng) * 22.0F * ctrl.gammaRingDir;
            spawnGammaCannonSlot(ctrl, 
               4 + i, 0, false, 4 + i, geom,
               ringTargetX, ringTargetY,
               tangX, tangY,
               0.13F, 0.29F, 0.08F, 0.28F, 0.60F,
               0.84F, fract01(ctrl.lawSeed + 0.41F + i * 0.193F),
               62.0F, 560.0F
            );
         }
      }

      // 第二幕压轴：双子巨兽级「星穹龙王重炮」（1.72× 巨幅压迫，绝不裁边，t=1.66s 同步降临 → 1.98~2.14s 0.16s 凝时抽光停拍 →
      // 2.14~2.50s 原地硬抗高频狂轰 + 2.38s 二次过载暴涨 → 2.50s 恐怖反冲高速掀飞 + 2.92s 白热抽丝断灭）
      if ((ctrl.gammaWaveMask & (1 << 8)) == 0 && t >= 1.66F) {
         ctrl.gammaWaveMask |= (1 << 8);
         float fTargetX = Mth.clamp(aimCursorX, sw * 0.28F, sw * 0.70F);
         float fTargetY = Mth.clamp(aimCursorY, sh * 0.30F, sh * 0.70F);
         // 龙王一号重炮
         spawnGammaCannonSlot(ctrl, 
            0, 1, true, 8, geom,
            fTargetX, fTargetY, 0.0F, 0.0F,
            0.22F, 0.48F, 0.16F, 0.78F, 1.44F,
            1.72F, fract01(ctrl.lawSeed + 0.17F),
            135.0F, 980.0F
         );
         // 龙王二号重炮
         spawnGammaCannonSlot(ctrl, 
            1, 1, true, 9, geom,
            fTargetX, fTargetY, 0.0F, 0.0F,
            0.22F, 0.48F, 0.16F, 0.78F, 1.44F,
            1.72F, fract01(ctrl.lawSeed + 0.73F),
            135.0F, 980.0F
         );
         if (geom != null) {
            cb.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.62F);
         }
         cb.addArmillaryImpulse(-2.10F);
      }

      // ── 逐槽物理积分：滑入急停 → 追鼠旋转 → 临射瞬锁 → 张颚回缩 → 爆射后坐弹飞 → 光标受击判定 ──
      boolean finaleFiredNow = false;
      for (int i = 0; i < StellarisTooltipShowcaseController.MAX_GAMMA_CANNONS; i++) {
         GammaCannonSlot c = ctrl.gammaCannons[i];
         if (!c.active) {
            continue;
         }
         c.age += dt;
         if (c.age >= c.totalLife) {
            c.clear();
            continue;
         }

         float lockTime = Math.max(0.05F, c.fireTime - c.lockLeadSec);
         if (!c.locked) {
            if (c.trackMouse) {
               float tx = (c.tier == 1)
                  ? Mth.clamp(aimCursorX, sw * 0.24F, sw * 0.76F)
                  : aimCursorX;
               float ty = (c.tier == 1)
                  ? Mth.clamp(aimCursorY, sh * 0.26F, sh * 0.74F)
                  : aimCursorY;
               c.targetX = tx + c.targetBiasX;
               c.targetY = ty + c.targetBiasY;
            }
            float dx = c.targetX - c.anchorX;
            float dy = c.targetY - c.anchorY;
            // 防光标贴脸奇异点抖动：目标太近时沿原方向顺延
            float distSq = dx * dx + dy * dy;
            if (distSq > 36.0F * 36.0F) {
               float desiredAng = (float)Math.atan2(dy, dx);
               float dAng = wrapAngleRad(desiredAng - c.angleGuiRad);
               float turnRate = (c.age < c.enterDur) ? 20.0F : 16.5F;
               c.angleGuiRad = wrapAngleRad(c.angleGuiRad + dAng * (1.0F - (float)Math.exp(-dt * turnRate)));
            }
            if (c.age >= lockTime) {
               c.locked = true;
               // 临射瞬锁：把最后追踪的精确朝向锁死，留给玩家 0.09~0.10s 反应挪走光标的黄金躲避窗！
               if (distSq > 36.0F * 36.0F) {
                  c.angleGuiRad = (float)Math.atan2(dy, dx);
               }
               if (c.tier == 1) {
                  ctrl.gammaFocusGuiX = c.targetX;
                  ctrl.gammaFocusGuiY = c.targetY;
               }
            }
         }

         float dirX = Mth.cos(c.angleGuiRad);
         float dirY = Mth.sin(c.angleGuiRad);

         // 位置动力学：切线弧滑入过冲 → 蓄力逆轴回缩（龙王含高压锁定微颤） →
         // 小炮直接二次加速后坐弹飞；终极龙王改为「首震猛挫 → 0.36s 原地硬抗狂轰剧震 → 过载后恐怖反冲掀飞」！
         float perpX = -dirY;
         float perpY = dirX;
         if (c.age < c.enterDur) {
            float u = Mth.clamp(c.age / Math.max(c.enterDur, 0.01F), 0.0F, 1.0F);
            float ease = easeOutBack(u);
            float arcSin = Mth.sin(u * Mth.PI) * (1.0F - u);
            float sideX = -(c.anchorY - c.startY) * 0.14F * ((c.seed > 0.5F) ? 1.0F : -1.0F);
            float sideY = (c.anchorX - c.startX) * 0.14F * ((c.seed > 0.5F) ? 1.0F : -1.0F);
            c.posX = Mth.lerp(ease, c.startX, c.anchorX) + sideX * arcSin;
            c.posY = Mth.lerp(ease, c.startY, c.anchorY) + sideY * arcSin;
         } else if (c.age < c.fireTime) {
            float cu = Mth.clamp((c.age - c.enterDur) / Math.max(c.fireTime - c.enterDur, 0.01F), 0.0F, 1.0F);
            float pullBack = (c.tier == 1 ? 11.5F : 7.5F) * StellarisTooltipReadoutResolver.smoothstep(0.0F, 1.0F, cu);
            float lockTremor = (c.tier == 1 && c.locked)
               ? (1.15F * Mth.sin(c.age * 110.0F + c.seed * 19.0F) * StellarisTooltipReadoutResolver.smoothstep(c.fireTime - c.lockLeadSec, c.fireTime, c.age))
               : 0.0F;
            c.posX = c.anchorX - dirX * pullBack + perpX * lockTremor;
            c.posY = c.anchorY - dirY * pullBack + perpY * lockTremor;
         } else {
            float ft = c.age - c.fireTime;
            if (c.tier == 1) {
               // 终极龙王两段式狂轰动力学：前 0.048s 猛挫 16px → 0.048~0.36s 硬抗高频颤抖原地倾泻 → 0.36s 后爆发掀飞！
               float kickSnap = 16.0F * StellarisTooltipReadoutResolver.smoothstep(0.0F, 0.048F, ft);
               float braceCreep = 7.0F * StellarisTooltipReadoutResolver.smoothstep(0.048F, 0.36F, ft);
               float launchT = Math.max(0.0F, ft - 0.36F);
               float launchDist = c.recoilVel0 * launchT + 0.5F * c.recoilAccel * launchT * launchT;
               float recoilDist = 11.5F + kickSnap + braceCreep + launchDist;

               float jitterEnv = StellarisTooltipReadoutResolver.smoothstep(0.0F, 0.022F, ft) * (1.0F - StellarisTooltipReadoutResolver.smoothstep(0.32F, 0.44F, ft));
               float jPerp = (Mth.sin(ft * 96.0F + c.seed * 23.0F) * 0.65F + Mth.cos(ft * 157.0F - c.seed * 11.0F) * 0.35F) * 3.1F * jitterEnv;
               float jAxial = Mth.sin(ft * 124.0F + c.seed * 7.0F) * 2.1F * jitterEnv;

               float px = c.anchorX - dirX * (recoilDist + jAxial) + perpX * jPerp;
               float py = c.anchorY - dirY * (recoilDist + jAxial) + perpY * jPerp;
               if (ft < 0.36F) {
                  // 原地硬抗狂轰期严格保持在安全框内，确保 1.72× 双巨兽龙首与三重星穹法环 100% 完整入镜！
                  px = Mth.clamp(px, 70.0F, sw - 70.0F);
                  py = Mth.clamp(py, 58.0F, sh - 58.0F);
               }
               c.posX = px;
               c.posY = py;
            } else {
               float recoilDist = 7.5F + c.recoilVel0 * ft + 0.5F * c.recoilAccel * ft * ft;
               c.posX = c.anchorX - dirX * recoilDist;
               c.posY = c.anchorY - dirY * recoilDist;
            }
         }

         // 开火瞬间一次性触发多 Pass 力学与流星联动
         if (!c.fired && c.age >= c.fireTime) {
            c.fired = true;
            ctrl.gammaFocusGuiX = c.targetX;
            ctrl.gammaFocusGuiY = c.targetY;
            ctrl.gammaImpactAgeSec = 0.0F;
            ctrl.gammaImpactStrength = (c.tier == 1) ? 1.0F : 0.62F;
            ctrl.lawOriginGuiX = c.targetX;
            ctrl.lawOriginGuiY = c.targetY;
            ctrl.lawDirX = dirX;
            ctrl.lawDirY = -dirY; // GUI Y-down → GL Y-up

            cb.pushRipple(c.targetX, c.targetY, c.tier == 1 ? 1.0F : 0.72F);
            if (c.tier == 1) {
               finaleFiredNow = true;
               cb.spawnGammaBeamSparks(c.posX, c.posY, dirX, dirY, 3, true);
            } else {
               triggerGammaKickShake(ctrl, -dirX, -dirY, 1.35F);
               cb.addStarImpulse(0.75F);
               cb.addArmillaryImpulse(1.25F);
               cb.triggerPinFlash(0.45F);
               cb.spawnGammaBeamSparks(c.posX, c.posY, dirX, dirY, 2, false);
               ctrl.gammaOverlayPulse = Math.max(ctrl.gammaOverlayPulse, 0.58F);
            }
         }

         // 光束活跃期间：检测是否扫中玩家当前鼠标光标（纯视觉切伦科夫-星金护盾偏转彩蛋！）
         if (c.fired && !Float.isNaN(ctrl.gammaLiveMouseX)) {
            float bt = c.age - c.fireTime;
            if (bt >= 0.015F && bt <= c.beamDur * 0.85F) {
               float relMx = ctrl.gammaLiveMouseX - c.posX;
               float relMy = ctrl.gammaLiveMouseY - c.posY;
               float along = relMx * dirX + relMy * dirY;
               float across = Math.abs(-relMx * dirY + relMy * dirX);
               float hitHalfW = (c.tier == 1 ? 17.5F : 11.5F) * c.baseScale;
               if (along > 14.0F * c.baseScale && across <= hitHalfW) {
                  ctrl.gammaCursorHitFlash = 1.0F;
                  if (ctrl.gammaCursorSparkCooldown <= 0.0F) {
                     ctrl.gammaCursorSparkCooldown = 0.18F;
                     cb.pushRipple(ctrl.gammaLiveMouseX, ctrl.gammaLiveMouseY, 0.44F);
                  }
               }
            }
         }
      }

      // 双龙王同步开火的聚合重击反馈（两炮同一帧触发，合并避免震动和爆发重复叠加）
      if (finaleFiredNow) {
         triggerGammaKickShake(ctrl, 0.0F, 1.0F, 2.65F);
         cb.addStarImpulse(3.20F);
         cb.addArmillaryImpulse(4.85F);
         cb.triggerPinFlash(1.0F);
         cb.spawnGammaVolley(ctrl.gammaFocusGuiX, ctrl.gammaFocusGuiY);
         if (geom != null && geom.blackHoleEnabled()) {
            cb.pushRipple(geom.podCenterX(), geom.podCenterY(), 0.98F);
         }
         ctrl.gammaOverlayPulse = 1.0F;
      }

      // 二次过载临界暴涨（点火后 +0.24s，t ≈ 2.38s）：交叉奇点二次跃迁冲击波 + 面板二次顿挫 + 黑洞共鸣！
      if (!ctrl.gammaOverdriveFired && ctrl.gammaImpactAgeSec >= 0.24F && ctrl.gammaImpactStrength > 0.85F) {
         ctrl.gammaOverdriveFired = true;
         triggerGammaKickShake(ctrl, 0.60F, -0.80F, 1.95F);
         cb.addStarImpulse(2.05F);
         cb.addArmillaryImpulse(2.90F);
         cb.triggerPinFlash(0.90F);
         cb.pushRipple(ctrl.gammaFocusGuiX, ctrl.gammaFocusGuiY, 0.96F);
         if (geom != null && geom.blackHoleEnabled()) {
            cb.pushRipple(geom.podCenterX(), geom.podCenterY(), 0.78F);
         }
         for (int i = 0; i < 2; i++) {
            GammaCannonSlot sc = ctrl.gammaCannons[i];
            if (sc.active && sc.tier == 1) {
               cb.spawnGammaBeamSparks(sc.posX, sc.posY, Mth.cos(sc.angleGuiRad), Mth.sin(sc.angleGuiRad), 2, i == 0);
            }
         }
         ctrl.gammaOverlayPulse = 1.0F;
      }
   }

   private static void triggerGammaKickShake(StellarisTooltipShowcaseController ctrl, float dirX, float dirY, float amp) {
      float len = Mth.sqrt(dirX * dirX + dirY * dirY);
      if (len > 0.01F) {
         ctrl.gammaKickShakeX = dirX / len;
         ctrl.gammaKickShakeY = dirY / len;
      } else {
         ctrl.gammaKickShakeX = 0.7071F;
         ctrl.gammaKickShakeY = 0.7071F;
      }
      ctrl.gammaKickShakeAmp = amp;
      ctrl.gammaKickShakeAge = 0.0F;
   }

   /**

   /** 为本场伽马霆爆一次性随机编排追猎 4 炮极角（含洗牌）、环阵旋转与轮向、以及 4 套压轴双龙王阵型（防连重）。 */
   static void rollGammaFormation(StellarisTooltipShowcaseController ctrl) {
      float baseA = ctrl.nextLawRand01() * Mth.TWO_PI;
      for (int i = 0; i < 4; i++) {
         ctrl.gammaWave1Angles[i] = wrapAngleRad(baseA + i * (Mth.HALF_PI) + (ctrl.nextLawRand01() - 0.5F) * 0.56F);
         ctrl.gammaWave1Extra[i] = 8.0F + ctrl.nextLawRand01() * 28.0F;
      }
      // Fisher-Yates 打乱 4 门追猎炮出场顺序
      for (int i = 3; i > 0; i--) {
         int j = Math.min(i, (int)(ctrl.nextLawRand01() * (i + 1)));
         float tmpA = ctrl.gammaWave1Angles[i];
         ctrl.gammaWave1Angles[i] = ctrl.gammaWave1Angles[j];
         ctrl.gammaWave1Angles[j] = tmpA;
         float tmpE = ctrl.gammaWave1Extra[i];
         ctrl.gammaWave1Extra[i] = ctrl.gammaWave1Extra[j];
         ctrl.gammaWave1Extra[j] = tmpE;
      }

      ctrl.gammaRingBaseAng = ctrl.nextLawRand01() * Mth.HALF_PI;
      ctrl.gammaRingDir = (ctrl.nextLawRand01() < 0.5F) ? 1 : -1;
      ctrl.gammaRingStart = Math.min(3, (int)(ctrl.nextLawRand01() * 4.0F));

      int pat = Math.min(3, (int)(ctrl.nextLawRand01() * 4.0F));
      if (pat == ctrl.lastSovereignPattern) {
         pat = (pat + 1 + Math.min(2, (int)(ctrl.nextLawRand01() * 3.0F))) & 3;
      }
      ctrl.gammaSovereignPattern = pat;
      ctrl.lastSovereignPattern = pat;
      ctrl.gammaSovJitterA = ctrl.nextLawRand01();
      ctrl.gammaSovJitterB = ctrl.nextLawRand01();
   }

   private static float resolveRingCannonAngle(StellarisTooltipShowcaseController ctrl, int idx) {
      int stepIdx = (ctrl.gammaRingStart + idx * ctrl.gammaRingDir + 8) & 3;
      return wrapAngleRad(ctrl.gammaRingBaseAng + stepIdx * Mth.HALF_PI);
   }

   /**
    * 沿指定极角将炮位投射至主面板外扩安全环带（100% 避让中心正文、智能切向绕避黑洞观测舱、永不裁出屏幕）。
    */
   private static void projectSafeOuterOrbit(StellarisTooltipShowcaseController ctrl, 
      float angleRad,
      float extraOutGuiPx,
      float padX,
      float padY,
      float marginX,
      float marginY,
      float baseScale,
      @Nullable StellarisStickyTooltipController.PinnedGeometry g,
      float[] outXy
   ) {
      float sw = g != null ? Math.max(320.0F, g.screenW()) : 640.0F;
      float sh = g != null ? Math.max(200.0F, g.screenH()) : 360.0F;
      float mainX = g != null ? g.mainX() : sw * 0.25F;
      float mainY = g != null ? g.mainY() : sh * 0.16F;
      float mainW = g != null ? g.mainW() : sw * 0.50F;
      float mainH = g != null ? g.mainH() : sh * 0.68F;
      float panelCx = mainX + mainW * 0.5F;
      float panelCy = mainY + mainH * 0.5F;

      float ux = Mth.cos(angleRad);
      float uy = Mth.sin(angleRad);
      float safeHw = mainW * 0.5F + padX;
      float safeHh = mainH * 0.5F + padY;
      float tx = Math.abs(ux) > 1.0e-4F ? (safeHw / Math.abs(ux)) : 1.0e6F;
      float ty = Math.abs(uy) > 1.0e-4F ? (safeHh / Math.abs(uy)) : 1.0e6F;
      float tHit = Math.min(tx, ty) + extraOutGuiPx;

      float ax = panelCx + ux * tHit;
      float ay = panelCy + uy * tHit;
      applyBlackHoleAndBoundsGuard(ctrl, ax, ay, marginX, marginY, baseScale, g, outXy);
   }

   /** 统一的黑洞观测舱切向净空避让 + 屏幕安全边距钳位（防止靠右边缘时被硬推回黑洞脸上）。 */
   private static void applyBlackHoleAndBoundsGuard(StellarisTooltipShowcaseController ctrl, 
      float ax,
      float ay,
      float marginX,
      float marginY,
      float baseScale,
      @Nullable StellarisStickyTooltipController.PinnedGeometry g,
      float[] outXy
   ) {
      float sw = g != null ? Math.max(320.0F, g.screenW()) : 640.0F;
      float sh = g != null ? Math.max(200.0F, g.screenH()) : 360.0F;
      ax = Mth.clamp(ax, marginX, sw - marginX);
      ay = Mth.clamp(ay, marginY, sh - marginY);

      if (g != null && g.blackHoleEnabled()) {
         float bhR = g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius();
         float minClear = bhR + 30.0F * baseScale;
         float bdx = ax - g.podCenterX();
         float bdy = ay - g.podCenterY();
         float bd = Mth.sqrt(bdx * bdx + bdy * bdy);
         if (bd < minClear) {
            // 若靠右侧边缘且处于黑洞上下方，优先向较空旷的下方或左上方切向绕开，避免被屏幕右边框挤回黑洞
            float dirX;
            float dirY;
            if (bd < 2.0F) {
               dirX = 0.25F;
               dirY = 0.968F;
            } else {
               dirX = bdx / bd;
               dirY = bdy / bd;
            }
            float candX = g.podCenterX() + dirX * minClear;
            float candY = g.podCenterY() + dirY * minClear;
            if (candX > sw - marginX - 2.0F || candX < marginX + 2.0F || candY < marginY + 2.0F) {
               // 沿黑洞外沿绕至黑洞下方空旷星域
               float downSign = (g.podCenterY() < sh * 0.55F) ? 1.0F : -1.0F;
               float sideBias = (g.podCenterX() > sw * 0.55F) ? -0.34F : 0.34F;
               float nLen = Mth.sqrt(sideBias * sideBias + 1.0F);
               candX = g.podCenterX() + (sideBias / nLen) * minClear;
               candY = g.podCenterY() + (downSign / nLen) * minClear;
            }
            ax = Mth.clamp(candX, marginX, sw - marginX);
            ay = Mth.clamp(candY, marginY, sh - marginY);
         }
      }
      outXy[0] = ax;
      outXy[1] = ay;
   }

   private static final float[] TEMP_ANCHOR_XY = new float[2];

   /**
    * 在主面板与黑洞观测舱之外的安全星域部署单门星穹龙骸炮，确保：
    * 1) 每次触发方位鲜活多变；2) 绝不裁出屏幕四边；3) 绝不压住主面板中心正文；4) 绝不盖住卡冈图雅黑洞观测舱。
    */
   private static void spawnGammaCannonSlot(StellarisTooltipShowcaseController ctrl, 
      int slotIdx,
      int tier,
      boolean trackMouse,
      int formationId,
      @Nullable StellarisStickyTooltipController.PinnedGeometry g,
      float targetX,
      float targetY,
      float biasX,
      float biasY,
      float enterDur,
      float fireTime,
      float lockLeadSec,
      float beamDur,
      float totalLife,
      float baseScale,
      float seed,
      float recoilVel0,
      float recoilAccel
   ) {
      float sw = g != null ? Math.max(320.0F, g.screenW()) : 640.0F;
      float sh = g != null ? Math.max(200.0F, g.screenH()) : 360.0F;
      float mainX = g != null ? g.mainX() : sw * 0.25F;
      float mainY = g != null ? g.mainY() : sh * 0.16F;
      float mainW = g != null ? g.mainW() : sw * 0.50F;
      float mainH = g != null ? g.mainH() : sh * 0.68F;
      float panelCx = mainX + mainW * 0.5F;
      float panelCy = mainY + mainH * 0.5F;

      float marginX = (tier == 1 ? 82.0F : 40.0F);
      float marginY = (tier == 1 ? 66.0F : 40.0F);

      if (formationId >= 0 && formationId < 4) {
         // 第一幕追猎 4 炮：外域连续极角随机部署（每发均位于面板安全环带外，方位与出场次序每次洗牌）
         projectSafeOuterOrbit(ctrl, 
            ctrl.gammaWave1Angles[formationId],
            ctrl.gammaWave1Extra[formationId],
            32.0F, 24.0F, marginX, marginY, baseScale, g, TEMP_ANCHOR_XY
         );
      } else if (formationId >= 4 && formationId < 8) {
         // 第二幕环阵 4 炮：整阵旋转偏角 + 正/反轮射方向随机
         float ringAng = resolveRingCannonAngle(ctrl, formationId - 4);
         projectSafeOuterOrbit(ctrl, 
            ringAng, 14.0F, 28.0F, 22.0F, marginX, marginY, baseScale, g, TEMP_ANCHOR_XY
         );
      } else {
         // 第三幕压轴双子星穹龙王重炮：4 套天然 75°~105° 相邻象限大交叉阵型动态轮抽（全避开右侧黑洞，绝无对角浅角粘连！）
         boolean isFirst = (formationId == 8);
         float ja = ctrl.gammaSovJitterA;
         float jb = ctrl.gammaSovJitterB;
         float rawX;
         float rawY;
         float topRightSafeX = (g != null && g.blackHoleEnabled() && g.podOnRight())
            ? Mth.clamp(sw * (0.56F + jb * 0.05F), mainX + mainW * 0.54F, sw - marginX)
            : Math.min(sw - marginX, sw * (0.80F + jb * 0.05F));
         switch (ctrl.gammaSovereignPattern) {
            case 0 -> { // 阵型 0：双渊仰射大交叉（左下深渊 × 右下星域 → ~95° 黄金仰射 X 交叉）
               if (isFirst) {
                  rawX = Math.max(marginX, sw * (0.135F + ja * 0.04F));
                  rawY = Mth.clamp(sh * (0.76F + ja * 0.06F), sh * 0.72F, sh - marginY);
               } else {
                  rawX = Math.min(sw - marginX, sw * (0.825F + jb * 0.04F));
                  rawY = Mth.clamp(sh * (0.76F + jb * 0.06F), sh * 0.72F, sh - marginY);
               }
            }
            case 1 -> { // 阵型 1：左翼天地巨剪（左上天穹 × 左下深渊 → ~96° 横扫右侧巨剪 X 交叉）
               if (isFirst) {
                  rawX = Math.max(marginX, sw * (0.135F + ja * 0.04F));
                  rawY = Mth.clamp(sh * (0.19F + ja * 0.05F), marginY, sh * 0.25F);
               } else {
                  rawX = Math.max(marginX, sw * (0.135F + jb * 0.04F));
                  rawY = Mth.clamp(sh * (0.77F + jb * 0.05F), sh * 0.74F, sh - marginY);
               }
            }
            case 2 -> { // 阵型 2：双天穹 V 字俯冲核爆（顶左天穹 × 顶右净空天穹 → ~80° V 字轰地大交叉）
               if (isFirst) {
                  rawX = Math.max(marginX, sw * (0.14F + ja * 0.05F));
                  rawY = Mth.clamp(sh * (0.18F + ja * 0.05F), marginY, sh * 0.25F);
               } else {
                  rawX = topRightSafeX;
                  rawY = marginY;
               }
            }
            default -> { // 阵型 3：右翼天穹反剪（顶右净空天穹 × 右下星域 → ~88° 反向钳形 X 交叉，完整包绕黑洞观测舱！）
               if (isFirst) {
                  rawX = topRightSafeX;
                  rawY = marginY;
               } else {
                  rawX = Math.min(sw - marginX, sw * (0.835F + jb * 0.04F));
                  rawY = Mth.clamp(sh * (0.75F + jb * 0.06F), sh * 0.72F, sh - marginY);
               }
            }
         }
         applyBlackHoleAndBoundsGuard(ctrl, rawX, rawY, marginX, marginY, baseScale, g, TEMP_ANCHOR_XY);
         // 严格正交择优护栏：若两门龙王相对瞄准点夹角偏离 90° 过多（|cos| > 0.62），自动从 4 个安全外域角点中择优锁定最接近 90° 的黄金 X 交叉！
         if (!isFirst && ctrl.gammaCannons[0].active) {
            float v0x = targetX - ctrl.gammaCannons[0].anchorX;
            float v0y = targetY - ctrl.gammaCannons[0].anchorY;
            float v1x = targetX - TEMP_ANCHOR_XY[0];
            float v1y = targetY - TEMP_ANCHOR_XY[1];
            float l0 = Mth.sqrt(v0x * v0x + v0y * v0y);
            float l1 = Mth.sqrt(v1x * v1x + v1y * v1y);
            float curAbsCos = (l0 > 20.0F && l1 > 20.0F) ? Math.abs((v0x * v1x + v0y * v1y) / (l0 * l1)) : 0.0F;
            if (curAbsCos > 0.62F) {
               float[] candXs = new float[]{marginX + 2.0F, marginX + 2.0F, sw - marginX - 2.0F, topRightSafeX};
               float[] candYs = new float[]{marginY + 2.0F, sh - marginY - 2.0F, sh - marginY - 2.0F, marginY + 2.0F};
               float bestScore = curAbsCos;
               float bestX = TEMP_ANCHOR_XY[0];
               float bestY = TEMP_ANCHOR_XY[1];
               float[] probe = new float[2];
               for (int k = 0; k < 4; k++) {
                  applyBlackHoleAndBoundsGuard(ctrl, candXs[k], candYs[k], marginX, marginY, baseScale, g, probe);
                  float d0x = probe[0] - ctrl.gammaCannons[0].anchorX;
                  float d0y = probe[1] - ctrl.gammaCannons[0].anchorY;
                  if (d0x * d0x + d0y * d0y < 140.0F * 140.0F) {
                     continue;
                  }
                  float px = targetX - probe[0];
                  float py = targetY - probe[1];
                  float pl = Mth.sqrt(px * px + py * py);
                  if (pl > 20.0F) {
                     float sc = Math.abs((v0x * px + v0y * py) / (l0 * pl));
                     if (sc < bestScore) {
                        bestScore = sc;
                        bestX = probe[0];
                        bestY = probe[1];
                     }
                  }
               }
               TEMP_ANCHOR_XY[0] = bestX;
               TEMP_ANCHOR_XY[1] = bestY;
            }
         }
      }

      float ax = TEMP_ANCHOR_XY[0];
      float ay = TEMP_ANCHOR_XY[1];

      // 入场起点：自面板中心经锚点向外延伸 108~135 GUI px，形成利落凌厉的场外飞入动势
      float outX = ax - panelCx;
      float outY = ay - panelCy;
      float outLen = Math.max(1.0F, Mth.sqrt(outX * outX + outY * outY));
      float startX = ax + (outX / outLen) * (tier == 1 ? 135.0F : 108.0F);
      float startY = ay + (outY / outLen) * (tier == 1 ? 135.0F : 108.0F);

      ctrl.gammaCannons[slotIdx].spawn(
         tier, trackMouse,
         startX, startY, ax, ay,
         targetX, targetY, biasX, biasY,
         enterDur, fireTime, lockLeadSec, beamDur, totalLife,
         baseScale, seed, recoilVel0, recoilAccel
      );
   }

   /** 将当前全部活跃星穹龙骸炮实时打包至 0-GC 扁平缓冲（每槽 12 float），返回活跃炮数量。 */
   static int packGammaCannons(StellarisTooltipShowcaseController ctrl) {
      int out = 0;
      for (int i = 0; i < StellarisTooltipShowcaseController.MAX_GAMMA_CANNONS; i++) {
         GammaCannonSlot c = ctrl.gammaCannons[i];
         if (!c.active) {
            continue;
         }
         float age = c.age;
         // 1. 炮体显隐（入场 0.06s 快显，退场末段 0.24s 柔隐）
         float alpha = StellarisTooltipReadoutResolver.smoothstep(0.0F, 0.065F, age) * (1.0F - StellarisTooltipReadoutResolver.smoothstep(c.totalLife - 0.24F, c.totalLife, age));
         if (alpha <= 0.004F) {
            continue;
         }

         // 2. 龙颚张开度（蓄力期迅速张开至最大，开火期保持全张震颤，抽丝后略微收合）
         float jawOpen;
         if (age < c.fireTime) {
            float uJaw = StellarisTooltipReadoutResolver.smoothstep(c.enterDur * 0.55F, c.fireTime, age);
            jawOpen = uJaw * uJaw * (3.0F - 2.0F * uJaw);
         } else {
            float ft = age - c.fireTime;
            float closeU = StellarisTooltipReadoutResolver.smoothstep(c.beamDur * 0.72F, c.beamDur + 0.16F, ft);
            float fireQuiver = 0.08F * Mth.sin(ft * 62.0F) * (1.0F - closeU);
            jawOpen = Mth.clamp(1.0F - closeU * 0.42F + fireQuiver, 0.0F, 1.12F);
         }

         // 3. 蓄力与瞄准锁死度（0..1，临射锁定窗跃升至 0.85..1.0，开火后瞬间归零切入光束态）
         float charge01;
         if (age < c.fireTime) {
            float cu = Mth.clamp(age / Math.max(c.fireTime, 0.01F), 0.0F, 1.0F);
            charge01 = c.locked ? (0.86F + 0.14F * StellarisTooltipReadoutResolver.smoothstep(c.fireTime - c.lockLeadSec, c.fireTime, age)) : (cu * 0.82F);
         } else {
            charge01 = Math.max(0.0F, 1.0F - (age - c.fireTime) / 0.045F);
         }

         // 4. 呼吸脉动粗光束包络（小炮利落疾射；终极龙王含 1.58× 首爆瞬胀 + 0.24s 二次过载暴涨 + 白热抽丝断灭）
         float beamWidthScale = 0.0F;
         float beamIntensity = 0.0F;
         float beamReach01 = 0.0F;
         if (age >= c.fireTime - 0.008F) {
            float bt = age - c.fireTime;
            if (bt <= c.beamDur + 0.04F) {
               beamReach01 = StellarisTooltipReadoutResolver.smoothstep(-0.006F, 0.018F, bt);
               float surge = (float)Math.exp(-Math.pow(Math.max(bt, 0.0F) / (c.tier == 1 ? 0.056F : 0.048F), 2.0));
               float surge2 = (c.tier == 1)
                  ? ((float)Math.exp(-Math.pow((bt - 0.24F) / 0.056F, 2.0)) * 0.36F)
                  : 0.0F;
               float pinchU = StellarisTooltipReadoutResolver.smoothstep(c.beamDur * (c.tier == 1 ? 0.56F : 0.56F), c.beamDur, bt);
               float pulseAmp = (c.tier == 1) ? 0.16F : 0.13F;
               float pulseFreq = (c.tier == 1) ? 64.0F : 56.0F;
               float pulse = 1.0F + pulseAmp * Mth.sin(bt * pulseFreq + c.seed * 6.28F) * (1.0F - pinchU);
               float peakMul = (c.tier == 1) ? 0.58F : 0.36F;
               beamWidthScale = Math.max(0.06F, (pulse + peakMul * surge + surge2) * (1.0F - 0.93F * (float)Math.pow(pinchU, 0.85)));
               beamIntensity = StellarisTooltipReadoutResolver.smoothstep(-0.006F, 0.012F, bt) * (1.0F - StellarisTooltipReadoutResolver.smoothstep(c.beamDur - 0.040F, c.beamDur + 0.025F, bt));
            }
         }

         float dirGlX = Mth.cos(c.angleGuiRad);
         float dirGlY = -Mth.sin(c.angleGuiRad); // GUI Y-down → GL Y-up

         int base = out * StellarisTooltipShowcaseController.GAMMA_CANNON_STRIDE;
         ctrl.gammaCannonBuf[base]      = c.posX;
         ctrl.gammaCannonBuf[base + 1]  = c.posY;
         ctrl.gammaCannonBuf[base + 2]  = dirGlX;
         ctrl.gammaCannonBuf[base + 3]  = dirGlY;
         ctrl.gammaCannonBuf[base + 4]  = c.baseScale;
         ctrl.gammaCannonBuf[base + 5]  = jawOpen;
         ctrl.gammaCannonBuf[base + 6]  = charge01;
         ctrl.gammaCannonBuf[base + 7]  = alpha;
         ctrl.gammaCannonBuf[base + 8]  = beamWidthScale;
         ctrl.gammaCannonBuf[base + 9]  = beamIntensity;
         ctrl.gammaCannonBuf[base + 10] = beamReach01;
         ctrl.gammaCannonBuf[base + 11] = (float)c.tier + Mth.clamp(c.seed, 0.01F, 0.95F);
         out++;
      }
      return out;
   }

   private static float wrapAngleRad(float a) {
      while (a > Mth.PI) {
         a -= Mth.TWO_PI;
      }
      while (a < -Mth.PI) {
         a += Mth.TWO_PI;
      }
      return a;
   }

   private static float easeOutBack(float x) {
      float c1 = 1.45F;
      float c3 = c1 + 1.0F;
      float xm = x - 1.0F;
      return 1.0F + c3 * xm * xm * xm + c1 * xm * xm;
   }

   static float fract01(float v) {
      return v - (float)Math.floor(v);
   }

}
