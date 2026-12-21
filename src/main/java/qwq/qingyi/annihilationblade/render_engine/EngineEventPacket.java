package qwq.qingyi.annihilationblade.render_engine;

import net.minecraft.world.phys.Vec3;

/**
 * 渲染引擎通用的客户端特效事件载荷只读契约（共享接口，服务端安全）。
 * <p>
 * 由网络包（如 {@code FxEventPacket}）实现，使 {@code render_engine} 无需反向依赖旧网络包实现类。
 * 注：为避免与 {@code CustomPacketPayload#type()} 冲突，特效类型编号统一命名为 {@link #fxType()}。
 */
public interface EngineEventPacket {
    int fxType();

    Vec3 origin();

    Vec3 direction();

    float radius();

    float scale();

    int intParam();

    long seed();

    int casterId();

    int[] entityIds();

    int[] targetTicks();

    boolean hasFinitePayload();
}
