package QWQ.QingYi.annihilationbladeex.infinity_stellaris.logic;

import QWQ.QingYi.annihilationbladeex.common.ServerTickScheduler;
import QWQ.QingYi.annihilationbladeex.common.SlashBladeTargeting;
import QWQ.QingYi.annihilationbladeex.common.SpecialEffectSupport;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.InfinityStellarisDefinitions;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.entity.GammaThunderboltEntity;
import QWQ.QingYi.annihilationbladeex.registry.ModEntities;
import QWQ.QingYi.annihilationbladeex.registry.ModSpecialEffects;
import QWQ.QingYi.annihilationbladeex.render.FxEvents;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.pattern.GammaBurstPattern;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.event.SlashBladeEvent.DoSlashEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * SE 3 · 伽马霆爆（Gamma Thunderburst）—— 天基轨道炮服务端权威逻辑。
 * <p>
 * <ul>
 *   <li>支持 SE 独立拆装（读取 {@code ISlashBladeState.hasSpecialEffect} 且校验未破损/未封印）与独立冷却；</li>
 *   <li><b>双模触发策略</b>：
 *       ① 当同刀同时启用「宇宙弦切」时，关闭单独挥刀触发，改为在 {@link CosmicStringCutLogic} 崩断收尾后优先锁定高血量存活敌人（全灭则取主切点）降下 1 束完整天基轨道炮补杀；
 *       ② 未启用「宇宙弦切」时，挥刀（{@link DoSlashEvent}）直接复用前向加权索敌（常态 32 格 / 潜行 64 格，最多 5 名敌人），按同屏并发上限 {@code 2} 分批错峰齐射（0t 2 座 → 次批 2 座 → 末批 1 座）；</li>
 *   <li>保留 {@link #spawnBolt(ServerLevel, Vec3)} 与 {@link #spawnBolt(ServerLevel, Vec3, int)} 兼容外壳，确保魔龙夜陨灭界龙威零回归。</li>
 * </ul>
 */
@EventBusSubscriber(modid = "annihilationbladeex")
public final class GammaThunderburstLogic {
   private static final int BEAM_DAMAGE_INTERVAL = 3;
   private static final int STANDALONE_MAX_TARGETS = 5;
   private static final int SALVO_BATCH_SIZE = 2;
   private static final double STANDALONE_RANGE = 32.0;
   private static final double STANDALONE_SHIFT_RANGE = 64.0;
   private static final Map<UUID, Long> COOLDOWNS = new HashMap<>();
   private static final Map<UUID, Long> LAST_TRIGGER_TICK = new HashMap<>();
   private static final Set<UUID> INTERNAL_DAMAGE = new HashSet<>();

   private GammaThunderburstLogic() {
   }

   public static boolean isInternalDamage(LivingEntity target) {
      return target != null && INTERNAL_DAMAGE.contains(target.getUUID());
   }

   public static void clearPlayer(UUID playerId) {
      if (playerId != null) {
         COOLDOWNS.remove(playerId);
         LAST_TRIGGER_TICK.remove(playerId);
      }
   }

   public static void clearAll() {
      COOLDOWNS.clear();
      LAST_TRIGGER_TICK.clear();
      INTERNAL_DAMAGE.clear();
   }

   /** 未开启宇宙弦切时：挥刀即复用前向加权索敌，在周围最多 5 名敌人头顶分批降下天基轨道炮。 */
   @SubscribeEvent
   public static void onDoingSlash(DoSlashEvent event) {
      if (!(event.getUser() instanceof ServerPlayer player) || player.level().isClientSide) {
         return;
      }

      ModConfig.GammaThunderburstConfig config = ModConfig.COMMON.infinityStellaris.gammaThunderburst;
      ISlashBladeState state = event.getSlashBladeState();
      if (!isGammaThunderburstActive(state)) {
         return;
      }

      // 与宇宙弦切同刀启用时让位给弦切收尾联动，防止挥刀瞬间抢占冷却
      if (isCosmicStringCutActive(state)) {
         return;
      }

      ServerLevel level = player.serverLevel();
      long gameTime = level.getGameTime();
      UUID playerId = player.getUUID();
      if (LAST_TRIGGER_TICK.getOrDefault(playerId, Long.MIN_VALUE) == gameTime) {
         return;
      }

      double range = player.isShiftKeyDown() ? STANDALONE_SHIFT_RANGE : STANDALONE_RANGE;
      List<LivingEntity> targets = SpecialEffectSupport.forwardWeightedTargets(level, player, range, STANDALONE_MAX_TARGETS);
      if (targets.isEmpty()) {
         return;
      }

      if (!SpecialEffectSupport.tryStartCooldown(COOLDOWNS, player, gameTime, Math.max(0, config.cooldownTicks.getValue()))) {
         return;
      }
      LAST_TRIGGER_TICK.put(playerId, gameTime);

      float rawPanel = state.getBaseAttackModifier();
      float basePanel = Math.max(10.0F, rawPanel > 0.0F ? rawPanel : InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);
      scheduleStaggeredSalvo(level, player, targets, basePanel, config);
   }

   /** 判定起手拔刀剑是否启用且有效挂载了「伽马霆爆」SE。 */
   public static boolean isGammaThunderburstActive(ISlashBladeState state) {
      return ModConfig.COMMON.infinityStellaris.gammaThunderburst.enabled.getValue()
         && state != null
         && !state.isBroken()
         && !state.isSealed()
         && state.hasSpecialEffect(ModSpecialEffects.GAMMA_THUNDERBURST.getId());
   }

   /**
    * 宇宙弦切收尾联动入口：起手挥刀快照已确认挂载「伽马霆爆」后，即便束缚期间切走主手刀，弦切结束时仍稳定降下 1 束完整天基轨道炮。
    */
   public static void triggerLinkedStrikeAfterStringCut(
      ServerLevel level, ServerPlayer player, Vec3 strikePos, float basePanel
   ) {
      if (level == null || player == null || strikePos == null
            || !player.isAlive() || player.isRemoved() || player.level() != level) {
         return;
      }
      ModConfig.GammaThunderburstConfig config = ModConfig.COMMON.infinityStellaris.gammaThunderburst;
      if (!config.enabled.getValue()) {
         return;
      }
      long gameTime = level.getGameTime();
      UUID playerId = player.getUUID();
      if (LAST_TRIGGER_TICK.getOrDefault(playerId, Long.MIN_VALUE) == gameTime) {
         return;
      }
      LAST_TRIGGER_TICK.put(playerId, gameTime);
      float resolvedPanel = Math.max(10.0F, basePanel > 0.0F ? basePanel : InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);
      scheduleOrbitalStrike(level, player, strikePos, resolvedPanel, config, true, 0L);
   }

   private static boolean isCosmicStringCutActive(ISlashBladeState state) {
      return ModConfig.COMMON.infinityStellaris.cosmicStringCut.enabled.getValue()
         && state != null
         && !state.isBroken()
         && !state.isSealed()
         && state.hasSpecialEffect(ModSpecialEffects.COSMIC_STRING_CUT.getId());
   }

   /**
    * 按渲染并发上限（同屏 2 座）分批错峰齐射，避免 5 座同时生成导致前 3 座在预警期被强行淡出截断。
    */
   private static void scheduleStaggeredSalvo(
      ServerLevel level,
      ServerPlayer player,
      List<LivingEntity> targets,
      float basePanel,
      ModConfig.GammaThunderburstConfig config
   ) {
      int warningTicks = Math.max(4, config.warningTicks.getValue());
      int beamTicks = Math.max(6, config.beamTicks.getValue());
      // 默认 12 + 9 - 1 = 20 tick 错峰间隔：前批光柱充分展示后再切入下一批，且延迟批实时追踪目标最新坐标
      int waveInterval = Math.max(15, warningTicks + Math.max(6, beamTicks / 2) - 1);

      List<SalvoTarget> snapshots = new ArrayList<>(targets.size());
      for (LivingEntity target : targets) {
         snapshots.add(new SalvoTarget(target.getUUID(), target.position()));
      }

      int total = snapshots.size();
      for (int waveStart = 0; waveStart < total; waveStart += SALVO_BATCH_SIZE) {
         int waveEnd = Math.min(total, waveStart + SALVO_BATCH_SIZE);
         int delay = (waveStart / SALVO_BATCH_SIZE) * waveInterval;
         if (delay == 0) {
            for (int i = waveStart; i < waveEnd; i++) {
               scheduleOrbitalStrike(level, player, snapshots.get(i).fallbackPos(), basePanel, config, i == waveStart, i * 17L);
            }
         } else {
            final int startIdx = waveStart;
            final int endIdx = waveEnd;
            ServerTickScheduler.schedule(delay, () -> {
               if (!player.isAlive() || player.isRemoved() || player.level() != level) {
                  return;
               }
               for (int i = startIdx; i < endIdx; i++) {
                  SalvoTarget snapshot = snapshots.get(i);
                  LivingEntity current = SpecialEffectSupport.findLivingEntity(level, snapshot.targetId());
                  Vec3 strikePos = (current != null && current.isAlive() && !current.isRemoved())
                     ? current.position()
                     : snapshot.fallbackPos();
                  scheduleOrbitalStrike(level, player, strikePos, basePanel, config, i == startIdx, i * 17L);
               }
            });
         }
      }
   }

   private static void scheduleOrbitalStrike(
      ServerLevel level,
      ServerPlayer player,
      Vec3 targetPos,
      float basePanel,
      ModConfig.GammaThunderburstConfig config,
      boolean playAudio,
      long seedSalt
   ) {
      int warningTicks = Math.max(4, config.warningTicks.getValue());
      int beamTicks = Math.max(6, config.beamTicks.getValue());
      double radius = Math.max(2.0, config.radius.getValue());
      double visualScale = Math.max(0.25, config.visualScale.getValue());
      int entropyMarks = Math.max(0, config.entropyMarksApplied.getValue());

      // 地表贴合 + 严格净空探测：露天撕开天顶星海裂口，低矮矿洞/下界贴顶安全缩放悬浮且伤害柱绝不隔墙穿打楼上
      StrikeAnchor anchor = resolveStrikeAnchor(level, targetPos);
      Vec3 groundPos = anchor.groundPos();
      double clearance = anchor.clearance();
      boolean skyOpen = anchor.skyOpen();
      boolean lowCeiling = !skyOpen && clearance < 14.0;
      double targetElev = targetPos.y - groundPos.y;

      long seed = mixSeed(level.getGameTime() ^ seedSalt, groundPos, player.getId());
      FxEvents.send(
         level,
         GammaBurstPattern.buildPacket(
            groundPos,
            clearance,
            targetElev,
            radius,
            visualScale,
            warningTicks,
            beamTicks,
            GammaBurstPattern.DEFAULT_AFTERMATH_TICKS,
            skyOpen,
            lowCeiling,
            false,
            seed,
            player.getId()
         )
      );

      // 预警首拍（tick 0）：同批齐射仅主炮播报完整音效，避免同帧双音效相位叠加爆响
      if (playAudio) {
         level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.45F, 1.55F);
         level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 1.05F, 0.78F);

         // 先导坠落卡点（贯地前 3 tick）：高能轨道聚焦过载上升音，与先导点击穿 3 层凝结环及地表预照亮精准同步
         int precursorTick = Math.max(2, warningTicks - 3);
         if (precursorTick < warningTicks) {
            ServerTickScheduler.schedule(precursorTick, () -> {
               if (player.isAlive() && !player.isRemoved() && player.level() == level) {
                  level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.35F, 1.82F);
               }
            });
         }
      }

      Set<UUID> markedTargets = new HashSet<>();
      for (int offset = 0; offset < beamTicks; offset += BEAM_DAMAGE_INTERVAL) {
         boolean firstPulse = playAudio && offset == 0;
         int delay = warningTicks + offset;
         ServerTickScheduler.schedule(delay, () -> executeBeamPulse(level, player, anchor, radius, basePanel, entropyMarks, markedTargets, firstPulse));
      }

      if (playAudio) {
         // 第三段空间衰减音效（冷却淬火，tick = warningTicks + beamTicks）：天基炮停机泄压 + 熔融裂纹淬火 + 星渊低鸣（音量严格 ≤ 4.0F）
         int coolingTick = warningTicks + beamTicks;
         ServerTickScheduler.schedule(coolingTick, () -> {
            if (player.level() == level) {
               level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.45F, 0.62F);
               level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 1.15F, 0.72F);
               level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.90F, 0.58F);
            }
         });
      }
   }

   private static StrikeAnchor resolveStrikeAnchor(ServerLevel level, Vec3 targetPos) {
      double minProbeY = Math.max(level.getMinBuildHeight() + 1.0, targetPos.y - 48.0);
      BlockHitResult floorHit = level.clip(new ClipContext(
         targetPos.add(0.0, 1.0, 0.0),
         new Vec3(targetPos.x, minProbeY, targetPos.z),
         ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
      ));
      Vec3 groundPos = floorHit.getType() == HitResult.Type.BLOCK
         ? floorHit.getLocation()
         : targetPos;

      double worldTop = level.getMaxBuildHeight() - 2.0;
      double maxProbeY = Math.min(worldTop, groundPos.y + 72.0);
      BlockHitResult ceilingHit = level.clip(new ClipContext(
         groundPos.add(0.0, 0.8, 0.0),
         new Vec3(groundPos.x, maxProbeY, groundPos.z),
         ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
      ));

      boolean hasCeilingDim = level.dimensionType().hasCeiling();
      if (ceilingHit.getType() == HitResult.Type.BLOCK) {
         // 命中实心屋顶：严格按真实净空截断，杜绝低矮矿洞中聚焦阵列穿顶或伤害箱隔墙打楼上
         double ceilingBlockY = ceilingHit.getLocation().y;
         double clearance = Math.max(2.6, ceilingBlockY - groundPos.y - 0.35);
         double damageTopY = Math.min(ceilingBlockY - 0.05, groundPos.y + 36.0);
         return new StrikeAnchor(groundPos, clearance, Math.max(groundPos.y + 2.2, damageTopY), false);
      }

      if (hasCeilingDim) {
         // 下界等有顶维度即使 72 格内未碰块也视作室内密闭顶空，不强撕主世界星海裂口
         double safeTop = Math.min(124.0, maxProbeY);
         double clearance = Math.max(6.0, safeTop - groundPos.y);
         return new StrikeAnchor(groundPos, clearance, Math.min(safeTop, groundPos.y + 36.0), false);
      }

      // 主世界/末地等无顶露天苍穹：进一步校验头顶直至天空无高空平台遮挡
      double clearance = Math.max(30.0, Math.min(54.0, worldTop - groundPos.y - 2.0));
      double damageTopY = Math.max(groundPos.y + 36.0, groundPos.y + clearance);
      return new StrikeAnchor(groundPos, clearance, damageTopY, true);
   }

   private static void executeBeamPulse(
      ServerLevel level,
      ServerPlayer player,
      StrikeAnchor anchor,
      double radius,
      float basePanel,
      int entropyMarks,
      Set<UUID> markedTargets,
      boolean firstPulse
   ) {
      if (!player.isAlive() || player.isRemoved() || player.level() != level) {
         return;
      }

      Vec3 groundPos = anchor.groundPos();
      if (firstPulse) {
         // 贯地首帧：带距离衰减的适度低频雷鸣 + 高能电离脆响，彻底告别 10000.0F 爆音（音量严格 ≤ 4.0F）
         level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 3.0F, 0.72F);
         level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.35F, 1.38F);
         level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.65F, 1.18F);
      }

      double topY = anchor.damageTopY();
      AABB column = new AABB(
         groundPos.x - radius, groundPos.y - 2.0, groundPos.z - radius,
         groundPos.x + radius, topY, groundPos.z + radius
      );
      double radiusSqr = radius * radius;
      List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, column, entity -> {
         if (!SlashBladeTargeting.canAttack(player, entity)) {
            return false;
         }
         double dx = entity.getX() - groundPos.x;
         double dz = entity.getZ() - groundPos.z;
         return dx * dx + dz * dz <= radiusSqr;
      });

      DamageSource source = level.damageSources().indirectMagic(player, player);
      for (LivingEntity target : targets) {
         UUID targetId = target.getUUID();
         float pulseDamage = basePanel * 0.65F + target.getMaxHealth() * 0.05F;
         target.invulnerableTime = 0;
         INTERNAL_DAMAGE.add(targetId);
         try {
            target.hurt(source, pulseDamage);
         } finally {
            INTERNAL_DAMAGE.remove(targetId);
         }

         if (target.isAlive() && entropyMarks > 0 && markedTargets.add(targetId)) {
            EntropyDissolutionLogic.applyMarks(level, player, target, entropyMarks);
         }
      }
   }

   private static long mixSeed(long gameTime, Vec3 pos, int casterId) {
      long h = gameTime * 0x9E3779B97F4A7C15L;
      h ^= Double.doubleToLongBits(Math.floor(pos.x * 16.0)) * 0xBF58476D1CE4E5B9L;
      h ^= Double.doubleToLongBits(Math.floor(pos.z * 16.0)) * 0x94D049BB133111EBL;
      h ^= (long)casterId * 0x517CC1B727220A95L;
      return h == 0L ? 0x57E11A515CA11001L : h;
   }

   private record StrikeAnchor(Vec3 groundPos, double clearance, double damageTopY, boolean skyOpen) {
   }

   private record SalvoTarget(UUID targetId, Vec3 fallbackPos) {
   }

   /**
    * 兼容外壳：保留供魔龙夜陨 {@code NightfallDragonFinalFormLogic} 生成固定色雷电，无尽星空自身不再调用。
    */
   public static void spawnBolt(ServerLevel level, Vec3 position) {
      spawnBolt(level, position, -1);
   }

   /**
    * 兼容外壳：保留供魔龙夜陨 {@code NightfallDragonFinalFormLogic} 生成固定色雷电，无尽星空自身不再调用。
    */
   public static void spawnBolt(ServerLevel level, Vec3 position, int fixedColor) {
      GammaThunderboltEntity bolt = ModEntities.GAMMA_THUNDERBOLT.get().create(level);
      if (bolt != null) {
         bolt.setFixedColor(fixedColor);
         bolt.moveTo(position.x, position.y, position.z);
         level.addFreshEntity(bolt);
      }
   }
}
