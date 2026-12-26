package QWQ.QingYi.annihilationblade.render_engine.ui;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 跨武器交互式 Tooltip 钉选锁态协调器。
 * <p>
 * 统一仲裁无尽星空、湮灭之刃与魔龙夜陨三套自定义 Tooltip 的 Sticky 钉选排他权：
 * 任一武器激活钉选时自动通知其他所有者柔和解除锁定，界面关闭或退出世界时统一广播归零。
 */
@OnlyIn(Dist.CLIENT)
public final class TooltipPinCoordinator {
   public static final TooltipPinCoordinator INSTANCE = new TooltipPinCoordinator();

   public interface PinOwner {
      String ownerId();

      boolean isPinned();

      /** 被其他武器 Tooltip 接管或界面关闭时触发，用于柔和解除自身钉选锁态。 */
      void releasePin(boolean immediate);
   }

   private final Map<String, PinOwner> owners = new ConcurrentHashMap<>();
   @Nullable
   private volatile String activeOwnerId;

   private TooltipPinCoordinator() {
   }

   public void registerOwner(@Nullable PinOwner owner) {
      if (owner == null || owner.ownerId() == null || owner.ownerId().isEmpty()) {
         return;
      }
      this.owners.put(owner.ownerId(), owner);
   }

   public void unregisterOwner(@Nullable String ownerId) {
      if (ownerId == null || ownerId.isEmpty()) {
         return;
      }
      this.owners.remove(ownerId);
      if (ownerId.equals(this.activeOwnerId)) {
         this.activeOwnerId = null;
      }
   }

   /** 声明指定所有者进入钉选态，并通知其他所有已注册的 Tooltip 控制器解除锁定。 */
   public void claimPin(String ownerId, boolean immediateReleaseOthers) {
      if (ownerId == null || ownerId.isEmpty()) {
         return;
      }
      this.activeOwnerId = ownerId;
      for (PinOwner owner : this.owners.values()) {
         if (!ownerId.equals(owner.ownerId()) && owner.isPinned()) {
            owner.releasePin(immediateReleaseOthers);
         }
      }
   }

   /** 指定所有者主动解除钉选时调用。 */
   public void notifyReleased(String ownerId) {
      if (ownerId != null && ownerId.equals(this.activeOwnerId)) {
         this.activeOwnerId = null;
      }
   }

   /** 释放当前全部活跃的 Tooltip 钉选锁态（如 Screen 关闭或退出世界时）。 */
   public void releaseAll(boolean immediate) {
      this.activeOwnerId = null;
      for (PinOwner owner : this.owners.values()) {
         if (owner.isPinned()) {
            owner.releasePin(immediate);
         }
      }
   }

   @Nullable
   public String activeOwnerId() {
      return this.activeOwnerId;
   }

   public boolean isAnyPinned() {
      for (PinOwner owner : this.owners.values()) {
         if (owner.isPinned()) {
            return true;
         }
      }
      return false;
   }
}
