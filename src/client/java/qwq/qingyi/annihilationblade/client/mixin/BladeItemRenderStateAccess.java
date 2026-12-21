package qwq.qingyi.annihilationblade.client.mixin;

/**
 * 挂接至 {@code BladeItemRenderState} 的模组刀身身份标识访问器（Phase 6 / Phase 7 共用）。
 */
public interface BladeItemRenderStateAccess {
    int KIND_NONE = 0;
    int KIND_STELLARIS = 1;
    int KIND_TERMINUS = 2;

    int abex$getBladeKind();

    void abex$setBladeKind(int kind);

    int abex$getStackIdentityHash();

    void abex$setStackIdentityHash(int hash);
}
