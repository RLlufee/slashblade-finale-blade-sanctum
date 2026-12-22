package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade;

import QWQ.QingYi.annihilationbladeex.common.SlashBladeStateSupport;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.presence.StellarisPresenceController;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.concentrationrank.IConcentrationRank;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 无尽星空连续双色域相变（{@code BladePhase ∈ [0, 1]}）与拔刀星海光波客户端状态中心。
 * <p>
 * <ul>
 *   <li><b>动态相变 {@code BladePhase}</b>：常态 {@code 0.0} 为极夜星海蓝紫×天文星金，随 SlashBlade 连段评价（S/SS/SSS）、
 *       SA 右键蓄力、真空衰变/黑洞或技能超频平滑上升至 {@code 1.0}（超新星炽紫×多普勒绯红×白热奇点），脱战后平缓回落；</li>
 *   <li><b>拔刀节奏感 {@code DrawWave / SheathPulse}</b>：切换槽位掏出无尽星空或由归鞘态起手挥斩瞬间，
 *       触发一道沿刀根向刀尖扫掠的星海点亮波，并同步令刀鞘符文环产生呼应脉冲；</li>
 *   <li>支持 {@code /stellaris debug phase <0..1|auto>} 与 {@code /stellaris debug unsheathe} 实时锁定对比测试。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisPhaseState {
   private static final float DRAW_WAVE_DURATION_SEC = 0.68F;
   private static final float SHEATH_PULSE_DURATION_SEC = 0.88F;

   private static float targetPhase;
   private static float currentPhase;
   private static float externalSurgeTarget;
   private static float externalSurgeRemainSec;
   @Nullable private static Float debugPhaseOverride;

   private static boolean wasHoldingBlade;
   private static int lastHotbarSlot = -1;
   @Nullable private static ResourceLocation lastComboSeq;
   private static float drawWaveElapsedSec = -1.0F;
   private static float sheathPulseElapsedSec = -1.0F;

   private static long lastFrameNs;
   private static float cachedChargeRatio;

   private StellarisPhaseState() {
   }

   /** 每客户端 tick 采集玩家连段评价、SA 蓄力进度、拔刀切换与技能超频目标值。 */
   public static void tick(@Nullable ClientLevel level, boolean paused) {
      if (level == null) {
         reset();
         return;
      }
      if (paused) {
         return;
      }
      if (externalSurgeRemainSec > 0.0F) {
         externalSurgeRemainSec = Math.max(0.0F, externalSurgeRemainSec - 0.05F);
         if (externalSurgeRemainSec <= 0.0F) {
            externalSurgeTarget = 0.0F;
         }
      }

      Minecraft mc = Minecraft.getInstance();
      LocalPlayer player = mc.player;
      if (player == null) {
         targetPhase = 0.0F;
         cachedChargeRatio = 0.0F;
         wasHoldingBlade = false;
         lastHotbarSlot = -1;
         lastComboSeq = null;
         return;
      }

      ItemStack held = InfinityStellarisItemSupport.heldInfinityStellaris(player);
      boolean holding = !held.isEmpty();
      int slot = player.getInventory().selected;

      // 1. 检测掏刀 / 切槽拔刀瞬间 → 触发沿刃扫掠的星海点亮波与刀鞘脉冲
      if (holding && (!wasHoldingBlade || slot != lastHotbarSlot)) {
         triggerDrawWave();
      }
      wasHoldingBlade = holding;
      lastHotbarSlot = slot;

      float rankDrive = 0.0F;
      float chargeDrive = 0.0F;
      if (holding) {
         // 2. 读取 SlashBlade 2.2.3 连段评价（NeoForge AttachmentType：S=5→0.35, SS=6→0.65, SSS=7→0.92）
         try {
            if (player.hasData(CapabilityConcentrationRank.RANK_POINT)) {
               IConcentrationRank rank = player.getData(CapabilityConcentrationRank.RANK_POINT);
               float lvl = rank.getRankLevel(level.getGameTime());
               if (lvl >= 6.8F) {
                  rankDrive = 0.92F;
               } else if (lvl >= 5.8F) {
                  rankDrive = 0.65F;
               } else if (lvl >= 4.8F) {
                  rankDrive = 0.35F;
               } else if (lvl >= 3.8F) {
                  rankDrive = 0.14F;
               }
            }
         } catch (Throwable ignored) {
            rankDrive = 0.0F;
         }

         // 3. 读取右键 SA 蓄力进度与起手拔刀连段跃迁
         try {
            ISlashBladeState state = SlashBladeStateSupport.state(held).orElse(null);
            if (state != null) {
               ResourceLocation combo = state.getComboSeq();
               boolean wasIdleCombo = lastComboSeq == null || isIdleCombo(lastComboSeq);
               boolean nowActiveCombo = combo != null && !isIdleCombo(combo);
               if (wasIdleCombo && nowActiveCombo && drawWaveElapsedSec < 0.0F) {
                  triggerDrawWave();
               }
               lastComboSeq = combo;

               if (player.isUsingItem() && InfinityStellarisItemSupport.isInfinityStellaris(player.getUseItem())) {
                  int fullCharge = Math.max(8, state.getFullChargeTicks(player));
                  int used = Math.max(0, player.getTicksUsingItem());
                  float ratio = Mth.clamp((float)used / (float)fullCharge, 0.0F, 1.0F);
                  cachedChargeRatio = ratio;
                  chargeDrive = ratio * 0.85F;
                  if (state.isCharged(player)) {
                     chargeDrive = Math.max(chargeDrive, 0.88F);
                  }
               } else {
                  cachedChargeRatio *= 0.72F;
               }
            }
         } catch (Throwable ignored) {
            cachedChargeRatio = 0.0F;
         }
      } else {
         cachedChargeRatio = 0.0F;
         lastComboSeq = null;
      }

      // 4. 融合背后浑天仪技能超频与外部 SA / 黑洞爆发驱动
      float skillOverrideDrive = StellarisPresenceController.INSTANCE.localSkillOverrideEnergy();
      float momentumDrive = Math.max(0.0F, (StellarisBladeRenderTypes.swingMomentum() - 0.55F) / 0.45F) * 0.22F;

      if (!EngineConfigSnapshot.current().dynamicPhaseShiftEnabled()) {
         targetPhase = 0.0F;
      } else {
         targetPhase = Mth.clamp(
            Math.max(Math.max(rankDrive, chargeDrive), Math.max(Math.max(externalSurgeTarget, skillOverrideDrive), momentumDrive)),
            0.0F,
            1.0F
         );
      }
   }

   /** 供每帧渲染热路径调用：使用平滑不对称时间常数推进 {@code currentPhase} 与拔刀波。 */
   public static void advanceFrame() {
      long nowNs = System.nanoTime();
      float dt = lastFrameNs == 0L ? (1.0F / 60.0F) : Mth.clamp((nowNs - lastFrameNs) / 1.0E9F, 0.0F, 0.05F);
      lastFrameNs = nowNs;
      if (Minecraft.getInstance().isPaused()) {
         return;
      }

      float desired = debugPhaseOverride != null
         ? debugPhaseOverride
         : (EngineConfigSnapshot.current().dynamicPhaseShiftEnabled() ? targetPhase : 0.0F);
      float tau = desired > currentPhase ? 0.22F : 1.15F;
      float alpha = 1.0F - (float)Math.exp(-dt / tau);
      currentPhase = Mth.clamp(currentPhase + (desired - currentPhase) * alpha, 0.0F, 1.0F);
      if (Math.abs(desired - currentPhase) < 1.0E-4F) {
         currentPhase = desired;
      }

      if (drawWaveElapsedSec >= 0.0F) {
         drawWaveElapsedSec += dt;
         if (drawWaveElapsedSec >= DRAW_WAVE_DURATION_SEC) {
            drawWaveElapsedSec = -1.0F;
         }
      }
      if (sheathPulseElapsedSec >= 0.0F) {
         sheathPulseElapsedSec += dt;
         if (sheathPulseElapsedSec >= SHEATH_PULSE_DURATION_SEC) {
            sheathPulseElapsedSec = -1.0F;
         }
      }
   }

   /** 外部技能（SA 真空衰变 / 黑洞 / SE 爆发）触发全局超新星相变共振。 */
   public static void triggerExternalSurge(float target, float holdSeconds) {
      externalSurgeTarget = Math.max(externalSurgeTarget, Mth.clamp(target, 0.0F, 1.0F));
      externalSurgeRemainSec = Math.max(externalSurgeRemainSec, Math.max(0.1F, holdSeconds));
   }

   /** 手动或事件触发拔刀星海点亮波与刀鞘符文呼应脉冲。 */
   public static void triggerDrawWave() {
      drawWaveElapsedSec = 0.0F;
      sheathPulseElapsedSec = 0.0F;
   }

   /** 设置或取消调试相变锁档（{@code null} 恢复自动联动）。 */
   public static void setDebugPhaseOverride(@Nullable Float value) {
      debugPhaseOverride = value == null ? null : Mth.clamp(value, 0.0F, 1.0F);
      if (debugPhaseOverride != null) {
         currentPhase = debugPhaseOverride;
      }
   }

   @Nullable
   public static Float debugPhaseOverride() {
      return debugPhaseOverride;
   }

   /** 当前平滑双色域相变系数（0.0 = 常态极夜星海蓝紫×星金, 1.0 = 超新星炽紫×绯红）。 */
   public static float bladePhase() {
      advanceFrame();
      return currentPhase;
   }

   /** 拔刀星海点亮波前沿位置（闲置时为 -1.0；激活时沿刀根→刀尖扫过 0.0..1.35）。 */
   public static float drawWavePos() {
      if (drawWaveElapsedSec < 0.0F) {
         return -1.0F;
      }
      float t = Mth.clamp(drawWaveElapsedSec / DRAW_WAVE_DURATION_SEC, 0.0F, 1.0F);
      // 缓出加速曲线：出鞘瞬间爆发疾掠，刃尖收束平滑
      float eased = 1.0F - (1.0F - t) * (1.0F - t);
      return eased * 1.35F;
   }

   /** 刀鞘符文环呼应脉冲强度（0..1，供 mode==2 刀鞘着色使用）。 */
   public static float sheathPulse() {
      if (sheathPulseElapsedSec < 0.0F) {
         return 0.0F;
      }
      float t = Mth.clamp(sheathPulseElapsedSec / SHEATH_PULSE_DURATION_SEC, 0.0F, 1.0F);
      return (float)Math.sin(t * Math.PI) * (1.0F - t * 0.45F);
   }

   /** 返回当前 SA 蓄力/高能脉动强度（供 GUI 圣物 Halo 呼吸加速使用）。 */
   public static float relicPulseEnergy() {
      float t = EngineClock.renderTimeSeconds();
      float idleBreath = 0.12F + 0.08F * Mth.sin(t * 2.1F);
      return Mth.clamp(Math.max(Math.max(currentPhase, cachedChargeRatio), idleBreath), 0.0F, 1.0F);
   }

   public static void reset() {
      targetPhase = 0.0F;
      currentPhase = 0.0F;
      externalSurgeTarget = 0.0F;
      externalSurgeRemainSec = 0.0F;
      wasHoldingBlade = false;
      lastHotbarSlot = -1;
      lastComboSeq = null;
      drawWaveElapsedSec = -1.0F;
      sheathPulseElapsedSec = -1.0F;
      cachedChargeRatio = 0.0F;
      lastFrameNs = 0L;
   }

   private static boolean isIdleCombo(ResourceLocation combo) {
      String path = combo.getPath();
      return path.isEmpty() || "none".equals(path) || "idle".equals(path);
   }
}
