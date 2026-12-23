package qwq.qingyi.annihilationblade.client.mixin;

import mods.flammpfeil.slashblade.client.renderer.special.state.BladeItemRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import qwq.qingyi.annihilationblade.client.render.BladeItemRenderStateAccess;

/**
 * 为 {@link BladeItemRenderState} 附加模组专属刀身类型与物品栈身份哈希，供 {@code RenderOverrideEvent} O(1) 识别。
 */
@Mixin(BladeItemRenderState.class)
public abstract class BladeItemRenderStateMixin implements BladeItemRenderStateAccess {
    @Unique
    private int abex$bladeKind = KIND_NONE;

    @Unique
    private int abex$stackIdentityHash;

    @Override
    public int abex$getBladeKind() {
        return this.abex$bladeKind;
    }

    @Override
    public void abex$setBladeKind(int kind) {
        this.abex$bladeKind = kind;
    }

    @Override
    public int abex$getStackIdentityHash() {
        return this.abex$stackIdentityHash;
    }

    @Override
    public void abex$setStackIdentityHash(int hash) {
        this.abex$stackIdentityHash = hash;
    }
}
