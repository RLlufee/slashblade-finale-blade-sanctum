package QWQ.QingYi.annihilationblade.render_engine;

import net.minecraft.world.phys.Vec3;

/**
 * 渲染引擎通用的客户端特效事件载荷只读契约。
 * <p>
 * 由网络包（如 {@code FxEventPacket}）实现，使 {@code render_engine} 无需反向依赖旧网络包实现类。
 */
public interface EngineEventPacket {
   int type();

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
