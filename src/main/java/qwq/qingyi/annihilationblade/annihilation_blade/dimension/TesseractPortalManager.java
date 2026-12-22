package qwq.qingyi.annihilationblade.annihilation_blade.dimension;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.annihilation_blade.item.AnnihilationBladeItemSupport;
import qwq.qingyi.annihilationblade.registry.ModSounds;

/**
 * 湮灭之刃四维超立方体维度（{@code annihilationbladeex:tesseract_4d}）服务端权威传送与物理守护管理器（MC 26.1.2 Fabric 适配版）。
 * <p>
 * <ul>
 *   <li>接收 SA「空间破碎·万象裂隙」余韵中心主裂隙锚点；持湮灭之刃走入裂隙即安全跨维进入四维超立方体；</li>
 *   <li>使用 MC 原生 {@link SavedData} 挂载于主世界 {@code SavedDataStorage}，按玩家 UUID 持久化进入前的原世界维度与精确坐标，
 *       跨维度、死亡克隆、重登、重启服务端 100% 不丢失且零玩家 Mixin 侵入；</li>
 *   <li>跨维传送基于 MC 26.1.2 {@link ServerPlayer#teleport(TeleportTransition)}；在四维空间内按需构建极简黑曜×遮光玻璃星象观测锚台，
 *       提供非欧垂向循环折跃、摔落/虚空伤害完全免疫，以及走入中庭归返裂隙或执行 {@code /tesseract return} 的双保险归返。</li>
 * </ul>
 */
public final class TesseractPortalManager {
    private static final int PORTAL_COOLDOWN_TICKS = 60;
    private static final double ENTRY_RADIUS_SQ = 2.25 * 2.25;
    private static final double RETURN_RADIUS_SQ = 2.35 * 2.35;
    private static final double VERTICAL_WRAP_MIN_Y = 8.0;
    private static final double VERTICAL_WRAP_MAX_Y = 184.0;
    private static final double VERTICAL_WRAP_SPAN = 112.0;

    private static final List<ActiveRiftAnchor> ACTIVE_RIFTS = new ArrayList<>();
    private static final Map<UUID, Long> TELEPORT_COOLDOWN_UNTIL = new HashMap<>();
    private static boolean registered;

    private record ActiveRiftAnchor(ResourceKey<Level> dimension, Vec3 pos, long expireGameTick) {
    }

    /** 持久化至主世界 SavedData 的单个玩家返程锚点。 */
    private record ReturnAnchor(String dimId, double x, double y, double z, float yaw, float pitch) {
        static final Codec<ReturnAnchor> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.STRING.fieldOf("dim").forGetter(ReturnAnchor::dimId),
                Codec.DOUBLE.fieldOf("x").forGetter(ReturnAnchor::x),
                Codec.DOUBLE.fieldOf("y").forGetter(ReturnAnchor::y),
                Codec.DOUBLE.fieldOf("z").forGetter(ReturnAnchor::z),
                Codec.FLOAT.fieldOf("yaw").forGetter(ReturnAnchor::yaw),
                Codec.FLOAT.fieldOf("pitch").forGetter(ReturnAnchor::pitch)
        ).apply(inst, ReturnAnchor::new));
    }

    /** 跨重登/跨重启持久化的全体玩家四维返程锚点表。 */
    private static final class ReturnAnchorSavedData extends SavedData {
        static final Codec<ReturnAnchorSavedData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.unboundedMap(Codec.STRING, ReturnAnchor.CODEC)
                        .optionalFieldOf("anchors", Map.of())
                        .forGetter(data -> data.anchors)
        ).apply(inst, ReturnAnchorSavedData::new));

        static final SavedDataType<ReturnAnchorSavedData> TYPE = new SavedDataType<>(
                AnnihilationBladeex.prefix("tesseract_return_anchors"),
                ReturnAnchorSavedData::new,
                CODEC,
                DataFixTypes.LEVEL
        );

        final Map<String, ReturnAnchor> anchors = new HashMap<>();

        ReturnAnchorSavedData() {
        }

        ReturnAnchorSavedData(Map<String, ReturnAnchor> initial) {
            this.anchors.putAll(initial);
        }

        void put(UUID uuid, ReturnAnchor anchor) {
            this.anchors.put(uuid.toString(), anchor);
            this.setDirty();
        }

        ReturnAnchor get(UUID uuid) {
            return this.anchors.get(uuid.toString());
        }
    }

    private TesseractPortalManager() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ServerTickEvents.END_SERVER_TICK.register(TesseractPortalManager::onServerTick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            ACTIVE_RIFTS.clear();
            TELEPORT_COOLDOWN_UNTIL.clear();
        });
    }

    /** 供 {@code AnnihilationFabricEvents#onAllowDamage} 调用：四维空间内完全免疫摔落与虚空伤害。 */
    public static boolean shouldCancelDamage(LivingEntity entity, DamageSource source) {
        return entity != null
                && !entity.level().isClientSide()
                && TesseractDimension.isTesseract(entity.level())
                && (source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.FALL));
    }

    /** 由 SA 服务端在实景余韵主裂隙成形时注册可进入的四维维度锚点。 */
    public static void registerAftermathRift(ServerLevel level, Vec3 center, int durationTicks) {
        if (level == null || center == null || durationTicks <= 0 || TesseractDimension.isTesseract(level)) {
            return;
        }
        MinecraftServer server = level.getServer();
        if (server == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        int clamped = Math.max(20, Math.min(2400, durationTicks));
        ACTIVE_RIFTS.removeIf(r -> r.expireGameTick <= now);
        if (ACTIVE_RIFTS.size() >= 8) {
            ACTIVE_RIFTS.remove(0);
        }
        ACTIVE_RIFTS.add(new ActiveRiftAnchor(level.dimension(), center, now + clamped));
    }

    /** 将玩家安全传送进入四维超立方体空间，并持久化保存原世界返程锚点。 */
    public static boolean enterTesseract(ServerPlayer player) {
        if (player == null || player.level().isClientSide() || TesseractDimension.isTesseract(player.level())) {
            return false;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return false;
        }
        ServerLevel dest = server.getLevel(TesseractDimension.LEVEL_KEY);
        if (dest == null) {
            player.sendSystemMessage(Component.translatable("message.annihilationbladeex.tesseract.unavailable"));
            return false;
        }

        saveReturnAnchor(server, player);
        ensureObservationPlatform(dest);
        setCooldown(player, server);

        player.level().playSound(
                null, player.getX(), player.getY(), player.getZ(),
                ModSounds.TERMINUS_TESSERACT_PORTAL_ENTER, SoundSource.PLAYERS, 0.95F, 1.0F
        );
        ServerPlayer moved = player.teleport(fixedTransition(dest, TesseractDimension.SPAWN_POS, 180.0F, -4.0F));
        if (moved != null) {
            moved.resetFallDistance();
            moved.setDeltaMovement(Vec3.ZERO);
            moved.hurtMarked = true;
            dest.playSound(
                    null, moved.getX(), moved.getY(), moved.getZ(),
                    ModSounds.TERMINUS_TESSERACT_PORTAL_ENTER, SoundSource.PLAYERS, 1.0F, 1.0F
            );
            moved.sendOverlayMessage(Component.translatable("message.annihilationbladeex.tesseract.entered"));
            return true;
        }
        return false;
    }

    /** 将玩家从四维空间安全送回进入前保存的原世界精确坐标（无记录时安全返回主世界出生点）。 */
    public static boolean returnFromTesseract(ServerPlayer player) {
        if (player == null || player.level().isClientSide() || !TesseractDimension.isTesseract(player.level())) {
            return false;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return false;
        }

        ServerLevel targetLevel = server.overworld();
        Vec3 targetPos = Vec3.atBottomCenterOf(targetLevel.getRespawnData().pos()).add(0.0, 0.5, 0.0);
        float targetYaw = player.getYRot();
        float targetPitch = player.getXRot();

        ReturnAnchor saved = getAnchorData(server).get(player.getUUID());
        if (saved != null) {
            Identifier dimId = Identifier.tryParse(saved.dimId());
            if (dimId != null) {
                ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimId);
                ServerLevel resolved = server.getLevel(key);
                if (resolved != null && !TesseractDimension.isTesseract(resolved)) {
                    targetLevel = resolved;
                    targetPos = new Vec3(saved.x(), saved.y(), saved.z());
                    targetYaw = saved.yaw();
                    targetPitch = saved.pitch();
                }
            }
        }

        Vec3 safePos = findSafeReturnPos(targetLevel, targetPos);
        setCooldown(player, server);

        player.level().playSound(
                null, player.getX(), player.getY(), player.getZ(),
                ModSounds.TERMINUS_TESSERACT_PORTAL_EXIT, SoundSource.PLAYERS, 0.95F, 1.0F
        );
        ServerPlayer moved = player.teleport(fixedTransition(targetLevel, safePos, targetYaw, targetPitch));
        if (moved != null) {
            moved.resetFallDistance();
            moved.setDeltaMovement(Vec3.ZERO);
            moved.hurtMarked = true;
            targetLevel.playSound(
                    null, moved.getX(), moved.getY(), moved.getZ(),
                    ModSounds.TERMINUS_TESSERACT_PORTAL_EXIT, SoundSource.PLAYERS, 1.0F, 1.0F
            );
            moved.sendOverlayMessage(Component.translatable("message.annihilationbladeex.tesseract.returned"));
            return true;
        }
        return false;
    }

    /** 返回玩家当前保存的返程锚点描述字符串（供 /tesseract info 查询）。 */
    public static String describeReturnAnchor(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return "overworld spawn (default)";
        }
        ReturnAnchor anchor = getAnchorData(server).get(player.getUUID());
        if (anchor == null) {
            return "overworld spawn (default)";
        }
        return String.format(
                Locale.ROOT,
                "%s @ (%.1f, %.1f, %.1f)",
                anchor.dimId(),
                anchor.x(),
                anchor.y(),
                anchor.z()
        );
    }

    private static void onServerTick(MinecraftServer server) {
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

    private static void tickInsideTesseract(ServerPlayer player, long now) {
        player.resetFallDistance();

        // 1. 非欧垂向循环空间：跌入下层深渊或升入极顶时无痛平滑折跃，模拟无限循环的四维超立方体竖井
        if (player.getY() < VERTICAL_WRAP_MIN_Y) {
            player.teleportTo(player.getX(), player.getY() + VERTICAL_WRAP_SPAN, player.getZ());
            player.resetFallDistance();
        } else if (player.getY() > VERTICAL_WRAP_MAX_Y) {
            player.teleportTo(player.getX(), player.getY() - VERTICAL_WRAP_SPAN, player.getZ());
            player.resetFallDistance();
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

    private static ReturnAnchorSavedData getAnchorData(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(ReturnAnchorSavedData.TYPE);
    }

    private static void saveReturnAnchor(MinecraftServer server, ServerPlayer player) {
        ReturnAnchor anchor = new ReturnAnchor(
                player.level().dimension().identifier().toString(),
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYRot(),
                player.getXRot()
        );
        getAnchorData(server).put(player.getUUID(), anchor);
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

    private static TeleportTransition fixedTransition(ServerLevel destWorld, Vec3 dest, float yaw, float pitch) {
        return new TeleportTransition(destWorld, dest, Vec3.ZERO, yaw, pitch, TeleportTransition.DO_NOTHING);
    }
}
