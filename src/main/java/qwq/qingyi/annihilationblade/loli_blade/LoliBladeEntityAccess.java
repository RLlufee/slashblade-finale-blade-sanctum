package qwq.qingyi.annihilationblade.loli_blade;

/**
 * 实体 Mixin 访问接口：为 {@code unsetRemoved} 与更新抑制状态提供零反射访问。
 */
public interface LoliBladeEntityAccess {
   /** 调用 {@code Entity#unsetRemoved()} 恢复被移除实体的存在状态。 */
   void annihilationblade$unsetRemoved();

   /** 查询当前实体是否被萝莉之刃终极抹除禁止更新。 */
   boolean annihilationblade$isUpdateSuppressed();

   /** 设置当前实体是否禁止执行 tick/baseTick 更新。 */
   void annihilationblade$setUpdateSuppressed(boolean suppressed);
}
