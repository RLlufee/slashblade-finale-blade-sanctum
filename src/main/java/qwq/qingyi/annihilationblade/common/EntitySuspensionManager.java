package qwq.qingyi.annihilationblade.common;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 全局统一的实体悬停 / 定身（{@code NoGravity} / {@code NoAi}）引用计数管理器（Fabric 26.1.2）。
 * <p>
 * 供「虚无权域」「裂界」「因果坍缩」「归墟回响」四个 SE 共享使用：
 * <ul>
 *   <li>每个实体首次进入受控态时拍摄不可变原始快照，后续叠加持锁不覆写原始状态；</li>
 *   <li>按来源 {@code token} 分别追踪无重力与禁 AI 持锁，任一维度计数归零即精确还原对应属性；</li>
 *   <li>统一在服务端监听实体死亡、离开世界与停服事件，防止留下永久失重/木桩生物。</li>
 * </ul>
 */
public final class EntitySuspensionManager {
    private static final Map<UUID, Entry> ENTRIES = new HashMap<>();

    private EntitySuspensionManager() {
    }

    public static void register() {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> releaseAll(entity));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof LivingEntity living) {
                releaseAll(living);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (Entry entry : ENTRIES.values()) {
                restoreEntry(entry, entry.entity);
            }
            ENTRIES.clear();
        });
    }

    public static void acquire(LivingEntity target, String token, boolean disableGravity, boolean disableAi) {
        if (target == null || token == null || target.level().isClientSide() || (!disableGravity && !disableAi)) {
            return;
        }
        UUID uuid = target.getUUID();
        Entry entry = ENTRIES.get(uuid);
        if (entry == null) {
            entry = new Entry(
                    target,
                    target.isNoGravity(),
                    target instanceof Mob mob && mob.isNoAi(),
                    target.getDeltaMovement()
            );
            ENTRIES.put(uuid, entry);
        } else {
            entry.entity = target;
        }

        if (disableGravity) {
            entry.gravityTokens.add(token);
            target.setNoGravity(true);
        }
        if (disableAi && target instanceof Mob mob) {
            entry.aiTokens.add(token);
            entry.restoreVelocityOnAiRelease = true;
            mob.setNoAi(true);
        }
    }

    public static void release(UUID entityUuid, @Nullable LivingEntity resolved, String token) {
        if (entityUuid == null || token == null) {
            return;
        }
        Entry entry = ENTRIES.get(entityUuid);
        if (entry == null) {
            return;
        }
        if (resolved != null) {
            entry.entity = resolved;
        }

        boolean removedGravity = entry.gravityTokens.remove(token);
        boolean removedAi = entry.aiTokens.remove(token);
        if (!removedGravity && !removedAi) {
            return;
        }

        LivingEntity target = entry.entity;
        if (removedGravity && entry.gravityTokens.isEmpty()) {
            target.setNoGravity(entry.originalNoGravity);
            if (target.isAlive() && !target.isRemoved()) {
                target.hurtMarked = true;
            }
        }
        if (removedAi && entry.aiTokens.isEmpty()) {
            if (target instanceof Mob mob) {
                mob.setNoAi(entry.originalNoAi);
            }
            if (entry.restoreVelocityOnAiRelease && target.isAlive() && !target.isRemoved()) {
                target.setDeltaMovement(entry.originalVelocity);
                target.hurtMarked = true;
            }
        }

        if (entry.gravityTokens.isEmpty() && entry.aiTokens.isEmpty()) {
            ENTRIES.remove(entityUuid);
        }
    }

    public static void releaseAll(LivingEntity target) {
        if (target == null || target.level().isClientSide()) {
            return;
        }
        Entry entry = ENTRIES.remove(target.getUUID());
        if (entry != null) {
            restoreEntry(entry, target);
        }
    }

    public static boolean isManaged(UUID entityUuid) {
        return entityUuid != null && ENTRIES.containsKey(entityUuid);
    }

    public static boolean isHeldByPrefix(UUID entityUuid, String prefix) {
        if (entityUuid == null || prefix == null) {
            return false;
        }
        Entry entry = ENTRIES.get(entityUuid);
        if (entry == null) {
            return false;
        }
        for (String token : entry.gravityTokens) {
            if (token.startsWith(prefix)) {
                return true;
            }
        }
        for (String token : entry.aiTokens) {
            if (token.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static void restoreEntry(Entry entry, LivingEntity target) {
        if (target == null) {
            return;
        }
        if (!entry.gravityTokens.isEmpty()) {
            target.setNoGravity(entry.originalNoGravity);
        }
        if (!entry.aiTokens.isEmpty() && target instanceof Mob mob) {
            mob.setNoAi(entry.originalNoAi);
        }
        if (entry.restoreVelocityOnAiRelease && target.isAlive() && !target.isRemoved()) {
            target.setDeltaMovement(entry.originalVelocity);
            target.hurtMarked = true;
        }
    }

    private static final class Entry {
        LivingEntity entity;
        final boolean originalNoGravity;
        final boolean originalNoAi;
        final Vec3 originalVelocity;
        final Set<String> gravityTokens = new HashSet<>();
        final Set<String> aiTokens = new HashSet<>();
        boolean restoreVelocityOnAiRelease;

        Entry(LivingEntity entity, boolean originalNoGravity, boolean originalNoAi, Vec3 originalVelocity) {
            this.entity = entity;
            this.originalNoGravity = originalNoGravity;
            this.originalNoAi = originalNoAi;
            this.originalVelocity = originalVelocity;
        }
    }
}
