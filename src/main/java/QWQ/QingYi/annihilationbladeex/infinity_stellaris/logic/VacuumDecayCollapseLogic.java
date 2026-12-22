package QWQ.QingYi.annihilationbladeex.infinity_stellaris.logic;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.TerminusLogic;
import QWQ.QingYi.annihilationbladeex.common.EntitySuspensionManager;
import QWQ.QingYi.annihilationbladeex.common.ServerTickScheduler;
import QWQ.QingYi.annihilationbladeex.common.SlashBladeStateSupport;
import QWQ.QingYi.annihilationbladeex.common.SlashBladeTargeting;
import QWQ.QingYi.annihilationbladeex.common.SpecialEffectSupport;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.InfinityStellarisDefinitions;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationbladeex.registry.ModSlashArts;
import QWQ.QingYi.annihilationbladeex.render.FxSustained;
import QWQ.QingYi.annihilationbladeex.render.FxTypes;
import QWQ.QingYi.annihilationbladeex.render.network.FxEventPacket;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.pattern.SevenStarPattern;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * SA · 真空衰变·坍缩（Vacuum Decay Collapse）服务端权威波次核心逻辑。
 * <p>
 * <ul>
 *   <li>支持 SA 独立移植至任意未破损/未封印拔刀剑；</li>
 *   <li>全参数接入 {@code ModConfig.COMMON.infinityStellaris.vacuumDecay}（默认 184 tick = 9.2 s、射程 160 格与视距对齐、{@code clear_drops = false}）；</li>
 *   <li>与客户端共用 {@link SevenStarPattern} 种子与时间轴：28t 引力抬升 → 44~96t 精确 14 波七星点名（暂缓提前热寂保留终幕高潮）→ 96~116t 天穹黑洞脱轨坠落（100t 临界捏压向心牵引，116t 坠地重压）→ 116~129t 接地过载暴涨与极速重力内爆坍缩 → 129~134t 呼吸拍静默 → 134t 全场同步超新星热寂清算；</li>
 *   <li>玩家死亡、离界或跨维度立即终止结界、释放悬停持锁并停止持续特效；过渡期通过 {@code intParam} 打包终幕拍点与 {@code visualScale} 对齐 {@link FxTypes#VACUUM_DECAY}，切至 {@link FxTypes#STELLARIS_VACUUM_COLLAPSE}。</li>
 * </ul>
 */
@EventBusSubscriber(modid = "annihilationbladeex")
public final class VacuumDecayCollapseLogic {
   private static final String NO_DROPS_TAG = "AnnihilationBladeAbsoluteAnnihilationNoDrops";
   private static final double ZONE_HEIGHT = 64.0;
   private static final int LEGACY_BOLTS_PER_TICK = 10;
   private static final int CUTSCENE_SKIP_GRACE_TICKS = 5;

   private static final Map<UUID, Long> COOLDOWNS = new HashMap<>();
   private static final Map<UUID, AnnihilationZone> ACTIVE_ZONES = new HashMap<>();
   private static final Set<UUID> INTERNAL_DAMAGE = new HashSet<>();

   private VacuumDecayCollapseLogic() {
   }

   public static boolean isInternalDamage(LivingEntity target) {
      return target != null && INTERNAL_DAMAGE.contains(target.getUUID());
   }

   public static void clearPlayer(UUID playerId) {
      if (playerId != null) {
         COOLDOWNS.remove(playerId);
         AnnihilationZone active = ACTIVE_ZONES.remove(playerId);
         if (active != null) {
            abortZone(active);
         }
      }
   }

   /**
    * 施法者按 ESC 跳过过场：仅允许本人会话将时间轴快进至终幕清算前 {@value #CUTSCENE_SKIP_GRACE_TICKS} tick（5t = 0.25s 缓冲），
    * 静默冻结并剥离增益/护盾后正常走 546t 预抓拍与 550t 最终热寂清算及余韵交接。
    */
   public static void skipCutscene(ServerPlayer player) {
      if (player == null) {
         return;
      }
      AnnihilationZone zone = ACTIVE_ZONES.get(player.getUUID());
      if (zone == null || zone.cutsceneSkipped || !zone.player.isAlive() || zone.player.isRemoved() || zone.player.level() != zone.level) {
         return;
      }
      int targetAge = SevenStarPattern.TICK_FINAL_RECKONING - CUTSCENE_SKIP_GRACE_TICKS;
      if (zone.age >= targetAge) {
         return;
      }
      zone.cutsceneSkipped = true;
      zone.age = targetAge;
      pinchAndFreezeSilently(zone);
      FxSustained.fastForward(zone.fxHandle, targetAge);
   }

   private static void pinchAndFreezeSilently(AnnihilationZone zone) {
      String token = pinchTokenOf(zone.player.getUUID());
      for (LivingEntity target : findTargets(zone)) {
         target.removeAllEffects();
         target.setAbsorptionAmount(0.0F);
         target.invulnerableTime = 0;
         EntitySuspensionManager.acquire(target, token, true, true);
         zone.pinchedTargets.add(target.getUUID());
         target.setDeltaMovement(Vec3.ZERO);
         target.fallDistance = 0.0F;
         target.hasImpulse = true;
         target.hurtMarked = true;
      }
   }

   public static void clearAll() {
      for (AnnihilationZone zone : ACTIVE_ZONES.values()) {
         releasePinchedTargets(zone);
      }
      COOLDOWNS.clear();
      ACTIVE_ZONES.clear();
      INTERNAL_DAMAGE.clear();
   }

   public static void prepareCast(Player player) {
      ItemStack blade = InfinityStellarisItemSupport.heldInfinityStellaris(player);
      if (!blade.isEmpty()) {
         InfinityStellarisDefinitions.ensureStats(blade, player.level());
      }
   }

   public static void unleash(Player player) {
      if (!(player.level() instanceof ServerLevel level)) {
         return;
      }

      ModConfig.VacuumDecayConfig config = ModConfig.COMMON.infinityStellaris.vacuumDecay;
      if (!config.enabled.getValue()) {
         return;
      }

      ItemStack saBlade = InfinityStellarisItemSupport.findHeldActiveSlashArtBlade(player, ModSlashArts.VACUUM_DECAY_COLLAPSE.getId());
      if (saBlade.isEmpty()) {
         return;
      }

      UUID playerId = player.getUUID();
      if (ACTIVE_ZONES.containsKey(playerId)) {
         return;
      }
      long gameTime = level.getGameTime();
      int cooldownTicks = Math.max(0, config.cooldownTicks.getValue());
      if (!SpecialEffectSupport.tryStartCooldown(COOLDOWNS, player, gameTime, cooldownTicks)) {
         long last = COOLDOWNS.getOrDefault(playerId, gameTime);
         long remainTicks = Math.max(1L, cooldownTicks - (gameTime - last));
         double remainSec = Math.ceil(remainTicks / 2.0) / 10.0;
         player.displayClientMessage(
            Component.translatable("message.annihilationbladeex.vacuum_decay_cooldown", String.format(java.util.Locale.ROOT, "%.1f", remainSec)),
            true
         );
         return;
      }

      double castRange = Math.max(16.0, config.castRange.getValue());
      double zoneRadius = Math.max(16.0, config.zoneRadius.getValue());
      // 兼容旧存档 common.json 残留的 184 配置值，强制保底新权威总轴 330t 避免过场未播完或终幕被腰斩
      int durationTicks = Math.max(SevenStarPattern.DEFAULT_DURATION, config.durationTicks.getValue());
      boolean clearDrops = config.clearDrops.getValue();
      float visualScale = (float) Mth.clamp(config.visualScale.getValue(), 0.25, 2.0);
      float basePanel = SlashBladeStateSupport.state(saBlade)
         .map(ISlashBladeState::getBaseAttackModifier)
         .filter(val -> val > 0.0F)
         .orElse(InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);

      long seed = player.getRandom().nextLong();
      Vec3 center = findCastCenter(level, player, castRange);
      playZoneOpening(level, center);
      int fxHandle = startZoneFx(level, player, center, zoneRadius, castRange, durationTicks, visualScale, seed);

      AnnihilationZone zone = new AnnihilationZone(
         level, player, center, zoneRadius, durationTicks, clearDrops, visualScale, basePanel, fxHandle, seed
      );
      ACTIVE_ZONES.put(playerId, zone);
      tickZone(zone);
   }

   @SubscribeEvent
   public static void onLivingDrops(LivingDropsEvent event) {
      if (event.getEntity().getPersistentData().getBoolean(NO_DROPS_TAG)) {
         event.getDrops().clear();
      }
   }

   @SubscribeEvent
   public static void onLivingExperienceDrop(LivingExperienceDropEvent event) {
      if (event.getEntity().getPersistentData().getBoolean(NO_DROPS_TAG)) {
         event.setDroppedExperience(0);
      }
   }

   private static Vec3 findCastCenter(ServerLevel level, Player player, double castRange) {
      Vec3 start = player.getEyePosition();
      Vec3 look = player.getLookAngle();
      Vec3 end = start.add(look.scale(castRange));
      boolean underNetherRoof = level.dimensionType().hasCeiling() && player.getY() < 124.0;

      BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
      if (hit.getType() == HitResult.Type.BLOCK) {
         BlockPos pos = hit.getBlockPos();
         Vec3 c = Vec3.atCenterOf(pos);
         return underNetherRoof && c.y > 122.0 ? new Vec3(c.x, 122.0, c.z) : c;
      }

      // 朝向天空或超远无方块时，先向下贴合真实战场地面，避免结界中心悬在半空导致地表遥测与伤害落空
      Vec3 forward = start.add(look.scale(Math.min(64.0, castRange)));
      double probeBottom = Math.max(level.getMinBuildHeight() + 1.0, forward.y - 96.0);
      BlockHitResult ground = level.clip(new ClipContext(
         forward,
         new Vec3(forward.x, probeBottom, forward.z),
         ClipContext.Block.COLLIDER,
         ClipContext.Fluid.NONE,
         player
      ));
      if (ground.getType() == HitResult.Type.BLOCK) {
         Vec3 loc = ground.getLocation().add(0.0, 0.5, 0.0);
         return underNetherRoof && loc.y > 122.0 ? new Vec3(loc.x, 122.0, loc.z) : loc;
      }
      double clampedY = Mth.clamp(forward.y, player.getY() - 8.0, player.getY() + 12.0);
      if (underNetherRoof) {
         clampedY = Math.min(clampedY, 122.0);
      }
      return new Vec3(forward.x, clampedY, forward.z);
   }

   private static void tickZone(AnnihilationZone zone) {
      UUID playerId = zone.player.getUUID();
      if (ACTIVE_ZONES.get(playerId) != zone) {
         return;
      }
      if (!zone.player.isAlive() || zone.player.isRemoved() || zone.player.level() != zone.level) {
         ACTIVE_ZONES.remove(playerId, zone);
         abortZone(zone);
         return;
      }

      if (zone.age == SevenStarPattern.TICK_GRAVITY_LIFT) {
         executeGravityLift(zone);
      }

      if (zone.age == SevenStarPattern.TICK_PRELUDE_PULSE_1
         || zone.age == SevenStarPattern.TICK_PRELUDE_PULSE_2
         || zone.age == SevenStarPattern.TICK_PRELUDE_PULSE_3) {
         executePreludeTidalPull(zone);
      }

      int waveIndex = SevenStarPattern.volleyWaveIndex(zone.age);
      if (waveIndex >= 0) {
         executeStarVolleyWave(zone, waveIndex);
      }

      if (zone.age == SevenStarPattern.TICK_CRITICAL_PINCH) {
         executeCriticalPinch(zone);
      }

      if (zone.age == SevenStarPattern.TICK_PLUNGE_IMPACT) {
         executePlungeImpact(zone);
      }

      // 100..133t 临界悬停与向心坍缩期：坠落与内爆阶段持续向爆心收敛，129~133t 死寂拍完全定格
      if (zone.age > SevenStarPattern.TICK_CRITICAL_PINCH && zone.age < SevenStarPattern.TICK_FINAL_RECKONING) {
         maintainCriticalSuspension(zone);
      }

      if (zone.age == SevenStarPattern.TICK_SHATTER_PRECAPTURE) {
         broadcastShatterPrecapture(zone);
      }

      if (zone.age == SevenStarPattern.TICK_FINAL_RECKONING) {
         releasePinchedTargets(zone);
         executeFinalReckoning(zone);
      }

      playZonePulse(zone.level, zone.center, zone.age);
      zone.age++;

      if (zone.age < zone.durationTicks) {
         ServerTickScheduler.schedule(1, () -> tickZone(zone));
      } else {
         releasePinchedTargets(zone);
         ACTIVE_ZONES.remove(playerId, zone);
      }
   }

   /** 第 28 tick：潮汐引力抬升，令区域内敌群失重离地。 */
   private static void executeGravityLift(AnnihilationZone zone) {
      for (LivingEntity target : findTargets(zone)) {
         Vec3 velocity = target.getDeltaMovement();
         target.setDeltaMovement(velocity.x * 0.25, Math.max(0.42, velocity.y + 0.42), velocity.z * 0.25);
         target.hasImpulse = true;
         target.hurtMarked = true;
      }
   }

   /** 过场蓄能期（64/104/146t）：温和向心潮汐牵引，阻止敌群逃出结界并维持旁观者实景威压。 */
   private static void executePreludeTidalPull(AnnihilationZone zone) {
      Vec3 pullFocus = zone.center.add(0.0, 3.2, 0.0);
      for (LivingEntity target : findTargets(zone)) {
         SpecialEffectSupport.pullToward(target, pullFocus, 0.36);
         Vec3 v = target.getDeltaMovement();
         target.setDeltaMovement(v.x, Math.max(v.y, 0.22), v.z);
         target.fallDistance = 0.0F;
         target.hasImpulse = true;
         target.hurtMarked = true;
      }
   }

   /**
    * 第 44~96 tick（每 4 tick 一波，精确 14 波）：基于 {@link SevenStarPattern} 共享种子的七星定点打击。
    * <p>
    * 仅打击当发星矢落点附近与轮巡点名目标，并暂缓提前热寂处决（压低至临界 1 HP 且熵增最多叠至满层前 1 层），
    * 把全场集体热寂晶化爆碎完整保留到 117~122t 呼吸拍后的第 122 tick 终幕瞬间。
    */
   private static void executeStarVolleyWave(AnnihilationZone zone, int waveIndex) {
      Vec3 spearPos = SevenStarPattern.waveImpactPos(zone.seed, waveIndex, zone.center, zone.zoneRadius);
      // 14 波精确落点空间混音（无怪空地同样保有星矢贯地雷鸣与晶体清脆层次，音量克制防爆音）
      zone.level.playSound(
         null, spearPos.x, spearPos.y + 1.5, spearPos.z,
         SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS,
         1.65F, 0.84F + (waveIndex % SevenStarPattern.STAR_COUNT) * 0.065F
      );
      zone.level.playSound(
         null, spearPos.x, spearPos.y + 1.5, spearPos.z,
         SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS,
         1.15F, 1.32F + (waveIndex / SevenStarPattern.STAR_COUNT) * 0.18F
      );

      List<LivingEntity> allTargets = findTargets(zone);
      if (allTargets.isEmpty()) {
         return;
      }

      double impactRadius = Math.max(10.0, zone.zoneRadius * 0.25);
      double impactRadiusSqr = impactRadius * impactRadius;

      Set<LivingEntity> struck = new HashSet<>();
      for (LivingEntity candidate : allTargets) {
         double dx = candidate.getX() - spearPos.x;
         double dz = candidate.getZ() - spearPos.z;
         if (dx * dx + dz * dz <= impactRadiusSqr) {
            struck.add(candidate);
         }
      }
      // 轮巡额外点名 1 名区域内目标，确保星矢落点偏移时仍有明确打击反馈
      struck.add(allTargets.get(waveIndex % allTargets.size()));

      DamageSource source = zone.level.damageSources().indirectMagic(zone.player, zone.player);
      for (LivingEntity target : struck) {
         if (!target.isAlive()) {
            continue;
         }
         UUID id = target.getUUID();
         float rawDamage = zone.basePanel * 0.85F + target.getMaxHealth() * 0.06F;
         // 保留至少 1.0F 临界血量，防止首波清光导致死寂与终幕爆裂演给空气看
         float clampedDamage = Math.min(rawDamage, Math.max(0.0F, target.getHealth() - 1.0F));
         if (clampedDamage > 0.05F) {
            target.invulnerableTime = 0;
            INTERNAL_DAMAGE.add(id);
            try {
               target.hurt(source, clampedDamage);
            } finally {
               INTERNAL_DAMAGE.remove(id);
            }
         } else {
            // 已处于临界残血：轻抬起并同步受击反馈，维持高潮张力
            target.setDeltaMovement(target.getDeltaMovement().x * 0.4, Math.max(0.18, target.getDeltaMovement().y), target.getDeltaMovement().z * 0.4);
            target.hurtMarked = true;
         }

         if (target.isAlive()) {
            EntropyDissolutionLogic.applyMarksDeferred(zone.level, zone.player, target, 1);
         }
      }
   }

   /** 第 100 tick：黑洞坠落中途发动视界临界捏压，剥离增益与吸收盾、清无敌帧并向坠落中心牵引悬停。 */
   private static void executeCriticalPinch(AnnihilationZone zone) {
      zone.level.playSound(null, zone.center.x, zone.center.y, zone.center.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2.2F, 0.52F);
      String token = pinchTokenOf(zone.player.getUUID());
      for (LivingEntity target : findTargets(zone)) {
         target.removeAllEffects();
         target.setAbsorptionAmount(0.0F);
         target.invulnerableTime = 0;
         EntitySuspensionManager.acquire(target, token, true, true);
         zone.pinchedTargets.add(target.getUUID());
         SpecialEffectSupport.pullToward(target, zone.center.add(0.0, 2.5, 0.0), 0.78);
      }
   }

   /** 第 116 tick：天穹黑洞轰然坠地，同步播放坠地重击音效并将结界敌群强力压向地面爆心。 */
   private static void executePlungeImpact(AnnihilationZone zone) {
      zone.level.playSound(null, zone.center.x, zone.center.y, zone.center.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 3.2F, 0.42F);
      zone.level.playSound(null, zone.center.x, zone.center.y, zone.center.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2.8F, 0.48F);
      String token = pinchTokenOf(zone.player.getUUID());
      Vec3 crushCore = zone.center.add(0.0, 2.0, 0.0);
      for (LivingEntity target : findTargets(zone)) {
         if (zone.pinchedTargets.add(target.getUUID())) {
            target.removeAllEffects();
            target.setAbsorptionAmount(0.0F);
            EntitySuspensionManager.acquire(target, token, true, true);
         }
         target.invulnerableTime = 0;
         SpecialEffectSupport.pullToward(target, crushCore, 1.05);
      }
   }

   private static void maintainCriticalSuspension(AnnihilationZone zone) {
      if (zone.pinchedTargets.isEmpty()) {
         return;
      }
      // 129~133t 呼吸拍内完全定格，强化绝对死寂；116~128t 过载内爆期持续向地面爆心强力吸聚
      boolean silenceFreeze = zone.age >= SevenStarPattern.TICK_SILENCE_START;
      boolean imploding = zone.age >= SevenStarPattern.TICK_PLUNGE_IMPACT && !silenceFreeze;
      Vec3 crushCore = zone.center.add(0.0, 2.2, 0.0);
      for (UUID targetId : zone.pinchedTargets) {
         LivingEntity target = SpecialEffectSupport.findLivingEntity(zone.level, targetId);
         if (target != null && target.isAlive()) {
            if (silenceFreeze) {
               target.setDeltaMovement(Vec3.ZERO);
            } else if (imploding) {
               Vec3 delta = crushCore.subtract(target.position());
               double dist = delta.length();
               if (dist > 1.2) {
                  double pull = zone.age >= SevenStarPattern.TICK_IMPLOSION_START ? 0.42 : 0.22;
                  target.setDeltaMovement(delta.scale(Math.min(1.1, pull / Math.max(dist, 0.5)) * Math.min(dist, 4.5)));
               } else {
                  target.setDeltaMovement(target.getDeltaMovement().scale(0.35));
               }
            } else {
               Vec3 v = target.getDeltaMovement();
               target.setDeltaMovement(new Vec3(v.x * 0.72, v.y * 0.72 + 0.015, v.z * 0.72));
            }
            target.fallDistance = 0.0F;
            target.hasImpulse = true;
            target.hurtMarked = true;
         }
      }
   }

   /** 第 134 tick：超新星坍缩终幕最终清算；服务端仅发清脆光速碎裂音，重磅音速延迟重力轰鸣由各客户端 VacuumCollapseFx 按物理光声时差精准演播。 */
   private static void executeFinalReckoning(AnnihilationZone zone) {
      zone.level.playSound(null, zone.center.x, zone.center.y + 2.0, zone.center.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.85F, 0.78F);
      for (LivingEntity target : findTargets(zone)) {
         if (zone.clearDrops) {
            target.getPersistentData().putBoolean(NO_DROPS_TAG, true);
         }
         // playHeatDeathFx = false 避免重复派发 24 个单体小热寂泡与爆音，完整保留斩杀/Boss 死亡保护/掉落与非 Boss 瞬间去红尸
         EntropyDissolutionLogic.executeFinal(target, zone.player, false);
      }
   }

   private static void abortZone(AnnihilationZone zone) {
      releasePinchedTargets(zone);
      FxSustained.stop(zone.fxHandle);
   }

   private static void releasePinchedTargets(AnnihilationZone zone) {
      if (zone.pinchedTargets.isEmpty()) {
         return;
      }
      String token = pinchTokenOf(zone.player.getUUID());
      MinecraftServer server = zone.level.getServer();
      for (UUID targetId : zone.pinchedTargets) {
         LivingEntity resolved = SpecialEffectSupport.findLivingEntity(zone.level, targetId);
         if (resolved == null && server != null) {
            for (ServerLevel other : server.getAllLevels()) {
               resolved = SpecialEffectSupport.findLivingEntity(other, targetId);
               if (resolved != null) {
                  break;
               }
            }
         }
         EntitySuspensionManager.release(targetId, resolved, token);
      }
      zone.pinchedTargets.clear();
   }

   private static String pinchTokenOf(UUID playerId) {
      return "vacuum_decay_pinch:" + playerId;
   }

   private static List<LivingEntity> findTargets(AnnihilationZone zone) {
      double radiusSqr = zone.zoneRadius * zone.zoneRadius;
      AABB killBox = AABB.ofSize(zone.center, zone.zoneRadius * 2.0, ZONE_HEIGHT, zone.zoneRadius * 2.0);
      return zone.level.getEntitiesOfClass(LivingEntity.class, killBox, entity -> {
         if (!SlashBladeTargeting.canAttack(zone.player, entity)) {
            return false;
         }
         double dx = entity.getX() - zone.center.x;
         double dz = entity.getZ() - zone.center.z;
         return dx * dx + dz * dz <= radiusSqr;
      });
   }

   private static void playZoneOpening(ServerLevel level, Vec3 center) {
      // 夺夜开天深空共鸣（清晰层次不糊闷，全音量 <= 3.5F）
      level.playSound(null, center.x, center.y + 4.0, center.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2.4F, 0.58F);
      level.playSound(null, center.x, center.y + 2.0, center.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 2.6F, 0.38F);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.9F, 0.52F);
   }

   private static void playZonePulse(ServerLevel level, Vec3 center, int age) {
      // 七幕权威空间混音拍点（129~133t 绝对死寂期严格零发声，让位给客户端 5t 呼吸拍压音）
      if (age == 12) {
         // 成核奇点高音晶鸣
         level.playSound(null, center.x, center.y + 2.5, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 2.2F, 1.48F);
      } else if (age == SevenStarPattern.TICK_A2_START) {
         // 6 波长薄膜真空相变泡爆开
         level.playSound(null, center.x, center.y + 2.5, center.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.9F, 0.56F);
      } else if (age == SevenStarPattern.TICK_GRAVITY_LIFT) {
         // 史瓦西黑洞撕裂诞生
         level.playSound(null, center.x, center.y + 18.0, center.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 2.8F, 0.50F);
         level.playSound(null, center.x, center.y + 12.0, center.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 2.0F, 0.65F);
      } else if (age == SevenStarPattern.TICK_PRELUDE_PULSE_1
         || age == SevenStarPattern.TICK_PRELUDE_PULSE_2
         || age == SevenStarPattern.TICK_PRELUDE_PULSE_3) {
         // 过场蓄能期：天穹黑洞成长潮汐脉动（仅旁观者与未进过场玩家可闻，施法者处于声画隔离态）
         float pitch = age == SevenStarPattern.TICK_PRELUDE_PULSE_1 ? 0.58F
            : (age == SevenStarPattern.TICK_PRELUDE_PULSE_2 ? 0.68F : 0.80F);
         level.playSound(null, center.x, center.y + 16.0, center.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.8F, pitch);
         level.playSound(null, center.x, center.y + 4.0, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.5F, pitch + 0.45F);
      } else if (age == SevenStarPattern.TICK_IMPLOSION_START) {
         // 124t 真空倒吸交由客户端 AudioEngine 精准演播并于 129.0t 硬切截断，服务端不再叠加无法硬切的长尾音
         level.playSound(null, center.x, center.y + 2.4, center.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.15F, 0.54F);
      } else if (age == SevenStarPattern.TICK_REDRAW_START) {
         // 160t 6 波长棱镜现实重绘治愈回响
         level.playSound(null, center.x, center.y + 3.0, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 2.4F, 1.15F);
         level.playSound(null, center.x, center.y + 3.0, center.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.6F, 1.28F);
      }
   }

   @SuppressWarnings("deprecation")
   private static int startZoneFx(
      ServerLevel level,
      Player player,
      Vec3 center,
      double zoneRadius,
      double castRange,
      int durationTicks,
      float visualScale,
      long seed
   ) {
      // 确保 FxSustained.viewRange >= 328m（VIEW_MARGIN=192m + scale>=136m），令 320m+ 远景旁观者同样观测远景天际特效与音速延迟轰鸣
      float heightParam = (float) Math.max(ZONE_HEIGHT, Math.max(136.0, Math.max(zoneRadius * 2.2, castRange - 120.0)));
      int packed = SevenStarPattern.packIntParam(LEGACY_BOLTS_PER_TICK, visualScale, SevenStarPattern.TICK_FINAL_RECKONING);
      return FxSustained.start(level, new FxEventPacket(
         FxTypes.STELLARIS_VACUUM_COLLAPSE,
         center,
         player.getLookAngle(),
         (float) zoneRadius,
         heightParam,
         packed,
         seed,
         player.getId(),
         new int[0]), durationTicks);
   }

   /**
    * 第 130 tick（5t 绝对死寂拍内提前 4 tick）：广播最多 24 名待清算活体目标 IDs 与身形/Boss 标志，
    * 供客户端 {@code VacuumCollapseFx} 静默预抓拍 3D 活体网格，在 134t 终幕清算瞬间零竞态同步爆裂晶化。
    */
   private static void broadcastShatterPrecapture(AnnihilationZone zone) {
      List<LivingEntity> victims = findTargets(zone);
      if (victims.isEmpty()) {
         return;
      }
      victims.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(zone.center)));
      int count = Math.min(SevenStarPattern.MAX_SHATTER_VICTIMS, victims.size());
      int[] ids = new int[count];
      int[] metas = new int[count];
      for (int i = 0; i < count; i++) {
         LivingEntity victim = victims.get(i);
         ids[i] = victim.getId();
         metas[i] = SevenStarPattern.packVictimMeta(TerminusLogic.preservesDeathSequence(victim), victim.getBbHeight());
      }
      int packed = SevenStarPattern.packIntParam(LEGACY_BOLTS_PER_TICK, zone.visualScale, SevenStarPattern.TICK_FINAL_RECKONING);
      FxSustained.updateSnapshot(zone.fxHandle, new FxEventPacket(
         FxTypes.STELLARIS_VACUUM_COLLAPSE,
         zone.center,
         zone.player.getLookAngle(),
         (float) zone.zoneRadius,
         (float) ZONE_HEIGHT,
         packed,
         zone.seed,
         zone.player.getId(),
         ids,
         metas
      ));
   }

   private static final class AnnihilationZone {
      private final ServerLevel level;
      private final Player player;
      private final Vec3 center;
      private final double zoneRadius;
      private final int durationTicks;
      private final boolean clearDrops;
      private final float visualScale;
      private final float basePanel;
      private final int fxHandle;
      private final long seed;
      private final Set<UUID> pinchedTargets = new HashSet<>();
      private int age;
      private boolean cutsceneSkipped;

      private AnnihilationZone(
         ServerLevel level,
         Player player,
         Vec3 center,
         double zoneRadius,
         int durationTicks,
         boolean clearDrops,
         float visualScale,
         float basePanel,
         int fxHandle,
         long seed
      ) {
         this.level = level;
         this.player = player;
         this.center = center;
         this.zoneRadius = zoneRadius;
         this.durationTicks = durationTicks;
         this.clearDrops = clearDrops;
         this.visualScale = visualScale;
         this.basePanel = basePanel;
         this.fxHandle = fxHandle;
         this.seed = seed;
      }
   }
}
