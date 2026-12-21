package QWQ.QingYi.annihilationbladeex.blood_prison.logic;

import QWQ.QingYi.annihilationbladeex.blood_prison.BloodPrisonDefinitions;
import QWQ.QingYi.annihilationbladeex.common.SlashBladeTargeting;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.network.ModNetwork;
import QWQ.QingYi.annihilationbladeex.render.FxEvents;
import QWQ.QingYi.annihilationbladeex.render.FxSustained;
import QWQ.QingYi.annihilationbladeex.render.FxTypes;
import QWQ.QingYi.annihilationbladeex.render.network.FxEventPacket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mods.flammpfeil.slashblade.RegistryEvents;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.event.SlashBladeEvent.DoSlashEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * 魔刀·血狱（Blood Prison）3.0 核心逻辑类（1.21.1 NeoForge 适配版）。
 * <p>
 * 保留 1.21.1 属性修改器（{@link ResourceLocation} + {@link Operation#ADD_VALUE}）与血色屏幕叠层，
 * 全面接入客户端 GPU 管线特效（{@code BloodDomainFx} / {@code BloodDashFx} / {@code BloodBurstFx}）与直击来源判定。
 */
@EventBusSubscriber(modid = "annihilationbladeex")
public final class BloodPrisonLogic {
   public static final String BLOOD_PRISON_TRANSLATION_KEY = "item.annihilationbladeex.blood_prison";
   private static final ResourceLocation MAX_HEALTH_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath("annihilationbladeex", "blood_prison_max_health");
   private static final double MAX_HEALTH_BONUS = 40.0;
   private static final float MIN_HEALTH = 8.0F;
   private static final int SHIELD_BUFF_TICKS = 100;
   private static final int INVENTORY_SCAN_INTERVAL = 10;

   private static final Map<UUID, DrainWindow> DRAIN_WINDOWS = new HashMap<>();
   private static final Map<UUID, Float> BLOOD_SHIELDS = new HashMap<>();
   private static final Map<UUID, Map<UUID, Integer>> MARKS = new HashMap<>();
   private static final Map<UUID, Domain> DOMAINS = new HashMap<>();
   private static final Set<UUID> PHANTOM_BURST_TARGETS = new HashSet<>();
   private static final Map<UUID, Boolean> HAS_BLOOD_PRISON_CACHE = new HashMap<>();
   private static final Map<UUID, Integer> LAST_BLOOD_PRISON_SCAN_TICK = new HashMap<>();

   private BloodPrisonLogic() {
   }

   public static boolean isBloodPrison(ItemStack stack) {
      return !stack.isEmpty() && BLOOD_PRISON_TRANSLATION_KEY.equals(stack.getDescriptionId());
   }

   public static boolean hasBloodPrison(Player player) {
      if (!isBloodPrison(player.getMainHandItem()) && !isBloodPrison(player.getOffhandItem())) {
         UUID id = player.getUUID();
         Integer lastScan = LAST_BLOOD_PRISON_SCAN_TICK.get(id);
         if (lastScan != null && player.tickCount - lastScan < INVENTORY_SCAN_INTERVAL) {
            return HAS_BLOOD_PRISON_CACHE.getOrDefault(id, false);
         }

         for (ItemStack stack : player.getInventory().items) {
            if (isBloodPrison(stack)) {
               cacheBloodPrisonState(player, true);
               return true;
            }
         }

         cacheBloodPrisonState(player, false);
         return false;
      } else {
         cacheBloodPrisonState(player, true);
         return true;
      }
   }

   public static boolean isPhantomBurstDamage(LivingEntity target) {
      return target != null && PHANTOM_BURST_TARGETS.contains(target.getUUID());
   }

   private static void cacheBloodPrisonState(Player player, boolean hasBloodPrison) {
      UUID id = player.getUUID();
      HAS_BLOOD_PRISON_CACHE.put(id, hasBloodPrison);
      LAST_BLOOD_PRISON_SCAN_TICK.put(id, player.tickCount);
   }

   private static void refreshBloodPrisonStats(Player player) {
      if (isBloodPrison(player.getMainHandItem())) {
         BloodPrisonDefinitions.ensureStats(player.getMainHandItem(), player.level());
      }
      if (isBloodPrison(player.getOffhandItem())) {
         BloodPrisonDefinitions.ensureStats(player.getOffhandItem(), player.level());
      }
      for (ItemStack stack : player.getInventory().items) {
         if (isBloodPrison(stack)) {
            BloodPrisonDefinitions.ensureStats(stack, player.level());
         }
      }
   }

   /** 开启血狱结界：同步 GPU 血狱囚笼持续特效与血色屏幕叠层。 */
   public static void activateDomain(Player player) {
      if (player.level() instanceof ServerLevel level && isBloodPrison(player.getMainHandItem())) {
         ModConfig.Domain config = ModConfig.COMMON.bloodPrison.domain;
         int durationTicks = config.durationTicks.getValue();
         double radius = config.radius.getValue();
         double visualScale = config.visualScale.getValue();

         BloodPrisonDefinitions.ensureStats(player.getMainHandItem(), level);

         int fxHandle = FxSustained.start(level, new FxEventPacket(
            FxTypes.BLOOD_DOMAIN,
            player.position(),
            player.getLookAngle(),
            (float) radius,
            (float) visualScale,
            config.pulseIntervalTicks.getValue(),
            player.getRandom().nextLong(),
            player.getId(),
            new int[0]
         ), durationTicks);
         Domain previous = DOMAINS.put(player.getUUID(),
            new Domain(player.position(), level.getGameTime() + durationTicks, fxHandle));
         if (previous != null) {
            FxSustained.stop(previous.fxHandle);
         }

         if (player instanceof ServerPlayer serverPlayer) {
            ModNetwork.sendBloodPrisonDomain(serverPlayer, durationTicks);
         }

         level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.4F, 0.55F);
         level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 0.55F, 1.45F);
      }
   }

   @SubscribeEvent
   public static void onPlayerTick(PlayerTickEvent.Post event) {
      Player player = event.getEntity();
      if (!player.level().isClientSide) {
         boolean hasBloodPrison = hasBloodPrison(player);
         if (hasBloodPrison && player.tickCount % 20 == 0) {
            refreshBloodPrisonStats(player);
         }

         updateMaxHealth(player, hasBloodPrison);
         updateShield(player, hasBloodPrison);
         tickDomain(player);
      }
   }

   @SubscribeEvent
   public static void onAttack(LivingIncomingDamageEvent event) {
      if (event.getSource().getEntity() instanceof Player player && isBloodPrison(player.getMainHandItem())) {
         if (SlashBladeTargeting.canAttack(player, event.getEntity())) {
            drainBloodForSwing(player);
         }
      }
   }

   @SubscribeEvent
   public static void onHurt(LivingDamageEvent.Pre event) {
      Player player = bloodPrisonDirectAttacker(event.getSource());
      if (player == null) {
         return;
      }

      LivingEntity target = event.getEntity();
      if (!SlashBladeTargeting.canAttack(player, target)) {
         return;
      }

      float missing = Math.max(0.0F, player.getMaxHealth() - player.getHealth());
      float damageBonus = (float) Math.floor(missing / 2.0F) * (player.getMaxHealth() * 0.001F);
      event.setNewDamage(event.getNewDamage() + damageBonus);

      Domain domain = DOMAINS.get(player.getUUID());
      if (domain != null) {
         domain.damageDealt += event.getNewDamage();
      }

      if (!PHANTOM_BURST_TARGETS.contains(target.getUUID())) {
         Map<UUID, Integer> playerMarks = MARKS.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>());
         int marks = playerMarks.getOrDefault(target.getUUID(), 0) + 1;
         if (marks < 10) {
            playerMarks.put(target.getUUID(), marks);
         } else {
            playerMarks.remove(target.getUUID());
            float burstDamage = target.getMaxHealth() * 0.05F;
            UUID targetId = target.getUUID();
            PHANTOM_BURST_TARGETS.add(targetId);

            try {
               target.hurt(target.level().damageSources().indirectMagic(player, player), burstDamage);
               if (target.level() instanceof ServerLevel level) {
                  spawnPhantomSwordBurst(level, player, target);
               }
            } finally {
               PHANTOM_BURST_TARGETS.remove(targetId);
            }
         }
      }
   }

   private static Player bloodPrisonDirectAttacker(DamageSource source) {
      return source.getEntity() instanceof Player player
         && source.getDirectEntity() == player
         && isBloodPrison(player.getMainHandItem())
         ? player
         : null;
   }

   @SubscribeEvent
   public static void onDeath(LivingDeathEvent event) {
      if (event.getEntity() instanceof Player player) {
         removeDomain(player);
      } else if (event.getSource().getEntity() instanceof Player player && isBloodPrison(player.getMainHandItem())) {
         player.heal(event.getEntity().getMaxHealth() * 0.1F);
      }
   }

   @SubscribeEvent
   public static void onSlash(DoSlashEvent event) {
      if (event.getUser() instanceof Player player && DOMAINS.containsKey(player.getUUID())) {
         performDomainAttack(player);
      }
   }

   private static void updateMaxHealth(Player player, boolean hasBloodPrison) {
      AttributeInstance attribute = player.getAttribute(Attributes.MAX_HEALTH);
      if (attribute != null) {
         AttributeModifier modifier = attribute.getModifier(MAX_HEALTH_MODIFIER_ID);
         if (hasBloodPrison) {
            if (modifier == null) {
               attribute.addTransientModifier(new AttributeModifier(MAX_HEALTH_MODIFIER_ID, MAX_HEALTH_BONUS, Operation.ADD_VALUE));
            }
         } else if (modifier != null) {
            attribute.removeModifier(MAX_HEALTH_MODIFIER_ID);
         }
      }
   }

   private static void updateShield(Player player, boolean hasBloodPrison) {
      UUID id = player.getUUID();
      float shield = player.getMaxHealth() * 0.2F;
      if (hasBloodPrison && player.getHealth() <= MIN_HEALTH) {
         boolean newlyTriggered = !BLOOD_SHIELDS.containsKey(id);
         player.setAbsorptionAmount(Math.max(player.getAbsorptionAmount(), shield));
         BLOOD_SHIELDS.put(id, shield);
         if (newlyTriggered) {
            applyShieldBuffs(player);
         }
      } else if (player.getHealth() > 20.0F && BLOOD_SHIELDS.remove(id) != null
         && player.getAbsorptionAmount() <= shield + 0.01F) {
         player.setAbsorptionAmount(0.0F);
      }
   }

   private static void applyShieldBuffs(Player player) {
      player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, SHIELD_BUFF_TICKS, 1, false, true, true));
      player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, SHIELD_BUFF_TICKS, 1, false, true, true));
      player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, SHIELD_BUFF_TICKS, 1, false, true, true));
      player.addEffect(new MobEffectInstance(MobEffects.SATURATION, SHIELD_BUFF_TICKS, 1, false, true, true));
   }

   private static void drainBloodForSwing(Player player) {
      long time = player.level().getGameTime();
      DrainWindow window = DRAIN_WINDOWS.computeIfAbsent(player.getUUID(), ignored -> new DrainWindow(time));
      if (time - window.startedAt >= 10L) {
         window.startedAt = time;
         window.drained = 0.0F;
      }

      float amount = Math.min(4.0F, 10.0F - window.drained);
      float actual = Math.min(amount, Math.max(0.0F, player.getHealth() - MIN_HEALTH));
      if (actual > 0.0F) {
         player.setHealth(player.getHealth() - actual);
         window.drained += actual;
      }
   }

   private static void tickDomain(Player player) {
      Domain domain = DOMAINS.get(player.getUUID());
      if (domain != null) {
         ServerLevel level = (ServerLevel) player.level();
         if (!player.isAlive()) {
            removeDomain(player);
         } else if (level.getGameTime() >= domain.expiresAt) {
            player.heal(domain.damageDealt * 0.2F);
            removeDomain(player);
         }
         // 领域持续期间的边界、血气与脉冲视觉均由客户端 BloodDomainFx 绘制，服务端不再每 tick 发送粒子
      }
   }

   private static void performDomainAttack(Player player) {
      Domain domain = DOMAINS.get(player.getUUID());
      if (domain != null && player.level() instanceof ServerLevel level) {
         double radius = ModConfig.COMMON.bloodPrison.domain.radius.getValue();
         List<LivingEntity> targets = new ArrayList<>(
            level.getEntitiesOfClass(
               LivingEntity.class,
               new AABB(domain.center, domain.center).inflate(radius),
               targetx -> SlashBladeTargeting.canAttack(player, targetx)
            )
         );
         if (!targets.isEmpty()) {
            LivingEntity target = targets.get(player.getRandom().nextInt(targets.size()));
            Vec3 from = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);

            double angle = player.getRandom().nextDouble() * Math.PI * 2.0;
            player.teleportTo(target.getX() + Math.cos(angle) * 1.5, target.getY(), target.getZ() + Math.sin(angle) * 1.5);

            target.hurt(level.damageSources().indirectMagic(player, player), 20.0F);
            domain.damageDealt += 20.0F;

            level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.75F);
            Vec3 hit = target.position().add(0.0, target.getBbHeight() * 0.58, 0.0);
            FxEvents.send(level, new FxEventPacket(
               FxTypes.BLOOD_DASH,
               from,
               hit.subtract(from),
               1.0F,
               1.0F,
               0,
               player.getRandom().nextLong(),
               player.getId(),
               new int[0]
            ));
         }
      }
   }

   private static void spawnPhantomSwordBurst(ServerLevel level, Player player, LivingEntity target) {
      ModConfig.PhantomBurst config = ModConfig.COMMON.bloodPrison.phantomBurst;
      int swordCount = config.swordCount.getValue();
      double visualScale = config.visualScale.getValue();
      Vec3 center = target.position().add(0.0, target.getBbHeight() * 0.55, 0.0);

      for (int i = 0; i < swordCount; i++) {
         double angle = (Math.PI * 2.0) * i / swordCount;
         Vec3 start = center.add(
            Math.cos(angle) * 4.0 * visualScale,
            (3.0 + i % 3) * visualScale,
            Math.sin(angle) * 4.0 * visualScale
         );
         spawnPhantomSword(level, player, start, center, i);
      }

      float burstRadius = (float) (Math.max(1.2, target.getBbWidth() * config.burstRadiusScale.getValue()) * visualScale);
      int delay = Math.min(255, config.swordDelayTicks.getValue());
      FxEvents.send(level, new FxEventPacket(
         FxTypes.BLOOD_BURST,
         center,
         Vec3.ZERO,
         burstRadius,
         (float) visualScale,
         Math.min(255, swordCount) | delay << 8,
         player.getRandom().nextLong(),
         player.getId(),
         new int[0]
      ));
      level.playSound(null, center.x, center.y, center.z, SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 0.75F, 1.7F);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1.0F, 0.55F);
   }

   private static void spawnPhantomSword(ServerLevel level, Player player, Vec3 start, Vec3 end, int index) {
      EntityAbstractSummonedSword sword = new EntityAbstractSummonedSword(RegistryEvents.SummonedSword, level);
      sword.setOwner(player);
      sword.setShooter(player);
      sword.setColor(-57312);
      sword.setDamage(0.0);
      sword.setNoClip(true);
      sword.setPierce((byte) 0);
      sword.setDelay(ModConfig.COMMON.bloodPrison.phantomBurst.swordDelayTicks.getValue() + index % 4);
      sword.setRoll(index * 36.0F);
      Vec3 direction = end.subtract(start).normalize();
      sword.setPos(start.x, start.y, start.z);
      sword.moveTo(start.x, start.y, start.z, yawToFace(direction), pitchToFace(direction));
      sword.shoot(direction.x, direction.y, direction.z, 2.45F, 0.0F);
      level.addFreshEntity(sword);
   }

   private static void removeDomain(Player player) {
      Domain removed = DOMAINS.remove(player.getUUID());
      if (removed != null) {
         FxSustained.stop(removed.fxHandle);
         if (player instanceof ServerPlayer serverPlayer) {
            ModNetwork.sendBloodPrisonDomain(serverPlayer, 0);
         }
      }
   }

   @SubscribeEvent
   public static void onPlayerLogout(PlayerLoggedOutEvent event) {
      clearPlayerState(event.getEntity());
   }

   @SubscribeEvent
   public static void onPlayerChangedDimension(PlayerChangedDimensionEvent event) {
      clearPlayerState(event.getEntity());
   }

   private static void clearPlayerState(Player player) {
      UUID id = player.getUUID();
      HAS_BLOOD_PRISON_CACHE.remove(id);
      LAST_BLOOD_PRISON_SCAN_TICK.remove(id);
      BLOOD_SHIELDS.remove(id);
      DRAIN_WINDOWS.remove(id);
      MARKS.remove(id);
      removeDomain(player);
   }

   private static float yawToFace(Vec3 direction) {
      return (float) (Mth.atan2(direction.x, direction.z) * 180.0F / (float) Math.PI);
   }

   private static float pitchToFace(Vec3 direction) {
      double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
      return (float) (-Mth.atan2(direction.y, horizontal) * 180.0F / (float) Math.PI);
   }

   private static final class Domain {
      private final Vec3 center;
      private final long expiresAt;
      private final int fxHandle;
      private float damageDealt;

      private Domain(Vec3 center, long expiresAt, int fxHandle) {
         this.center = center;
         this.expiresAt = expiresAt;
         this.fxHandle = fxHandle;
      }
   }

   private static final class DrainWindow {
      private long startedAt;
      private float drained;

      private DrainWindow(long startedAt) {
         this.startedAt = startedAt;
      }
   }
}
