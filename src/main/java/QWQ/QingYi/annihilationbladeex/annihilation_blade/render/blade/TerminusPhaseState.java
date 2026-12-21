package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.blade;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.item.AnnihilationBladeItemSupport;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.void_dominion.TerminusBlueprintField;
import QWQ.QingYi.annihilationbladeex.common.SlashBladeStateSupport;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineClock;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 湮灭之刃三态连续相变（深渊冷靛 / 裂界终焉 / 蓝图抹除）与拔刀/纳刀仪式波客户端状态中心。
 * <p>
 * <ul>
 *   <li><b>裂界解放相变 {@code liberationPhase ∈ [0, 1]}</b>：随连段评价（S/SS/SSS）、SA 右键蓄力、高速连斩与外部技能超频平滑上升，脱战缓落；</li>
 *   <li><b>蓝图抹除相变 {@code blueprintPhase ∈ [0, 1]}</b>：实时感应玩家是否处于「虚无权域」球壳内（零侵入只读球壳上报，兼容旧版 {@code VoidDominionFx} 与未来 新领域），进入即全刀+常驻镜界+刀光+幻影刃平滑蜕变为纯黑瓷白 CAD；</li>
 *   <li><b>拔刀 / 纳刀仪式反馈</b>：切槽拿出或起手出鞘触发沿刃切割波与身侧空间震荡；切离或收刀归鞘触发破碎镜片合缝与刀鞘合缝脉冲。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPhaseState {
   public enum DebugPhaseMode {
      AUTO,
      IDLE,
      AWAKENED,
      BLUEPRINT
   }

   /** 拔刀 / 纳刀瞬态事件监听器（解耦驱动破碎镜界常驻奇观与居合手势/运镜）。 */
   @OnlyIn(Dist.CLIENT)
   public interface CeremonyListener {
      default void onUnsheathe(LocalPlayer player) {
      }

      default void onSheathe(LocalPlayer player) {
      }
   }

   private static final float DRAW_WAVE_DURATION_SEC = 0.62F;
   private static final float SHEATH_PULSE_DURATION_SEC = 0.78F;
   private static final float SHEATHE_SEAL_DURATION_SEC = 0.42F;

   private static final List<CeremonyListener> LISTENERS = new CopyOnWriteArrayList<>();

   private static float targetLiberation;
   private static float currentLiberation;
   private static float targetBlueprint;
   private static float currentBlueprint;
   private static float externalSurgeTarget;
   private static float externalSurgeRemainSec;

   private static DebugPhaseMode debugMode = DebugPhaseMode.AUTO;
   @Nullable private static Float debugLiberationNumeric;

   private static boolean wasHoldingBlade;
   private static int lastHotbarSlot = -1;
   @Nullable private static ResourceLocation lastComboSeq;
   private static float drawWaveElapsedSec = -1.0F;
   private static float sheathPulseElapsedSec = -1.0F;
   private static float sheatheSealElapsedSec = -1.0F;

   private static float cachedChargeRatio;
   private static float externalSwingMomentum;
   private static long lastFrameNs;

   private TerminusPhaseState() {
   }

   public static void addCeremonyListener(@Nullable CeremonyListener listener) {
      if (listener != null && !LISTENERS.contains(listener)) {
         LISTENERS.add(listener);
      }
   }

   /** 由现存 {@code VoidDominionFx} 或新蓝图领域上报球壳覆盖区，转发至 {@link TerminusBlueprintField}。 */
   public static void reportActiveVoidDominion(Vec3 center, float radius, float strength) {
      if (center == null || radius <= 0.1F || strength <= 0.01F) {
         return;
      }
      TerminusBlueprintField.reportDomain(-1, center, radius, radius, 0.0F, strength, 2);
   }

   /** 由刀光管理器同步当前挥刀动量（0..1）。 */
   public static void setSwingMomentum(float momentum) {
      externalSwingMomentum = Mth.clamp(momentum, 0.0F, 1.0F);
   }

   public static float swingMomentum() {
      return externalSwingMomentum;
   }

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
         targetLiberation = 0.0F;
         targetBlueprint = 0.0F;
         cachedChargeRatio = 0.0F;
         wasHoldingBlade = false;
         lastHotbarSlot = -1;
         lastComboSeq = null;
         return;
      }

      ItemStack held = AnnihilationBladeItemSupport.heldAnnihilationBlade(player);
      boolean holding = !held.isEmpty();
      int slot = player.getInventory().selected;

      // 1. 掏刀拔剑 vs 收刀归鞘仪式侦测
      if (holding && (!wasHoldingBlade || slot != lastHotbarSlot)) {
         triggerUnsheathe(player);
      } else if (!holding && wasHoldingBlade) {
         triggerSheathe(player);
      }
      wasHoldingBlade = holding;
      lastHotbarSlot = slot;

      float rankDrive = 0.0F;
      float chargeDrive = 0.0F;
      if (holding) {
         try {
            if (player.hasData(CapabilityConcentrationRank.RANK_POINT)) {
               IConcentrationRank rank = player.getData(CapabilityConcentrationRank.RANK_POINT);
               float lvl = rank.getRankLevel(level.getGameTime());
               if (lvl >= 6.8F) {
                  rankDrive = 0.95F;
               } else if (lvl >= 5.8F) {
                  rankDrive = 0.68F;
               } else if (lvl >= 4.8F) {
                  rankDrive = 0.36F;
               } else if (lvl >= 3.8F) {
                  rankDrive = 0.14F;
               }
            }
         } catch (Throwable ignored) {
            rankDrive = 0.0F;
         }

         try {
            ISlashBladeState state = SlashBladeStateSupport.state(held).orElse(null);
            if (state != null) {
               ResourceLocation combo = state.getComboSeq();
               boolean wasIdle = lastComboSeq == null || isIdleCombo(lastComboSeq);
               boolean nowActive = combo != null && !isIdleCombo(combo);
               if (wasIdle && nowActive && drawWaveElapsedSec < 0.0F) {
                  triggerUnsheathe(player);
               } else if (!wasIdle && !nowActive) {
                  // 连段结束收刀瞬间补一记极克制的合缝闪光
                  triggerSheatheSealOnly();
               }
               lastComboSeq = combo;

               if (player.isUsingItem() && AnnihilationBladeItemSupport.isAnnihilationBlade(player.getUseItem())) {
                  int fullCharge = Math.max(8, state.getFullChargeTicks(player));
                  int used = Math.max(0, player.getTicksUsingItem());
                  float ratio = Mth.clamp((float)used / (float)fullCharge, 0.0F, 1.0F);
                  cachedChargeRatio = ratio;
                  chargeDrive = ratio * 0.88F;
                  if (state.isCharged(player)) {
                     chargeDrive = Math.max(chargeDrive, 0.94F);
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

      // 2. 蓝图抹除态感应：判断玩家眼部是否处于激活中的「虚无权域」球壳内
      targetBlueprint = evaluatePlayerInVoidDominion(player);

      // 3. 合成解放相变目标值
      float momentumDrive = Math.max(0.0F, (externalSwingMomentum - 0.50F) / 0.50F) * 0.28F;
      if (!TerminusConfigSnapshot.current().dynamicPhaseShiftEnabled()) {
         targetLiberation = 0.0F;
      } else {
         targetLiberation = Mth.clamp(
            Math.max(Math.max(rankDrive, chargeDrive), Math.max(externalSurgeTarget, momentumDrive)),
            0.0F,
            1.0F
         );
      }
   }

   private static float evaluatePlayerInVoidDominion(LocalPlayer player) {
      return TerminusBlueprintField.sampleAt(player.getEyePosition());
   }

   public static void advanceFrame() {
      long nowNs = System.nanoTime();
      float dt = lastFrameNs == 0L ? (1.0F / 60.0F) : Mth.clamp((nowNs - lastFrameNs) / 1.0E9F, 0.0F, 0.05F);
      lastFrameNs = nowNs;
      Minecraft mc = Minecraft.getInstance();
      if (mc != null && mc.isPaused()) {
         return;
      }

      float desiredLib;
      float desiredBp;
      if (debugMode == DebugPhaseMode.IDLE) {
         desiredLib = 0.0F;
         desiredBp = 0.0F;
      } else if (debugMode == DebugPhaseMode.AWAKENED) {
         desiredLib = 1.0F;
         desiredBp = 0.0F;
      } else if (debugMode == DebugPhaseMode.BLUEPRINT) {
         desiredLib = 0.0F;
         desiredBp = 1.0F;
      } else if (debugLiberationNumeric != null) {
         desiredLib = debugLiberationNumeric;
         desiredBp = targetBlueprint;
      } else {
         desiredLib = TerminusConfigSnapshot.current().dynamicPhaseShiftEnabled() ? targetLiberation : 0.0F;
         desiredBp = targetBlueprint;
      }

      float libTau = desiredLib > currentLiberation ? 0.18F : 1.05F;
      currentLiberation += (desiredLib - currentLiberation) * (1.0F - (float)Math.exp(-dt / libTau));
      if (Math.abs(desiredLib - currentLiberation) < 1.0E-4F) {
         currentLiberation = desiredLib;
      }

      float bpTau = desiredBp > currentBlueprint ? 0.12F : 0.34F;
      currentBlueprint += (desiredBp - currentBlueprint) * (1.0F - (float)Math.exp(-dt / bpTau));
      if (Math.abs(desiredBp - currentBlueprint) < 1.0E-4F) {
         currentBlueprint = desiredBp;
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
      if (sheatheSealElapsedSec >= 0.0F) {
         sheatheSealElapsedSec += dt;
         if (sheatheSealElapsedSec >= SHEATHE_SEAL_DURATION_SEC) {
            sheatheSealElapsedSec = -1.0F;
         }
      }
   }

   /** 触发拔刀仪式波（沿刃点亮波 + 刀鞘脉冲 + 拔刀冷钢清鸣 + 广播破碎镜界/居合手势事件）。 */
   public static void triggerUnsheathe(@Nullable LocalPlayer player) {
      drawWaveElapsedSec = 0.0F;
      sheathPulseElapsedSec = 0.0F;
      if (player != null) {
         DimensionAcousticDirector.triggerBladeUnsheathe(player.getEyePosition());
         for (int i = 0; i < LISTENERS.size(); i++) {
            LISTENERS.get(i).onUnsheathe(player);
         }
      }
   }

   /** 触发纳刀归鞘仪式（合缝冷白封刃线 + 刀鞘呼应脉冲 + 归鞘金属落锁 + 广播破碎镜片合拢）。 */
   public static void triggerSheathe(@Nullable LocalPlayer player) {
      sheathPulseElapsedSec = 0.0F;
      sheatheSealElapsedSec = 0.0F;
      if (player != null) {
         DimensionAcousticDirector.triggerBladeSheathe(player.getEyePosition());
         for (int i = 0; i < LISTENERS.size(); i++) {
            LISTENERS.get(i).onSheathe(player);
         }
      }
   }

   private static void triggerSheatheSealOnly() {
      sheatheSealElapsedSec = 0.0F;
   }

   public static void triggerExternalSurge(float target, float holdSeconds) {
      externalSurgeTarget = Math.max(externalSurgeTarget, Mth.clamp(target, 0.0F, 1.0F));
      externalSurgeRemainSec = Math.max(externalSurgeRemainSec, Math.max(0.1F, holdSeconds));
   }

   public static void setDebugPhaseMode(DebugPhaseMode mode) {
      debugMode = mode != null ? mode : DebugPhaseMode.AUTO;
      debugLiberationNumeric = null;
      if (debugMode == DebugPhaseMode.IDLE) {
         currentLiberation = 0.0F;
         currentBlueprint = 0.0F;
      } else if (debugMode == DebugPhaseMode.AWAKENED) {
         currentLiberation = 1.0F;
         currentBlueprint = 0.0F;
      } else if (debugMode == DebugPhaseMode.BLUEPRINT) {
         currentLiberation = 0.0F;
         currentBlueprint = 1.0F;
      }
   }

   public static void setDebugLiberationNumeric(@Nullable Float value) {
      debugMode = DebugPhaseMode.AUTO;
      debugLiberationNumeric = value == null ? null : Mth.clamp(value, 0.0F, 1.0F);
      if (debugLiberationNumeric != null) {
         currentLiberation = debugLiberationNumeric;
      }
   }

   public static DebugPhaseMode debugPhaseMode() {
      return debugMode;
   }

   public static float liberationPhase() {
      advanceFrame();
      return currentLiberation;
   }

   public static float blueprintPhase() {
      advanceFrame();
      return currentBlueprint;
   }

   public static float chargeRatio() {
      return cachedChargeRatio;
   }

   /** 沿刀根 -> 刀尖扫掠的拔刀切割波前沿位置（闲置为 -1.0；激活扫过 0.0..1.35）。 */
   public static float drawWavePos() {
      if (drawWaveElapsedSec < 0.0F) {
         return -1.0F;
      }
      float t = Mth.clamp(drawWaveElapsedSec / DRAW_WAVE_DURATION_SEC, 0.0F, 1.0F);
      float eased = 1.0F - (1.0F - t) * (1.0F - t);
      return eased * 1.35F;
   }

   /** 刀鞘星云封纹脉冲强度（0..1）。 */
   public static float sheathPulse() {
      if (sheathPulseElapsedSec < 0.0F) {
         return 0.0F;
      }
      float t = Mth.clamp(sheathPulseElapsedSec / SHEATH_PULSE_DURATION_SEC, 0.0F, 1.0F);
      return (float)Math.sin(t * Math.PI) * (1.0F - t * 0.42F);
   }

   /** 纳刀归鞘瞬间的极细冷白合缝封刃线强度（0..1）。 */
   public static float sheatheSealFlash() {
      if (sheatheSealElapsedSec < 0.0F) {
         return 0.0F;
      }
      float t = Mth.clamp(sheatheSealElapsedSec / SHEATHE_SEAL_DURATION_SEC, 0.0F, 1.0F);
      float peak = (float)Math.sin(Math.min(1.0F, t * 2.4F) * Math.PI * 0.5);
      return peak * (1.0F - t) * (1.0F - t);
   }

   /** GUI 圣物菱形光环能量呼吸强度（0..1）。 */
   public static float relicPulseEnergy() {
      float t = EngineClock.renderTimeSeconds();
      float breath = 0.14F + 0.08F * Mth.sin(t * 2.2F);
      return Mth.clamp(Math.max(Math.max(currentLiberation, cachedChargeRatio), breath), 0.0F, 1.0F);
   }

   public static void reset() {
      targetLiberation = 0.0F;
      currentLiberation = 0.0F;
      targetBlueprint = 0.0F;
      currentBlueprint = 0.0F;
      externalSurgeTarget = 0.0F;
      externalSurgeRemainSec = 0.0F;
      wasHoldingBlade = false;
      lastHotbarSlot = -1;
      lastComboSeq = null;
      drawWaveElapsedSec = -1.0F;
      sheathPulseElapsedSec = -1.0F;
      sheatheSealElapsedSec = -1.0F;
      cachedChargeRatio = 0.0F;
      externalSwingMomentum = 0.0F;
      TerminusBlueprintField.clear();
      lastFrameNs = 0L;
   }

   private static boolean isIdleCombo(ResourceLocation combo) {
      String path = combo.getPath();
      return path.isEmpty() || "none".equals(path) || "idle".equals(path);
   }
}
