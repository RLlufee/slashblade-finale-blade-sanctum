package QWQ.QingYi.annihilationblade.render;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.network.ModNetwork;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.render.network.FxSustainPacket;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.network.PacketDistributor;

/**
 * 持续特效的服务端权威管理（结界、领域、光环等持续数秒的效果）。
 * <p>
 * 服务端持有每个持续特效的句柄、事件数据与已运行 tick：
 * <ul>
 *   <li>开始时发送给范围内玩家；之后每 {@value #SYNC_INTERVAL} tick 检查一次，把 START（带已运行时间）补发给新进入范围的玩家。</li>
 *   <li>可随时 {@link #update} 位置/半径等参数，或 {@link #stop} 提前结束。</li>
 *   <li>到期后服务端自行移除记录；客户端按 duration 自行结束，无需额外通知。</li>
 * </ul>
 * 设计参考了 UsefulMagic（GPL-3.0，CooStack）「服务端渲染实体」的同步思路，代码为自行实现。
 */
@EventBusSubscriber(modid = Annihilationblade.MODID)
public final class FxSustained {
   private static final int SYNC_INTERVAL = 10;
   private static final double VIEW_MARGIN = 192.0;
   private static final Int2ObjectOpenHashMap<Entry> ACTIVE = new Int2ObjectOpenHashMap<>();
   private static int nextHandle = 1;

   private FxSustained() {
   }

   /**
    * 开始一个持续特效。
    *
    * @param duration 持续 tick（客户端会额外播放自己的收尾动画）
    * @return 句柄，用于后续 update / stop
    */
   public static int start(ServerLevel level, FxEventPacket event, int duration) {
      return startInternal(level, event, Math.max(1, duration), false);
   }

   /**
    * 开始一个无限持久的随身/开关型持续特效（如 SE 4「曲率撕裂」领域）：
    * 不会因 {@code age >= duration} 自动超时，仅由显式 {@link #stop(int)}、停服或持有者失效结束。
    * 发包保持 {@code PROTOCOL_VERSION = "17"}，客户端以 {@code duration == 0} 识别无限持续态。
    */
   public static int startIndefinite(ServerLevel level, FxEventPacket event) {
      return startInternal(level, event, 0, true);
   }

   private static int startInternal(ServerLevel level, FxEventPacket event, int duration, boolean indefinite) {
      int handle = nextHandle++;
      if (nextHandle == Integer.MAX_VALUE) {
         nextHandle = 1;
      }
      Entry entry = new Entry(handle, level, event, duration, indefinite);
      ACTIVE.put(handle, entry);
      entry.syncViewers();
      return handle;
   }

   /**
    * 增量更新持续特效（如断空每闪、裂界跳点、归墟处决、幻影齐爆）：
    * 保留初始 {@code startEvent} 不被覆盖，仅记录最新增量包供中途进视野玩家在 START 后补发。
    */
   public static void update(int handle, FxEventPacket event) {
      Entry entry = ACTIVE.get(handle);
      if (entry == null) {
         return;
      }
      entry.latestUpdate = event;
      FxSustainPacket packet = FxSustainPacket.update(handle, event);
      for (ServerPlayer player : entry.onlineViewers()) {
         ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
      }
   }

   /**
    * 全量快照更新持续特效（如虚无权域每阶段完整目标列表）：
    * 直接用最新完整快照替换 {@code startEvent}，中途进视野玩家仅需收到最新完整快照即可。
    */
   public static void updateSnapshot(int handle, FxEventPacket event) {
      Entry entry = ACTIVE.get(handle);
      if (entry == null) {
         return;
      }
      entry.startEvent = event;
      entry.latestUpdate = null;
      FxSustainPacket packet = FxSustainPacket.update(handle, event);
      for (ServerPlayer player : entry.onlineViewers()) {
         ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
      }
   }

   public static void stop(int handle) {
      Entry entry = ACTIVE.remove(handle);
      if (entry == null) {
         return;
      }
      FxSustainPacket packet = FxSustainPacket.stop(handle);
      for (ServerPlayer player : entry.onlineViewers()) {
         ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
      }
   }

   /**
    * 将指定持续特效的时间轴仅向前快进至 {@code targetAge} 并广播给全体当前可见玩家
    * （同时更新服务端记录的 {@code age}，确保中途进入视野的玩家也能收到同步后的进度）。
    */
   public static void fastForward(int handle, int targetAge) {
      Entry entry = ACTIVE.get(handle);
      if (entry == null) {
         return;
      }
      int clamped = entry.indefinite ? Math.max(0, targetAge) : Math.max(0, Math.min(targetAge, Math.max(0, entry.duration - 1)));
      if (clamped <= entry.age) {
         return;
      }
      entry.age = clamped;
      FxSustainPacket packet = FxSustainPacket.syncAge(handle, entry.age, entry.duration);
      for (ServerPlayer player : entry.onlineViewers()) {
         ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
      }
   }

   public static boolean isActive(int handle) {
      return ACTIVE.containsKey(handle);
   }

   @SubscribeEvent
   public static void onServerTick(TickEvent.ServerTickEvent event) {
      if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) {
         return;
      }
      Iterator<Entry> iterator = ACTIVE.values().iterator();
      while (iterator.hasNext()) {
         Entry entry = iterator.next();
         entry.age++;
         if (!entry.indefinite && entry.age >= entry.duration) {
            iterator.remove();
         } else if (entry.age % SYNC_INTERVAL == 0) {
            entry.syncViewers();
         }
      }
   }

   @SubscribeEvent
   public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
      UUID id = event.getEntity().getUUID();
      for (Entry entry : ACTIVE.values()) {
         entry.viewers.remove(id);
      }
   }

   @SubscribeEvent
   public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
      UUID id = event.getEntity().getUUID();
      for (Entry entry : ACTIVE.values()) {
         entry.viewers.remove(id);
      }
   }

   @SubscribeEvent
   public static void onServerStopping(ServerStoppingEvent event) {
      ACTIVE.clear();
   }

   private static final class Entry {
      final int handle;
      final ServerLevel level;
      final int duration;
      final boolean indefinite;
      final Set<UUID> viewers = new HashSet<>();
      FxEventPacket startEvent;
      FxEventPacket latestUpdate;
      int age;

      Entry(int handle, ServerLevel level, FxEventPacket event, int duration, boolean indefinite) {
         this.handle = handle;
         this.level = level;
         this.startEvent = event;
         this.duration = duration;
         this.indefinite = indefinite;
      }

      double viewRange() {
         FxEventPacket ref = this.latestUpdate != null ? this.latestUpdate : this.startEvent;
         return Math.max(Math.max(this.startEvent.radius(), ref.radius()), Math.max(this.startEvent.scale(), ref.scale())) + VIEW_MARGIN;
      }

      /**
       * 动态维护可视玩家集合：以最新快照的 {@code origin} 计算可视距离，
       * 为新进入视野的玩家补发 START + 最新 UPDATE，并对已远离视野的联机旁观者清理并发 STOP 防止残留幽灵特效。
       */
      void syncViewers() {
         FxEventPacket ref = this.latestUpdate != null ? this.latestUpdate : this.startEvent;
         Vec3 origin = ref.origin();
         double range = this.viewRange();
         double rangeSqr = range * range;
         double leaveRange = range + 32.0;
         double leaveRangeSqr = leaveRange * leaveRange;

         if (!this.viewers.isEmpty()) {
            Iterator<UUID> it = this.viewers.iterator();
            while (it.hasNext()) {
               UUID id = it.next();
               ServerPlayer existing = this.level.getServer().getPlayerList().getPlayer(id);
               if (existing == null || existing.level() != this.level) {
                  it.remove();
                  continue;
               }
               double dx = existing.getX() - origin.x;
               double dz = existing.getZ() - origin.z;
               if (dx * dx + dz * dz > leaveRangeSqr) {
                  it.remove();
                  ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> existing), FxSustainPacket.stop(this.handle));
               }
            }
         }

         for (ServerPlayer player : this.level.players()) {
            if (this.viewers.contains(player.getUUID())) {
               continue;
            }
            double dx = player.getX() - origin.x;
            double dz = player.getZ() - origin.z;
            if (dx * dx + dz * dz <= rangeSqr) {
               this.viewers.add(player.getUUID());
               ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), FxSustainPacket.start(this.handle, this.age, this.duration, this.startEvent));
               if (this.latestUpdate != null) {
                  ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), FxSustainPacket.update(this.handle, this.latestUpdate));
               }
            }
         }
      }

      Iterable<ServerPlayer> onlineViewers() {
         Set<ServerPlayer> players = new HashSet<>();
         for (UUID id : this.viewers) {
            ServerPlayer player = this.level.getServer().getPlayerList().getPlayer(id);
            if (player != null && player.level() == this.level) {
               players.add(player);
            }
         }
         return players;
      }
   }
}
