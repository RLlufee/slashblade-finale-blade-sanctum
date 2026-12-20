package QWQ.QingYi.annihilationblade.annihilation_blade.dimension;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.item.AnnihilationBladeItemSupport;
import QWQ.QingYi.annihilationblade.registry.ModSounds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * 湮灭之刃 Step T5.5 四维超立方体维度（{@code annihilationblade:tesseract_4d}）服务端权威传送与物理守护管理器。
 * <p>
 * <ul>
 *   <li>接收 SA「空间破碎·万象裂隙」余韵中心主裂隙锚点；持湮灭之刃走入裂隙即安全跨维进入四维超立方体；</li>
 *   <li>将进入前的精确原世界维度与坐标写入 {@code player.getPersistentData()}，即使重登/重启服务器也可无损返程；</li>
 *   <li>在四维空间内按需构建极简黑曜×遮光玻璃星象观测锚台（零视野遮挡，脚下直视无限深渊），提供非欧垂向循环折跃、
 *       摔落/虚空伤害完全免疫，以及走入中庭归返裂隙或执行 {@code /tesseract return} 的双保险归返。</li>
 * </ul>
 */
@EventBusSubscriber(modid = Annihilationblade.MODID)
public final class TesseractPortalManager {
   private static final String TAG_ANCHOR = "annihilationblade_tesseract_return";
   private static final String TAG_DIM = "dim";
   private static final String TAG_X = "x";
   private static final String TAG_Y = "y";
   private static final String TAG_Z = "z";
   private static final String TAG_YAW = "yaw";
   private static final String TAG_PITCH = "pitch";

   private static final int PORTAL_COOLDOWN_TICKS = 60;
   private static final double ENTRY_RADIUS_SQ = 2.25 * 2.25;
   private static final double RETURN_RADIUS_SQ = 2.35 * 2.35;
   private static final double VERTICAL_WRAP_MIN_Y = 8.0;
   private static final double VERTICAL_WRAP_MAX_Y = 184.0;
   private static final double VERTICAL_WRAP_SPAN = 112.0;

   private static final List<ActiveRiftAnchor> ACTIVE_RIFTS = new ArrayList<>();
   private static final Map<UUID, Long> TELEPORT_COOLDOWN_UNTIL = new HashMap<>();

   private record ActiveRiftAnchor(ResourceKey<Level> dimension, Vec3 pos, long expireGameTick) {
   }

   private TesseractPortalManager() {
   }

   /** 由 SA 服务端在实景余韵主裂隙成形时注册可进入的四维维度锚点。 */
   public static void registerAftermathRift(ServerLevel level, Vec3 center, int durationTicks) {
      if (level == null || center == null || durationTicks <= 0 || TesseractDimension.isTesseract(level)) {
         return;
      }
      long now = level.getServer().overworld().getGameTime();
      int clamped = Math.max(20, Math.min(2400, durationTicks));
      ACTIVE_RIFTS.removeIf(r -> r.expireGameTick <= now);
      if (ACTIVE_RIFTS.size() >= 8) {
         ACTIVE_RIFTS.remove(0);
      }
      ACTIVE_RIFTS.add(new ActiveRiftAnchor(level.dimension(), center, now + clamped));
   }

   /** 将玩家安全传送进入四维超立方体空间，并持久化保存原世界返程锚点。 */
   public static boolean enterTesseract(ServerPlayer player) {
      if (player == null || player.level().isClientSide || TesseractDimension.isTesseract(player.level())) {
         return false;
      }
      MinecraftServer server = player.getServer();
      if (server == null) {
         return false;
      }
      ServerLevel dest = server.getLevel(TesseractDimension.LEVEL_KEY);
      if (dest == null) {
         player.sendSystemMessage(Component.translatable("message.annihilationblade.tesseract.unavailable"));
         return false;
      }

      saveReturnAnchor(player);
      ensureObservationPlatform(dest);
      setCooldown(player, server);

      player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.TERMINUS_TESSERACT_PORTAL_ENTER.get(), SoundSource.PLAYERS, 0.95F, 1.0F);
      Entity moved = player.changeDimension(dest, fixedTeleporter(TesseractDimension.SPAWN_POS, 180.0F, -4.0F));
      if (moved instanceof ServerPlayer sp) {
         sp.fallDistance = 0.0F;
         sp.setDeltaMovement(Vec3.ZERO);
         sp.hurtMarked = true;
         dest.playSound(null, sp.getX(), sp.getY(), sp.getZ(), ModSounds.TERMINUS_TESSERACT_PORTAL_ENTER.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
         sp.displayClientMessage(Component.translatable("message.annihilationblade.tesseract.entered"), true);
         return true;
      }
      return false;
   }

   /** 将玩家从四维空间安全送回进入前保存的原世界精确坐标（无记录时安全返回主世界出生点）。 */
   public static boolean returnFromTesseract(ServerPlayer player) {
      if (player == null || player.level().isClientSide || !TesseractDimension.isTesseract(player.level())) {
         return false;
      }
      MinecraftServer server = player.getServer();
      if (server == null) {
         return false;
      }

      ServerLevel targetLevel = server.overworld();
      Vec3 targetPos = Vec3.atBottomCenterOf(targetLevel.getSharedSpawnPos()).add(0.0, 0.5, 0.0);
      float targetYaw = player.getYRot();
      float targetPitch = player.getXRot();

      CompoundTag persistent = player.getPersistentData();
      if (persistent.contains(TAG_ANCHOR)) {
         CompoundTag anchor = persistent.getCompound(TAG_ANCHOR);
         ResourceLocation dimId = ResourceLocation.tryParse(anchor.getString(TAG_DIM));
         if (dimId != null) {
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimId);
            ServerLevel resolved = server.getLevel(key);
            if (resolved != null && !TesseractDimension.isTesseract(resolved)) {
               targetLevel = resolved;
               targetPos = new Vec3(anchor.getDouble(TAG_X), anchor.getDouble(TAG_Y), anchor.getDouble(TAG_Z));
               targetYaw = anchor.getFloat(TAG_YAW);
               targetPitch = anchor.getFloat(TAG_PITCH);
            }
         }
      }

      Vec3 safePos = findSafeReturnPos(targetLevel, targetPos);
      setCooldown(player, server);

      player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.TERMINUS_TESSERACT_PORTAL_EXIT.get(), SoundSource.PLAYERS, 0.95F, 1.0F);
      Entity moved = player.changeDimension(targetLevel, fixedTeleporter(safePos, targetYaw, targetPitch));
      if (moved instanceof ServerPlayer sp) {
         sp.fallDistance = 0.0F;
         sp.setDeltaMovement(Vec3.ZERO);
         sp.hurtMarked = true;
         targetLevel.playSound(null, sp.getX(), sp.getY(), sp.getZ(), ModSounds.TERMINUS_TESSERACT_PORTAL_EXIT.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
         sp.displayClientMessage(Component.translatable("message.annihilationblade.tesseract.returned"), true);
         return true;
      }
      return false;
   }

   /** 返回玩家当前保存的返程锚点描述字符串（供 /tesseract info 查询）。 */
   public static String describeReturnAnchor(ServerPlayer player) {
      CompoundTag persistent = player.getPersistentData();
      if (!persistent.contains(TAG_ANCHOR)) {
         return "overworld spawn (default)";
      }
      CompoundTag anchor = persistent.getCompound(TAG_ANCHOR);
      return String.format(
         java.util.Locale.ROOT,
         "%s @ (%.1f, %.1f, %.1f)",
         anchor.getString(TAG_DIM),
         anchor.getDouble(TAG_X),
         anchor.getDouble(TAG_Y),
         anchor.getDouble(TAG_Z)
      );
   }

   @SubscribeEvent
   public static void onServerTick(TickEvent.ServerTickEvent event) {
      if (event.phase != TickEvent.Phase.END) {
         return;
      }
      MinecraftServer server = event.getServer();
      if (server == null) {
         return;
      }
      long now = server.overworld().getGameTime();
      if ((now & 3L) != 0L) {
         return;
      }

      if (!ACTIVE_RIFTS.isEmpty()) {
         ACTIVE_RIFTS.removeIf(r -> r.expireGameTick <= now);
      }

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (!player.isAlive() || player.isSpectator()) {
            continue;
         }
         if (TesseractDimension.isTesseract(player.level())) {
            tickInsideTesseract(player, now);
         } else if (!ACTIVE_RIFTS.isEmpty() && !isOnCooldown(player, now)) {
            checkEntryRift(player);
         }
      }
   }

   @SubscribeEvent
   public static void onFall(LivingFallEvent event) {
      if (TesseractDimension.isTesseract(event.getEntity().level())) {
         event.setDamageMultiplier(0.0F);
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onAttack(LivingAttackEvent event) {
      if (TesseractDimension.isTesseract(event.getEntity().level())
         && (event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD) || event.getSource().is(DamageTypes.FALL))) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onServerStopping(ServerStoppingEvent event) {
      ACTIVE_RIFTS.clear();
      TELEPORT_COOLDOWN_UNTIL.clear();
   }

   private static void tickInsideTesseract(ServerPlayer player, long now) {
      player.fallDistance = 0.0F;

      // 1. 非欧垂向循环空间：跌入下层深渊或升入极顶时无痛平滑折跃，模拟无限循环的四维超立方体竖井
      if (player.getY() < VERTICAL_WRAP_MIN_Y) {
         player.teleportTo(player.getX(), player.getY() + VERTICAL_WRAP_SPAN, player.getZ());
         player.fallDistance = 0.0F;
      } else if (player.getY() > VERTICAL_WRAP_MAX_Y) {
         player.teleportTo(player.getX(), player.getY() - VERTICAL_WRAP_SPAN, player.getZ());
         player.fallDistance = 0.0F;
      }

      // 2. 走入中庭归返主空间裂隙自动返回原世界
      if (!isOnCooldown(player, now)) {
         Vec3 eyeCenter = player.position().add(0.0, 1.0, 0.0);
         if (eyeCenter.distanceToSqr(TesseractDimension.RETURN_RIFT_POS) <= RETURN_RADIUS_SQ) {
            returnFromTesseract(player);
         }
      }
   }

   private static void checkEntryRift(ServerPlayer player) {
      if (!isCarryingAnnihilationBlade(player)) {
         return;
      }
      ResourceKey<Level> dim = player.level().dimension();
      Vec3 pPos = player.position().add(0.0, 1.0, 0.0);
      for (int i = 0; i < ACTIVE_RIFTS.size(); i++) {
         ActiveRiftAnchor anchor = ACTIVE_RIFTS.get(i);
         if (!anchor.dimension.equals(dim)) {
            continue;
         }
         Vec3 riftCenter = anchor.pos.add(0.0, 1.8, 0.0);
         if (pPos.distanceToSqr(riftCenter) <= ENTRY_RADIUS_SQ) {
            enterTesseract(player);
            return;
         }
      }
   }

   private static boolean isCarryingAnnihilationBlade(ServerPlayer player) {
      return AnnihilationBladeItemSupport.isAnnihilationBlade(player.getMainHandItem())
         || AnnihilationBladeItemSupport.isAnnihilationBlade(player.getOffhandItem());
   }

   private static void saveReturnAnchor(ServerPlayer player) {
      CompoundTag anchor = new CompoundTag();
      anchor.putString(TAG_DIM, player.level().dimension().location().toString());
      anchor.putDouble(TAG_X, player.getX());
      anchor.putDouble(TAG_Y, player.getY());
      anchor.putDouble(TAG_Z, player.getZ());
      anchor.putFloat(TAG_YAW, player.getYRot());
      anchor.putFloat(TAG_PITCH, player.getXRot());
      player.getPersistentData().put(TAG_ANCHOR, anchor);
   }

   /**
    * 在四维空间中庭 (0, 64, 0) 按需构建极简黑曜十字 × 遮光玻璃观测栈道（通往正北归返裂隙）：
    * 仅占极薄单层，脚下通透俯瞰无尽四维廊道深渊，绝不遮挡星际穿越式高维空间沉浸感。
    */
   private static void ensureObservationPlatform(ServerLevel level) {
      int y = TesseractDimension.PLATFORM_Y;
      BlockPos center = new BlockPos(0, y, 0);
      if (!level.getBlockState(center).isAir()) {
         return;
      }
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            int manhattan = Math.abs(dx) + Math.abs(dz);
            if (manhattan > 3) {
               continue;
            }
            boolean isFrame = (dx == 0 || dz == 0) && manhattan == 2;
            level.setBlock(new BlockPos(dx, y, dz), isFrame ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.TINTED_GLASS.defaultBlockState(), 2);
         }
      }
      // 通往正北 (0, 64, -8) 归返裂隙的极简透明观察浮桥
      for (int dz = -3; dz >= -8; dz--) {
         level.setBlock(new BlockPos(0, y, dz), dz == -8 ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.TINTED_GLASS.defaultBlockState(), 2);
      }
   }

   private static Vec3 findSafeReturnPos(ServerLevel level, Vec3 desired) {
      BlockPos base = BlockPos.containing(desired.x, desired.y, desired.z);
      if (isStandable(level, base)) {
         return desired;
      }
      for (int dy = 1; dy <= 12; dy++) {
         BlockPos up = base.above(dy);
         if (isStandable(level, up)) {
            return new Vec3(desired.x, up.getY() + 0.05, desired.z);
         }
      }
      return desired;
   }

   private static boolean isStandable(ServerLevel level, BlockPos feet) {
      return !level.getBlockState(feet).blocksMotion() && !level.getBlockState(feet.above()).blocksMotion();
   }

   private static boolean isOnCooldown(ServerPlayer player, long now) {
      Long until = TELEPORT_COOLDOWN_UNTIL.get(player.getUUID());
      return until != null && now < until;
   }

   private static void setCooldown(ServerPlayer player, MinecraftServer server) {
      TELEPORT_COOLDOWN_UNTIL.put(player.getUUID(), server.overworld().getGameTime() + PORTAL_COOLDOWN_TICKS);
   }

   private static ITeleporter fixedTeleporter(Vec3 dest, float yaw, float pitch) {
      return new ITeleporter() {
         @Override
         public Entity placeEntity(Entity entity, ServerLevel currentWorld, ServerLevel destWorld, float entityYaw, Function<Boolean, Entity> repositionEntity) {
            Entity placed = repositionEntity.apply(false);
            placed.setYRot(yaw);
            placed.setXRot(pitch);
            placed.teleportTo(dest.x, dest.y, dest.z);
            placed.setDeltaMovement(Vec3.ZERO);
            placed.fallDistance = 0.0F;
            return placed;
         }

         @Override
         public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
            return new PortalInfo(dest, Vec3.ZERO, yaw, pitch);
         }

         @Override
         public boolean playTeleportSound(ServerPlayer player, ServerLevel sourceWorld, ServerLevel destWorld) {
            return false;
         }
      };
   }
}
