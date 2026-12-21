package qwq.qingyi.annihilationblade.client.render;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * 独立承载 Fabric {@link RenderStateDataKey} 常量（严禁直接定义为 Mixin 类的非 private static 字段）。
 */
public final class RenderStateKeys {
    public static final RenderStateDataKey<LivingEntity> AVATAR_ENTITY_REF =
            RenderStateDataKey.create(() -> "annihilationbladeex:avatar_entity_ref");

    public static final RenderStateDataKey<Boolean> ENTITY_SUPPRESSED =
            RenderStateDataKey.create(() -> "annihilationbladeex:entity_suppressed");

    public static final RenderStateDataKey<Entity> ENTITY_STASIS_REF =
            RenderStateDataKey.create(() -> "annihilationbladeex:entity_stasis_ref");

    public static final RenderStateDataKey<Boolean> SLASH_EFFECT_INTERCEPTED =
            RenderStateDataKey.create(() -> "annihilationbladeex:slash_effect_intercepted");

    public static final RenderStateDataKey<Boolean> SUMMONED_SWORD_INTERCEPTED =
            RenderStateDataKey.create(() -> "annihilationbladeex:summoned_sword_intercepted");

    private RenderStateKeys() {
    }
}
