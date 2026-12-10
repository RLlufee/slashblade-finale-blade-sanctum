package QWQ.QingYi.annihilationblade.stellaris.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render.FxTypes;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.render.network.FxSustainPacket;
import QWQ.QingYi.annihilationblade.stellaris.fx.curvature.CurvatureCollapseFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.curvature.CurvatureDomainFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.entropy.EntropyHeatDeathFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.entropy.EntropyStackFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.gamma_burst.GammaBurstFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.string_cut.StringCutFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.vacuum.VacuumCollapseFx;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎（Stellaris Engine）客户端网络特效事件分发中心（Step 4.1 公共底座）。
 * <p>
 * 负责将服务端广播的 {@link FxEventPacket} 与 {@link FxSustainPacket} 中归属星穹引擎的
 * {@link FxTypes}{@code .STELLARIS_*} 编号路由至 {@link StellarisManager}，
 * 完整支持池化单例吸收、一次性瞬发与持续句柄 {@code START / UPDATE / STOP} 生命周期，
 * 与旧版 {@code FxPipeline} 彻底隔离且沿用协议版本 {@code "17"}。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisClientDispatcher {
   /** 池化单例吸收器表（接收事件包后自行复用现有池化实例或向 StellarisManager 注册新实例）。 */
   private static final Int2ObjectOpenHashMap<BiConsumer<ClientLevel, FxEventPacket>> POOLED_HANDLERS = new Int2ObjectOpenHashMap<>();
   /** 标准一次性 / 持续特效工厂表。 */
   private static final Int2ObjectOpenHashMap<BiFunction<ClientLevel, FxEventPacket, StellarisEffect>> FACTORIES = new Int2ObjectOpenHashMap<>();

   static {
      // Step 4.1：SE 1 熵增蚀解叠层全息标尺（池化单例合批，支持同屏最多 48 个受蚀目标）
      POOLED_HANDLERS.put(FxTypes.STELLARIS_ENTROPY_STACK, EntropyStackFx::absorbOrCreate);
      // Step 4.2：SE 1 满层热寂归零终幕（0~6t 锁纯白 0.00 K + 热寂泡双输出寒霜焦散 + 3D Voronoi 晶裂 + 心脏薄盘 + Starlink 星座）
      FACTORIES.put(FxTypes.STELLARIS_HEAT_DEATH, EntropyHeatDeathFx::fromPacket);
      // Step 4.3+4.4：SE 2 真·物理宇宙弦切（贯穿天地交叉宇宙弦 + 尺度 2 强反色裂缝 + Gott 景深双像 + 重连闭合环 + 四极引力波 + 四瓣碎裂）
      POOLED_HANDLERS.put(FxTypes.STELLARIS_STRING_CUT, StringCutFx::handlePacket);
      // Step 5.1+：SE 3 伽马霆爆（Stage 2e 天顶立体星海裂口 + 3 层反旋 3D 圆管浮雕聚焦阵 + 先导校准几何 + 3×3 轴吸附地表遥测与预照亮）
      FACTORIES.put(FxTypes.STELLARIS_GAMMA_BURST, GammaBurstFx::fromPacket);
      // Step 6.1~6.2：SE 4 曲率撕裂持续随身领域（Stage 1b 明暗焦散 + 64×64 3D 漏斗 + 双交叉约束环 + 双层时膨）
      FACTORIES.put(FxTypes.STELLARIS_CURVATURE_DOMAIN, CurvatureDomainFx::fromPacket);
      // Step 6.3：SE 4 满层虫洞坍缩终幕（6t 同步捏缩 + 多虫洞防互吞解析透镜 + 3D 切地压波 + Stage 4c 2D Verlet 物理曲率波纹）
      POOLED_HANDLERS.put(FxTypes.STELLARIS_CURVATURE_COLLAPSE, CurvatureCollapseFx::handlePacket);
      // Step 7.1+：SA 真空衰变·坍缩（184t 七幕星穹交响：全天 360° 立体星海穹顶 × 2×2 棋盘 Beer-Powder 体积云洞 × 浑天仪升空 × 薄膜真空泡 × 测地线黑洞）
      FACTORIES.put(FxTypes.STELLARIS_VACUUM_COLLAPSE, VacuumCollapseFx::fromPacket);
   }

   private StellarisClientDispatcher() {
   }

   /** 判断给定特效类型编号是否已由星穹引擎接管分发。 */
   public static boolean handles(int fxType) {
      return POOLED_HANDLERS.containsKey(fxType) || FACTORIES.containsKey(fxType);
   }

   /** 分发一次性（或池化吸收型）特效事件包；返回 {@code true} 表示已由星穹引擎消费。 */
   public static boolean handleEvent(FxEventPacket packet) {
      if (packet == null || !handles(packet.type())) {
         return false;
      }
      if (!packet.hasFinitePayload()) {
         Annihilationblade.LOGGER.warn("[Stellaris Engine] Rejected event packet type={} with non-finite geometry", packet.type());
         return true;
      }
      ClientLevel level = Minecraft.getInstance().level;
      if (level == null) {
         return true;
      }
      BiConsumer<ClientLevel, FxEventPacket> pooled = POOLED_HANDLERS.get(packet.type());
      if (pooled != null) {
         pooled.accept(level, packet);
         return true;
      }
      BiFunction<ClientLevel, FxEventPacket, StellarisEffect> factory = FACTORIES.get(packet.type());
      if (factory != null) {
         StellarisEffect effect = factory.apply(level, packet);
         if (effect != null) {
            StellarisManager.add(effect);
         }
         return true;
      }
      return false;
   }

   /**
    * 分发持续同步特效包（{@code START / UPDATE / STOP}）；
    * 返回 {@code true} 表示该句柄或事件类型归属星穹引擎且已被消费。
    */
   public static boolean handleSustain(FxSustainPacket packet) {
      if (packet == null) {
         return false;
      }
      boolean isStellarisStart = packet.action() == FxSustainPacket.START
         && packet.event() != null
         && handles(packet.event().type());
      StellarisEffect existing = StellarisManager.sustained(packet.handle());
      if (!isStellarisStart && existing == null) {
         return false;
      }

      ClientLevel level = Minecraft.getInstance().level;
      if (level == null) {
         return true;
      }
      if (packet.event() != null && !packet.event().hasFinitePayload()) {
         Annihilationblade.LOGGER.warn("[Stellaris Engine] Rejected sustain packet handle={} with non-finite geometry", packet.handle());
         return true;
      }
      if ((packet.action() == FxSustainPacket.START || packet.action() == FxSustainPacket.UPDATE)
         && (packet.elapsed() < 0 || packet.duration() < 0)) {
         Annihilationblade.LOGGER.warn("[Stellaris Engine] Rejected sustain packet handle={} with negative timing", packet.handle());
         return true;
      }

      switch (packet.action()) {
         case FxSustainPacket.START -> {
            FxEventPacket event = packet.event();
            if (event == null) {
               return true;
            }
            StellarisEffect created = createFromFactory(level, event);
            if (created != null) {
               created.bindSustained(packet.handle(), packet.elapsed(), packet.duration());
               StellarisManager.add(created);
            }
         }
         case FxSustainPacket.UPDATE -> {
            if (existing != null && packet.event() != null) {
               existing.onSustainedUpdate(level, packet.event());
            }
         }
         case FxSustainPacket.STOP -> {
            if (existing != null) {
               existing.onSustainedStop();
            }
         }
         default -> Annihilationblade.LOGGER.warn("[Stellaris Engine] Unknown sustain action {}", packet.action());
      }
      return true;
   }

   @Nullable
   private static StellarisEffect createFromFactory(ClientLevel level, FxEventPacket packet) {
      BiFunction<ClientLevel, FxEventPacket, StellarisEffect> factory = FACTORIES.get(packet.type());
      return factory == null ? null : factory.apply(level, packet);
   }
}
