package QWQ.QingYi.annihilationbladeex.annihilation_blade.logic;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.dimension.TesseractPortalManager;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.visual.AnnihilationFxEvents;
import QWQ.QingYi.annihilationbladeex.common.EntitySuspensionManager;
import QWQ.QingYi.annihilationbladeex.common.ServerTickScheduler;
import QWQ.QingYi.annihilationbladeex.common.SlashBladeTargeting;
import QWQ.QingYi.annihilationbladeex.common.SpecialEffectSupport;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * 湮灭之刃奥义 SA「空间破碎·万象裂隙」服务端权威执行器（600t 长轴 × 施法保护 × 持续同步版）。
 * <p>
 * <ul>
 *   <li>严格遵循 {@link SpatialFracturePattern} 600t（30.00s）双端锁步时间轴，经由 {@code FxSustained} 持续句柄同步，
 *       支持迟到旁观者入镜与施法者死亡/切维/断线瞬间安全中止并释放全部时空禁锢；</li>
 *   <li>单玩家防并发重入保护（{@code ACTIVE_SESSIONS}），避免连按叠加多套导演过场；</li>
 *   <li>过场与实景破界窗口（{@code 0 ~ DETONATE_TICK + 10t}）内为施法者提供霸体防击退与 95% 减伤保护（且保留免死底线），
 *       避免看电影期间被小怪偷袭打断；</li>
 *   <li>520t 广播最多 32 名待清算目标供客户端静默 3D 活体预抓拍，524t 对常规目标走 {@link TerminusLogic#executeSilent} 根除红尸穿帮，
 *       对玩家/末影龙/Boss 严格保留原生死亡结算序列。</li>
 * </ul>
 */
@EventBusSubscriber(modid = AnnihilationBladeEX.MODID)
public final class SpatialFractureExecutor {
   private static final int CUTSCENE_SKIP_GRACE_TICKS = 5;
   private static final Map<UUID, FractureSession> ACTIVE_SESSIONS = new HashMap<>();

   private SpatialFractureExecutor() {
   }

   public static boolean isSessionActive(UUID playerId) {
      return playerId != null && ACTIVE_SESSIONS.containsKey(playerId);
   }

   /**
    * 施法者按 ESC 跳过过场：仅允许本人会话将时间轴快进至终幕清算前 {@value #CUTSCENE_SKIP_GRACE_TICKS} tick（5t = 0.25s 缓冲），
    * 随即正常走 520t 预抓拍与 524t 终焉伤害清算、556t 四维裂隙注册及余韵交接。
    */
   public static void skipCutscene(ServerPlayer player) {
      if (player == null) {
         return;
      }
      FractureSession session = ACTIVE_SESSIONS.get(player.getUUID());
      if (session == null || session.cutsceneSkipped || !isContextValid(session.level, session.player) || !session.player.isAlive()) {
         return;
      }
      int targetAge = SpatialFracturePattern.DETONATE_TICK - CUTSCENE_SKIP_GRACE_TICKS;
      if (session.age >= targetAge) {
         return;
      }
      session.cutsceneSkipped = true;
      session.age = targetAge;
      freezeTargetsInStasis(session);
      AnnihilationFxEvents.spatialFractureFastForward(session.fxHandle, targetAge);
   }

   public static void clearPlayer(UUID playerId) {
      if (playerId == null) {
         return;
      }
      FractureSession session = ACTIVE_SESSIONS.remove(playerId);
      if (session != null) {
         abortSession(session);
      }
   }

   public static void clearAll() {
      for (FractureSession session : ACTIVE_SESSIONS.values()) {
         releaseSuspendedTargets(session);
         if (session.fxHandle >= 0) {
            AnnihilationFxEvents.spatialFractureStop(session.fxHandle);
         }
      }
      ACTIVE_SESSIONS.clear();
   }

   public static void unleash(LivingEntity entity) {
      if (!(entity instanceof Player player) || entity.level().isClientSide) {
         return;
      }
      UUID playerId = player.getUUID();
      if (ACTIVE_SESSIONS.containsKey(playerId)) {
         return;
      }

      ServerLevel level = (ServerLevel)entity.level();
      ModConfig.SpatialFracture config = ModConfig.COMMON.annihilationBlade.spatialFracture;
      double rawRadius = config.fractureRadius.getValue();
      // 兼容旧存档 common.json 残留的 20.0 历史默认值：未自定义时自动升格至全域默认半径 64 格（与碎裂天穹覆盖匹配）
      double radius = Math.abs(rawRadius - 20.0) < 0.01 ? SpatialFracturePattern.DEFAULT_DOMAIN_RADIUS : Math.max(16.0, rawRadius);
      float visualScale = (float)Mth.clamp(config.visualScale.getValue(), 0.25, 2.5);
      int rawMaxTargets = config.maxTargets.getValue();
      int maxTargets = rawMaxTargets == 128 ? 256 : Math.max(16, rawMaxTargets);
      int maxVisualized = Math.min(Math.max(config.maxVisualizedTargets.getValue(), 32), SpatialFracturePattern.MAX_SHATTER_VICTIMS);
      int slashCount = Math.max(0, config.fractureSlashes.getValue());
      long seed = player.getRandom().nextLong();

      Vec3 center = getFractureCenter(level, player, config);
      Set<LivingEntity> initialTargets = gatherTargets(level, player, center, radius, maxTargets, config);

      // 启阵与全部高潮/死寂拍音频统一由客户端 TerminusSpatialAudioDirector 外部 .ogg 母带精准卡点掌控，避免服务端原版信标声双音打架

      int[] initialIds = collectEntityIds(initialTargets, maxVisualized);
      int fxHandle = AnnihilationFxEvents.spatialFractureStart(
         level, player, center, player.getLookAngle(),
         radius * visualScale, visualScale, slashCount, seed,
         initialIds, SpatialFracturePattern.TOTAL_LIFETIME
      );

      Set<UUID> lockedIds = new LinkedHashSet<>(initialTargets.size());
      for (LivingEntity target : initialTargets) {
         lockedIds.add(target.getUUID());
      }

      FractureSession session = new FractureSession(
         level, player, center, radius, visualScale, maxTargets, maxVisualized, slashCount, seed, fxHandle, lockedIds
      );
      ACTIVE_SESSIONS.put(playerId, session);
      tickSession(session);
   }

   private static void tickSession(FractureSession session) {
      UUID playerId = session.player.getUUID();
      if (ACTIVE_SESSIONS.get(playerId) != session) {
         return;
      }
      if (!isContextValid(session.level, session.player) || !session.player.isAlive()) {
         ACTIVE_SESSIONS.remove(playerId, session);
         abortSession(session);
         return;
      }

      int age = session.age;
      Vec3 core = session.center.add(0.0, 1.4, 0.0);

      // 1. Prologue 命中拍（46t）：光束轰抵爆心，初次空间禁锢与失重抬升
      if (age == SpatialFracturePattern.BEAM_HIT_TICK) {
         applySpatialContainment(session, core, 0.58, 0.16, true, false);
      }

      // 2. 五幕异空间过场期三次潮汐聚敌与禁锢续期（150t / 250t / 350t）
      if (age == SpatialFracturePattern.PRELUDE_PULSE_1
         || age == SpatialFracturePattern.PRELUDE_PULSE_2
         || age == SpatialFracturePattern.PRELUDE_PULSE_3) {
         applySpatialContainment(session, core, 0.44, 0.14, true, false);
         AnnihilationFxEvents.spatialFracturePulse(
            session.fxHandle, session.level, session.player, session.center,
            session.radius * session.visualScale, session.visualScale, session.slashCount, session.seed
         );
      }

      // 3. 过场回场至奇点倒卷期（456t ~ 508t）：每 8t 聚拢并锁定浮空，防止高速生物逃出爆心
      if (age >= SpatialFracturePattern.CUTSCENE_END_TICK
         && age < SpatialFracturePattern.IMPLOSION_START_TICK
         && ((age - SpatialFracturePattern.CUTSCENE_END_TICK) % 8 == 0)) {
         boolean collapsing = age >= SpatialFracturePattern.COLLAPSE_START_TICK;
         applySpatialContainment(session, core, collapsing ? 1.15 : 0.52, collapsing ? 0.20 : 0.10, true, collapsing);
      }

      // 4. 临界内爆（508t ~ 517t）：强力卷向中心奇点并开启 AI 冻结等待 518t 死寂定格
      if (age >= SpatialFracturePattern.IMPLOSION_START_TICK && age < SpatialFracturePattern.SILENCE_START_TICK) {
         if ((age - SpatialFracturePattern.IMPLOSION_START_TICK) % 3 == 0) {
            applySpatialContainment(session, core, 1.38, 0.18, true, true);
         }
      }

      // 5. 518~523t 实景绝对死寂呼吸拍：所有域内目标速度归零定格
      if (age >= SpatialFracturePattern.SILENCE_START_TICK && age < SpatialFracturePattern.DETONATE_TICK) {
         freezeTargetsInStasis(session);
      }

      // 6. 520t（清算前 4t）：广播最多 32 名活体目标 IDs + Boss/体高打包元数据，供客户端静默 3D 活体预抓拍
      if (age == SpatialFracturePattern.SHATTER_PRECAPTURE_TICK) {
         broadcastPrecapture(session);
      }

      // 7. 524t：最终实景碎星超新星爆轰瞬间 —— 释放禁锢并同步终焉静默处决全部目标！
      if (age == SpatialFracturePattern.DETONATE_TICK) {
         executeFinalReckoning(session);
      }

      // 8. 556t：在实景主空间裂隙稳固成形时按服务端配置注册四维超立方体维度入口锚点（与余韵寿命严格对齐，杜绝隐形空气传送门）
      if (age == SpatialFracturePattern.AFTERMATH_HANDOFF_TICK - 20) {
         int portalTicks = resolveTesseractPortalDurationTicks(session.level);
         if (portalTicks > 0) {
            TesseractPortalManager.registerAftermathRift(session.level, session.center, portalTicks);
         }
      }

      session.age++;
      if (session.age < SpatialFracturePattern.TOTAL_LIFETIME) {
         ServerTickScheduler.schedule(1, () -> tickSession(session));
      } else {
         releaseSuspendedTargets(session);
         ACTIVE_SESSIONS.remove(playerId, session);
      }
   }

   private static void applySpatialContainment(
      FractureSession session, Vec3 core, double pullStrength, double minLiftY, boolean lockGravity, boolean lockAi
   ) {
      Set<LivingEntity> active = resolveActiveTargets(
         session.level, session.player, session.center, session.radius, session.lockedIds, session.maxTargets
      );
      for (LivingEntity target : active) {
         session.lockedIds.add(target.getUUID());
         if (lockGravity || lockAi) {
            EntitySuspensionManager.acquire(target, session.suspensionToken, lockGravity, lockAi);
            session.suspendedIds.add(target.getUUID());
         }
         SpecialEffectSupport.pullToward(target, core, pullStrength);
         Vec3 vel = target.getDeltaMovement();
         target.setDeltaMovement(vel.x * 0.52, Math.max(minLiftY, vel.y * 0.45), vel.z * 0.52);
         target.fallDistance = 0.0F;
         target.hasImpulse = true;
         target.hurtMarked = true;
      }
   }

   private static void freezeTargetsInStasis(FractureSession session) {
      Set<LivingEntity> active = resolveActiveTargets(
         session.level, session.player, session.center, session.radius, session.lockedIds, session.maxTargets
      );
      for (LivingEntity target : active) {
         EntitySuspensionManager.acquire(target, session.suspensionToken, true, true);
         session.suspendedIds.add(target.getUUID());
         target.setDeltaMovement(Vec3.ZERO);
         target.fallDistance = 0.0F;
         target.hurtMarked = true;
      }
   }

   private static void broadcastPrecapture(FractureSession session) {
      Set<LivingEntity> active = resolveActiveTargets(
         session.level, session.player, session.center, session.radius, session.lockedIds, session.maxTargets
      );
      if (active.isEmpty()) {
         return;
      }
      List<LivingEntity> sorted = new ArrayList<>(active);
      sorted.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(session.center)));
      int limit = Math.min(sorted.size(), Math.min(session.maxVisualized, SpatialFracturePattern.MAX_SHATTER_VICTIMS));
      int[] ids = new int[limit];
      int[] meta = new int[limit];
      for (int i = 0; i < limit; i++) {
         LivingEntity victim = sorted.get(i);
         ids[i] = victim.getId();
         meta[i] = SpatialFracturePattern.packVictimMeta(TerminusLogic.preservesDeathSequence(victim), victim.getBbHeight());
      }
      AnnihilationFxEvents.spatialFracturePrecapture(
         session.fxHandle, session.level, session.player, session.center,
         session.radius * session.visualScale, session.visualScale, session.slashCount, session.seed,
         ids, meta
      );
   }

   private static void executeFinalReckoning(FractureSession session) {
      Set<LivingEntity> active = resolveActiveTargets(
         session.level, session.player, session.center, session.radius, session.lockedIds, session.maxTargets
      );
      int[] executedIds = collectEntityIds(active, SpatialFracturePattern.MAX_EXECUTED_BROADCAST);
      AnnihilationFxEvents.spatialFractureDetonate(
         session.fxHandle, session.level, session.player, session.center,
         session.radius * session.visualScale, session.visualScale, session.slashCount, session.seed,
         executedIds
      );
      releaseSuspendedTargets(session);
      for (LivingEntity target : active) {
         if (target.isAlive()) {
            TerminusLogic.executeSilent(target, session.player);
         }
      }
   }

   private static void abortSession(FractureSession session) {
      releaseSuspendedTargets(session);
      if (session.fxHandle >= 0) {
         AnnihilationFxEvents.spatialFractureStop(session.fxHandle);
      }
   }

   private static void releaseSuspendedTargets(FractureSession session) {
      if (session.suspendedIds.isEmpty()) {
         return;
      }
      for (UUID uuid : session.suspendedIds) {
         Entity resolved = session.level.getEntity(uuid);
         EntitySuspensionManager.release(uuid, resolved instanceof LivingEntity le ? le : null, session.suspensionToken);
      }
      session.suspendedIds.clear();
   }

   // ───────────────────────────── 施法保护与会话安全清理事件 ─────────────────────────────

   @SubscribeEvent(priority = EventPriority.HIGH)
   public static void onCasterHurt(LivingIncomingDamageEvent event) {
      if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof Player player)) {
         return;
      }
      FractureSession session = ACTIVE_SESSIONS.get(player.getUUID());
      if (session == null || session.age > SpatialFracturePattern.DETONATE_TICK + 10) {
         return;
      }
      // 施法与过场期间赋予 95% 高额减伤，防止看电影期间被贴脸偷袭秒杀打断演出
      float reduced = event.getAmount() * 0.05F;
      if (player.getHealth() - reduced <= 1.0F && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
         event.setCanceled(true);
      } else {
         event.setAmount(reduced);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGH)
   public static void onCasterKnockback(LivingKnockBackEvent event) {
      if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof Player player)) {
         return;
      }
      FractureSession session = ACTIVE_SESSIONS.get(player.getUUID());
      if (session != null && session.age <= SpatialFracturePattern.DETONATE_TICK + 10) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onLivingDeath(LivingDeathEvent event) {
      if (!event.getEntity().level().isClientSide() && event.getEntity() instanceof Player player) {
         clearPlayer(player.getUUID());
      }
   }

   @SubscribeEvent
   public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
      if (event.getEntity() != null) {
         clearPlayer(event.getEntity().getUUID());
      }
   }

   @SubscribeEvent
   public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
      if (event.getEntity() != null) {
         clearPlayer(event.getEntity().getUUID());
      }
   }

   @SubscribeEvent
   public static void onServerStopping(ServerStoppingEvent event) {
      clearAll();
   }

   // ───────────────────────────── 目标与锚点求解 ─────────────────────────────

   private static boolean isContextValid(ServerLevel level, Player player) {
      return level.getServer() != null
         && level.getServer().isRunning()
         && !player.isRemoved()
         && player.level() == level;
   }

   private static int[] collectEntityIds(Set<LivingEntity> targets, int maxCount) {
      int limit = Math.min(targets.size(), Math.min(Math.max(0, maxCount), SpatialFracturePattern.MAX_EXECUTED_BROADCAST));
      int[] ids = new int[limit];
      int idx = 0;
      for (LivingEntity target : targets) {
         if (idx >= limit) {
            break;
         }
         ids[idx++] = target.getId();
      }
      return ids;
   }

   private static boolean withinDomainCylinder(Vec3 center, Vec3 pos, double radius) {
      double dx = pos.x - center.x;
      double dz = pos.z - center.z;
      double dy = Math.abs(pos.y - center.y);
      return (dx * dx + dz * dz) <= radius * radius && dy <= SpatialFracturePattern.DOMAIN_HALF_HEIGHT;
   }

   private static Set<LivingEntity> resolveActiveTargets(
      ServerLevel level, Player player, Vec3 center, double radius, Set<UUID> lockedIds, int maxTargets
   ) {
      Set<LivingEntity> result = new LinkedHashSet<>();
      for (UUID uuid : lockedIds) {
         if (result.size() >= maxTargets) {
            return result;
         }
         Entity entity = level.getEntity(uuid);
         if (entity instanceof LivingEntity living && living.isAlive() && canTarget(player, living)) {
            result.add(living);
         }
      }
      // 天穹碎裂全域垂直柱体判定（水平半径 radius、垂直 ±64 格，彻底覆盖苍穹下方全部地面与高空目标）
      AABB fracture = new AABB(center, center).inflate(radius, SpatialFracturePattern.DOMAIN_HALF_HEIGHT, radius);
      for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, fracture, entity -> canTarget(player, entity))) {
         if (result.size() >= maxTargets) {
            break;
         }
         if (candidate.isAlive() && withinDomainCylinder(center, candidate.position(), radius)) {
            result.add(candidate);
         }
      }
      return result;
   }

   private static Vec3 getFractureCenter(ServerLevel level, Player player, ModConfig.SpatialFracture config) {
      double maxDistance = config.maxDistance.getValue();
      Vec3 eye = player.getEyePosition();
      Vec3 look = player.getLookAngle().normalize();
      Vec3 end = eye.add(look.scale(maxDistance));
      boolean underNetherRoof = level.dimensionType().hasCeiling() && player.getY() < 124.0;

      BlockHitResult hit = level.clip(new ClipContext(eye, end, Block.COLLIDER, Fluid.NONE, player));
      Vec3 blockOrAir = hit.getType() == Type.MISS ? end : hit.getLocation();
      Vec3 aimedTarget = findAimedTargetCenter(level, player, eye, look, eye.distanceTo(blockOrAir), config.entityLockRadius.getValue());
      if (aimedTarget != null) {
         return underNetherRoof && aimedTarget.y > 122.0 ? new Vec3(aimedTarget.x, 122.0, aimedTarget.z) : aimedTarget;
      }
      if (hit.getType() == Type.BLOCK) {
         BlockPos pos = hit.getBlockPos();
         Vec3 c = Vec3.atCenterOf(pos);
         return underNetherRoof && c.y > 122.0 ? new Vec3(c.x, 122.0, c.z) : c;
      }

      // 朝向天空或超远无方块时，向前取适中距离并向下贴合真实地面，彻底避免 160m 高空失焦
      Vec3 forward = eye.add(look.scale(Math.min(48.0, maxDistance)));
      double probeBottom = Math.max(level.getMinBuildHeight() + 1.0, forward.y - 96.0);
      BlockHitResult ground = level.clip(new ClipContext(
         forward,
         new Vec3(forward.x, probeBottom, forward.z),
         Block.COLLIDER, Fluid.NONE, player
      ));
      if (ground.getType() == Type.BLOCK) {
         Vec3 loc = ground.getLocation().add(0.0, 0.5, 0.0);
         return underNetherRoof && loc.y > 122.0 ? new Vec3(loc.x, 122.0, loc.z) : loc;
      }
      double clampedY = Mth.clamp(forward.y, player.getY() - 8.0, player.getY() + 14.0);
      if (underNetherRoof) {
         clampedY = Math.min(clampedY, 122.0);
      }
      return new Vec3(forward.x, clampedY, forward.z);
   }

   private static Vec3 findAimedTargetCenter(ServerLevel level, Player player, Vec3 eye, Vec3 look, double maxDistance, double entityLockRadius) {
      Vec3 end = eye.add(look.scale(maxDistance));
      AABB rayArea = new AABB(eye, end).inflate(entityLockRadius);
      Vec3 bestCenter = null;
      double bestProjection = Double.MAX_VALUE;

      for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, rayArea, entity -> canTarget(player, entity))) {
         Vec3 candidateCenter = candidate.position().add(0.0, candidate.getBbHeight() * 0.5, 0.0);
         double projection = candidateCenter.subtract(eye).dot(look);
         if (!(projection < 0.0) && !(projection > maxDistance)) {
            Vec3 nearestPoint = eye.add(look.scale(projection));
            double lockRadius = entityLockRadius + candidate.getBbWidth() * 0.5;
            if (candidateCenter.distanceToSqr(nearestPoint) <= lockRadius * lockRadius && projection < bestProjection) {
               bestProjection = projection;
               bestCenter = candidateCenter;
            }
         }
      }

      return bestCenter;
   }

   private static Set<LivingEntity> gatherTargets(
      ServerLevel level, Player player, Vec3 center, double radius, int maxTargets, ModConfig.SpatialFracture config
   ) {
      Vec3 eye = player.getEyePosition();
      Vec3 look = player.getLookAngle().normalize();
      Set<LivingEntity> targets = new LinkedHashSet<>();
      AABB fracture = new AABB(center, center).inflate(radius, SpatialFracturePattern.DOMAIN_HALF_HEIGHT, radius);

      for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, fracture, entity -> canTarget(player, entity))) {
         if (withinDomainCylinder(center, candidate.position(), radius)) {
            targets.add(candidate);
            if (targets.size() >= maxTargets) {
               return targets;
            }
         }
      }

      double pathLength = Math.min(config.maxDistance.getValue(), eye.distanceTo(center));
      if (pathLength >= 2.0 && targets.size() < maxTargets) {
         double sampleRadius = config.raySampleRadius.getValue();
         double sampleRadiusSqr = sampleRadius * sampleRadius;
         Vec3 rayEnd = eye.add(look.scale(pathLength));
         AABB rayBox = new AABB(eye, rayEnd).inflate(sampleRadius);

         for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, rayBox, entity -> canTarget(player, entity))) {
            if (targets.contains(candidate)) {
               continue;
            }
            Vec3 candidatePos = candidate.position().add(0.0, candidate.getBbHeight() * 0.5, 0.0);
            Vec3 v = candidatePos.subtract(eye);
            double proj = v.dot(look);
            if (proj >= 2.0 && proj <= pathLength) {
               double distToRaySqr = v.lengthSqr() - proj * proj;
               if (distToRaySqr <= sampleRadiusSqr) {
                  targets.add(candidate);
                  if (targets.size() >= maxTargets) {
                     break;
                  }
               }
            }
         }
      }

      if (targets.isEmpty()) {
         targets.addAll(SpecialEffectSupport.limit(
            SpecialEffectSupport.radialTargets(level, player, player.position(), config.backupRadius.getValue()),
            maxTargets
         ));
      }

      return targets;
   }

   private static int resolveTesseractPortalDurationTicks(ServerLevel level) {
      ModConfig.SpatialFracture cfg = ModConfig.COMMON.annihilationBlade.spatialFracture;
      if (!Boolean.TRUE.equals(cfg.tesseractPortalEnabled.getValue())) {
         return 0;
      }
      double rawSec = cfg.tesseractPortalDurationSeconds.getValue();
      double portalSec = Double.isFinite(rawSec) ? Mth.clamp(rawSec, 0.0, 60.0) : 30.0;
      // 单人/局域网集成服务端同步尊重本机客户端的入口开关与余韵时长，避免画面已封口却留隐形空气传送门
      if (level.getServer() != null && !level.getServer().isDedicatedServer()) {
         ModConfig.TerminusEngine clientCfg = ModConfig.CLIENT.terminusEngine;
         if (!Boolean.TRUE.equals(clientCfg.fractureInteriorEnabled.getValue())) {
            return 0;
         }
         double rawClientSec = clientCfg.saAftermathSeconds.getValue();
         double clientSec = Double.isFinite(rawClientSec) ? Mth.clamp(rawClientSec, 0.0, 60.0) : 30.0;
         if (clientSec < 0.5) {
            return 0;
         }
         portalSec = (Math.abs(portalSec - 30.0) < 1.0E-4) ? clientSec : Math.min(portalSec, clientSec);
      }
      if (portalSec < 0.5) {
         return 0;
      }
      // 556t 提前 20t 注册，按客户端裂隙 96% 缩口收束时机同步关闭，零隐形残留
      return Math.max(20, (int)Math.round(portalSec * 20.0 * 0.96) + 20);
   }

   private static boolean canTarget(Player player, LivingEntity candidate) {
      return SlashBladeTargeting.canAttack(player, candidate);
   }

   private static final class FractureSession {
      final ServerLevel level;
      final Player player;
      final Vec3 center;
      final double radius;
      final float visualScale;
      final int maxTargets;
      final int maxVisualized;
      final int slashCount;
      final long seed;
      final int fxHandle;
      final Set<UUID> lockedIds;
      final Set<UUID> suspendedIds = new HashSet<>();
      final String suspensionToken;
      int age;
      boolean cutsceneSkipped;

      FractureSession(
         ServerLevel level,
         Player player,
         Vec3 center,
         double radius,
         float visualScale,
         int maxTargets,
         int maxVisualized,
         int slashCount,
         long seed,
         int fxHandle,
         Set<UUID> lockedIds
      ) {
         this.level = level;
         this.player = player;
         this.center = center;
         this.radius = radius;
         this.visualScale = visualScale;
         this.maxTargets = maxTargets;
         this.maxVisualized = maxVisualized;
         this.slashCount = slashCount;
         this.seed = seed;
         this.fxHandle = fxHandle;
         this.lockedIds = lockedIds;
         this.suspensionToken = "spatial_fracture:" + player.getUUID() + ":" + fxHandle;
      }
   }
}
