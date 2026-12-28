package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 魔龙夜陨刀体每槽独立形态、逆鳞多米诺外推与锁链崩散回扣瞬态动画追踪器。
 * <p>
 * 按稳定槽位键（持有者 + 槽位）隔离多把魔龙刀与多人同屏状态，互不串台；
 * 收到服务端 {@code NightfallAscensionPacket} 或观测到物品形态切换时驱动对应刀体机械变形。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallBladeStateTracker {
   public static final NightfallBladeStateTracker INSTANCE = new NightfallBladeStateTracker();

   public static final float LIFT_SEALED = 0.0F;
   public static final float LIFT_AWAKENED = -1.45F;
   public static final float LIFT_FINAL = -3.80F;

   private static final int MAX_SLOTS = 64;
   private static final float STALE_TIMEOUT_SEC = 12.0F;

   /** 供单次渲染消费的只读快照。 */
   public static final class RenderState {
      public float formProgress;
      public int formBucket;
      public final float[] spineLifts = new float[NightfallBladeAnchors.SPINE_COUNT];
      public float spineLiftNorm;
      public float chainBurst01;
      public float chainHeat01;
      public boolean showChains;
      public float pulseEnergy;
      public float swingMomentum;
   }

   private static final class SlotEntry {
      int lastFormBucket = -1;
      int animFromBucket = 0;
      int animToBucket = 0;
      float animStartSec = -100.0F;
      float animDurationSec = 1.15F;
      boolean animActive;
      boolean animAuthoritative;
      boolean animDebugHold;
      float swingMomentum;
      float lastSeenSec;
      float lastUpdateSec = Float.NaN;
   }

   private final Map<Integer, SlotEntry> slots = new LinkedHashMap<>(32, 0.75F, true);
   private final RenderState scratch = new RenderState();
   private volatile int debugFormOverride = -1; // -1=auto, 0=sealed, 1=awakened, 2=final

   private NightfallBladeStateTracker() {
   }

   public void clear() {
      this.slots.clear();
      this.debugFormOverride = -1;
   }

   public void setDebugFormOverride(int bucketOrAuto) {
      this.debugFormOverride = (bucketOrAuto >= 0 && bucketOrAuto <= 2) ? bucketOrAuto : -1;
   }

   public int debugFormOverride() {
      return this.debugFormOverride;
   }

   /** 触发本地玩家当前手持魔龙刀的崩链与多米诺抬鳞调试演出（动画期间忽略物品未变 NBT）。 */
   public void triggerDebugBurst(int fromBucket, int toBucket, boolean fastPace) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.player == null) {
         return;
      }
      this.startTransitionForCaster(mc.player.getId(), fromBucket, toBucket, fastPace, true);
   }

   /** 接收服务端 Z 键切态广播，驱动对应施法者手中魔龙刀的崩链飞散或锁链回扣动画。 */
   public void onAscensionPacket(int casterId, String fromForm, String toForm, boolean fastPace) {
      int fromB = formToBucket(fromForm);
      int toB = formToBucket(toForm);
      this.startTransitionForCaster(casterId, fromB, toB, fastPace, false);
   }

   private void startTransitionForCaster(int casterId, int fromBucket, int toBucket, boolean fastPace, boolean debugHold) {
      float now = EngineClock.renderTimeSeconds();
      float duration = resolveDuration(fromBucket, toBucket, fastPace);
      // 同步激活对应手持槽位的第一人称与第三人称实体键，防止视角切换断流且不误触另一只手
      int[] keys = resolveCasterKeys(casterId);
      for (int key : keys) {
         SlotEntry entry = this.getOrCreateSlot(key, now);
         entry.animFromBucket = fromBucket;
         entry.animToBucket = toBucket;
         entry.lastFormBucket = toBucket;
         entry.animStartSec = now;
         entry.animDurationSec = duration;
         entry.animActive = true;
         entry.animAuthoritative = true;
         entry.animDebugHold = debugHold;
      }
   }

   /** 匹配服务端 heldNightfallDragon 优先级（主手优先，否则副手），仅触发实际切换的那一只手。 */
   private static int[] resolveCasterKeys(int casterId) {
      Minecraft mc = Minecraft.getInstance();
      boolean useOffhand = false;
      if (mc != null && mc.level != null) {
         Entity ent = mc.level.getEntity(casterId);
         if (ent instanceof LivingEntity living) {
            boolean mainIsNf = NightfallDragonItemSupport.isNightfallDragon(living.getMainHandItem());
            boolean offIsNf = NightfallDragonItemSupport.isNightfallDragon(living.getOffhandItem());
            if (!mainIsNf && offIsNf) {
               useOffhand = true;
            }
         }
      }
      int handBit = useOffhand ? 2 : 1;
      if (mc != null && mc.player != null && mc.player.getId() == casterId) {
         int fpKey = useOffhand ? 0x4E460002 : 0x4E460001;
         return new int[]{fpKey, (casterId << 3) | handBit};
      }
      return new int[]{(casterId << 3) | handBit};
   }

   private static float resolveDuration(int fromB, int toB, boolean fastPace) {
      if (fastPace) {
         return 0.45F;
      }
      if (fromB == 0 && toB == 1) {
         return 1.25F;
      }
      if (fromB == 1 && toB == 2) {
         return 1.15F;
      }
      return 1.10F;
   }

   public static int formToBucket(String form) {
      if (NightfallDragonDefinitions.FORM_FINAL.equals(form)) {
         return 2;
      }
      return NightfallDragonDefinitions.FORM_AWAKENED.equals(form) ? 1 : 0;
   }

   public static int stackFormBucket(ItemStack stack) {
      return formToBucket(NightfallDragonDefinitions.getForm(stack));
   }

   public static float bucketToForm01(int bucket) {
      return bucket <= 0 ? 0.0F : (bucket == 1 ? 0.5F : 1.0F);
   }

   public static float bucketToTargetLift(int bucket) {
      return bucket <= 0 ? LIFT_SEALED : (bucket == 1 ? LIFT_AWAKENED : LIFT_FINAL);
   }

   /**
    * 计算某把刀在当前帧的渲染态。
    *
    * @param stackKey 稳定槽位键（按持有者+槽位隔离）
    * @param stack 目标魔龙刀物品栈
    * @param allowSpineLift 是否允许逆鳞外推（合刀/背刀/刀挂台传入 {@code false} 防穿鞘）
    * @param owner 可选持有实体（用于读取挥刀动量）
    */
   public RenderState sample(int stackKey, ItemStack stack, boolean allowSpineLift, @Nullable LivingEntity owner) {
      float now = EngineClock.renderTimeSeconds();
      int targetBucket = this.debugFormOverride >= 0 ? this.debugFormOverride : stackFormBucket(stack);
      SlotEntry entry = this.getOrCreateSlot(stackKey, now);
      entry.lastSeenSec = now;

      // 区分权威网络/调试过渡与被动 NBT 观测：等待原版槽位同步到达期间不反向覆盖 Z 键演出
      if (entry.lastFormBucket < 0) {
         entry.lastFormBucket = targetBucket;
         entry.animToBucket = targetBucket;
         entry.animFromBucket = targetBucket;
      } else if (entry.animActive && entry.animAuthoritative) {
         if (entry.animDebugHold) {
            // 调试动画完整播完后再与物品真实形态对齐，不因 NBT 未变而回弹
         } else if (targetBucket == entry.animFromBucket || targetBucket == entry.animToBucket) {
            // 仍为旧态（等待原版 NBT 同步）或新态已到达，均保持当前权威过渡连续播放
            entry.lastFormBucket = entry.animToBucket;
         } else {
            // 出现第三种意外形态时才切换到新目标
            entry.animFromBucket = entry.animToBucket;
            entry.animToBucket = targetBucket;
            entry.lastFormBucket = targetBucket;
            entry.animStartSec = now;
            entry.animDurationSec = resolveDuration(entry.animFromBucket, entry.animToBucket, true);
            entry.animAuthoritative = false;
            entry.animDebugHold = false;
         }
      } else if (entry.lastFormBucket != targetBucket) {
         entry.animFromBucket = entry.lastFormBucket;
         entry.animToBucket = targetBucket;
         entry.lastFormBucket = targetBucket;
         entry.animStartSec = now;
         entry.animDurationSec = resolveDuration(entry.animFromBucket, entry.animToBucket, true);
         entry.animActive = true;
         entry.animAuthoritative = false;
         entry.animDebugHold = false;
      }

      // 更新挥刀动量（帧率无关衰减）
      float dt = Float.isNaN(entry.lastUpdateSec) ? 0.0F : Mth.clamp(now - entry.lastUpdateSec, 0.0F, 0.1F);
      entry.lastUpdateSec = now;
      float swingSample = (owner != null) ? owner.attackAnim : 0.0F;
      float targetMom = swingSample > 0.01F ? Mth.clamp(Mth.sin(swingSample * Mth.PI), 0.0F, 1.0F) : 0.0F;
      if (targetMom > entry.swingMomentum) {
         entry.swingMomentum = targetMom;
      } else if (dt > 0.0F) {
         entry.swingMomentum = Math.max(0.0F, entry.swingMomentum - dt * 2.4F);
      }

      RenderState out = this.scratch;
      out.swingMomentum = entry.swingMomentum;

      if (entry.animActive) {
         float elapsed = Math.max(0.0F, now - entry.animStartSec);
         float t = Mth.clamp(elapsed / Math.max(entry.animDurationSec, 0.15F), 0.0F, 1.0F);
         if (t >= 1.0F) {
            entry.animActive = false;
            entry.animAuthoritative = false;
            entry.animDebugHold = false;
            entry.lastFormBucket = targetBucket;
            out.formBucket = targetBucket;
            fillStaticState(out, targetBucket, allowSpineLift);
         } else {
            out.formBucket = entry.animToBucket;
            fillTransitionState(out, entry.animFromBucket, entry.animToBucket, t, allowSpineLift);
         }
      } else {
         out.formBucket = targetBucket;
         fillStaticState(out, targetBucket, allowSpineLift);
      }

      if (this.slots.size() > MAX_SLOTS) {
         this.pruneStale(now);
      }
      return out;
   }

   /** 为纯 GUI 静态图标与背包人物立绘采样（独立于世界槽位，互不串色）。 */
   public RenderState sampleGuiStatic(ItemStack stack) {
      int bucket = this.debugFormOverride >= 0 ? this.debugFormOverride : stackFormBucket(stack);
      RenderState out = this.scratch;
      out.formBucket = bucket;
      out.swingMomentum = 0.0F;
      fillStaticState(out, bucket, false);
      return out;
   }

   private static void fillStaticState(RenderState out, int bucket, boolean allowSpineLift) {
      out.formProgress = bucketToForm01(bucket);
      float lift = allowSpineLift ? bucketToTargetLift(bucket) : 0.0F;
      for (int i = 0; i < NightfallBladeAnchors.SPINE_COUNT; i++) {
         out.spineLifts[i] = lift;
      }
      out.spineLiftNorm = allowSpineLift ? Mth.clamp(Math.abs(lift) / Math.abs(LIFT_FINAL), 0.0F, 1.0F) : 0.0F;
      out.chainBurst01 = 0.0F;
      out.chainHeat01 = 0.0F;
      out.showChains = (bucket == 0);
      out.pulseEnergy = 0.0F;
   }

   private static void fillTransitionState(RenderState out, int fromB, int toB, float t, boolean allowSpineLift) {
      float from01 = bucketToForm01(fromB);
      float to01 = bucketToForm01(toB);
      float smoothT = t * t * (3.0F - 2.0F * t);
      out.formProgress = Mth.lerp(smoothT, from01, to01);
      out.pulseEnergy = Mth.sin(t * Mth.PI);

      float fromLift = allowSpineLift ? bucketToTargetLift(fromB) : 0.0F;
      float toLift = allowSpineLift ? bucketToTargetLift(toB) : 0.0F;
      boolean reverseWave = (toB < fromB);
      float maxAbsLift = 0.0F;
      for (int i = 0; i < NightfallBladeAnchors.SPINE_COUNT; i++) {
         float frac = i / (float)(NightfallBladeAnchors.SPINE_COUNT - 1);
         float waveOrder = reverseWave ? (1.0F - frac) : frac;
         float delay = 0.08F + waveOrder * 0.34F;
         float segT = Mth.clamp((t - delay) / 0.54F, 0.0F, 1.0F);
         // 轻度过冲后回落目标高度，模拟逆鳞机械弹出
         float eased = segT * segT * (3.0F - 2.0F * segT);
         float overshoot = allowSpineLift && !reverseWave ? (Mth.sin(segT * Mth.PI) * 0.22F * Math.signum(toLift - fromLift)) : 0.0F;
         float lift = Mth.lerp(eased, fromLift, toLift) + overshoot;
         out.spineLifts[i] = allowSpineLift ? lift : 0.0F;
         maxAbsLift = Math.max(maxAbsLift, Math.abs(out.spineLifts[i]));
      }
      out.spineLiftNorm = allowSpineLift ? Mth.clamp(maxAbsLift / Math.abs(LIFT_FINAL), 0.0F, 1.0F) : 0.0F;

      if (fromB == 0 && toB != 0) {
         // 崩锁出渊：前 18% 锻铁烧灼，随后 24 枚锁链沿外法线与切向崩断飞散
         out.showChains = t < 0.96F;
         out.chainBurst01 = t;
         out.chainHeat01 = (t < 0.22F)
            ? Mth.clamp(t / 0.16F, 0.0F, 1.0F)
            : Mth.clamp(1.0F - (t - 0.22F) / 0.55F, 0.0F, 1.0F);
      } else if (fromB != 0 && toB == 0) {
         // 镇狱囚龙：锁链由外向内反向收拢扣合于刀肩护甲
         out.showChains = t > 0.08F;
         out.chainBurst01 = Mth.clamp(1.0F - (t - 0.08F) / 0.84F, 0.0F, 1.0F);
         out.chainHeat01 = Mth.clamp(Mth.sin(t * Mth.PI) * 0.45F, 0.0F, 0.45F);
      } else {
         out.showChains = (toB == 0);
         out.chainBurst01 = 0.0F;
         out.chainHeat01 = 0.0F;
      }
   }

   private SlotEntry getOrCreateSlot(int key, float now) {
      SlotEntry entry = this.slots.get(key);
      if (entry == null) {
         entry = new SlotEntry();
         entry.lastSeenSec = now;
         this.slots.put(key, entry);
      }
      return entry;
   }

   private void pruneStale(float now) {
      Iterator<Map.Entry<Integer, SlotEntry>> it = this.slots.entrySet().iterator();
      while (it.hasNext() && this.slots.size() > MAX_SLOTS / 2) {
         Map.Entry<Integer, SlotEntry> e = it.next();
         if (!e.getValue().animActive && (now - e.getValue().lastSeenSec) > STALE_TIMEOUT_SEC) {
            it.remove();
         }
      }
   }

   /** 为刀体实例生成稳定槽位键，显式隔离主手、副手与快捷栏 0 号槽待机背刀，避免碰撞串台。 */
   public static int resolveStableStackKey(ItemStack stack, boolean isFirstPerson, @Nullable Entity repEntity) {
      Minecraft mc = Minecraft.getInstance();
      if (isFirstPerson) {
         if (mc != null && mc.player != null) {
            if (stack == mc.player.getMainHandItem()) {
               return 0x4E460001;
            }
            if (stack == mc.player.getOffhandItem()) {
               return 0x4E460002;
            }
            if (stack == mc.player.getInventory().getItem(0)) {
               return 0x4E460003;
            }
         }
         return System.identityHashCode(stack) | 0x40000000;
      }
      if (repEntity != null) {
         return (repEntity.getId() << 3) | 5;
      }
      if (mc != null && mc.level != null) {
         for (var player : mc.level.players()) {
            if (player == null) {
               continue;
            }
            if (stack == player.getMainHandItem()) {
               return (player.getId() << 3) | 1;
            }
            if (stack == player.getOffhandItem()) {
               return (player.getId() << 3) | 2;
            }
            if (stack == player.getInventory().getItem(0)) {
               return (player.getId() << 3) | 3;
            }
         }
      }
      return System.identityHashCode(stack) | 0x40000000;
   }
}
