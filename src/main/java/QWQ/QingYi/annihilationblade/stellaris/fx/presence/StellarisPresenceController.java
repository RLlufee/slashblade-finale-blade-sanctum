package QWQ.QingYi.annihilationblade.stellaris.fx.presence;

import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.render.client.core.FxCompat;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisShadowProxy;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisDirectorCamera;
/**
 * 纯客户端零封包常驻异象控制器（Step 3.3）。
 * <p>
 * <ul>
 *   <li>每客户端 tick 扫描 96m 内最多 8 位主/副手持有「无尽星空」的玩家，零服务端发包；</li>
 *   <li>自动管理每位玩家的平滑展开/收回弹簧、第一人称 0% 准星遮挡柔隐、低频星尘粒子发射、以及实时光影阴影代理同步；</li>
 *   <li>通过单一 {@link PresenceFx} 单例承载全屏全部玩家，确保单帧固定 ≤2 DrawCall；</li>
 *   <li>为 Step 4~7 技能释放提供 {@link #applySkillOverride(int, float, float, float, float)} 实时翼展超频接口。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisPresenceController {
   public static final StellarisPresenceController INSTANCE = new StellarisPresenceController();

   private static final double MAX_TRACK_DIST_SQ = 96.0 * 96.0;
   private static final int MAX_TRACKED_PLAYERS = StellarisShadowProxy.MAX_PLAYERS;

   private static final class TrackedEntry {
      final int entityId;
      final StellarisPresencePhysics physics = new StellarisPresencePhysics();
      final Vec3[] wingTips = new Vec3[StellarisPresencePhysics.WING_COUNT];
      Player player;
      boolean holdingBlade;
      int missingTicks;
      int particleTick;

      TrackedEntry(int entityId, Player player) {
         this.entityId = entityId;
         this.player = player;
      }
   }

   private final Map<Integer, TrackedEntry> tracked = new HashMap<>();
   private PresenceFx liveFx;
   private int lastVisibleCount;

   private StellarisPresenceController() {
   }

   public void tick(@Nullable ClientLevel level) {
      if (level == null) {
         this.clear();
         return;
      }
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      boolean auraAllowed = cfg.rendererEnabled() && cfg.auraEnabled() && cfg.auraAlpha() > 0.005F;

      for (TrackedEntry entry : this.tracked.values()) {
         entry.holdingBlade = false;
      }

      if (auraAllowed) {
         Minecraft mc = Minecraft.getInstance();
         Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
         for (Player player : level.players()) {
            if (player == null || !player.isAlive() || player.isSpectator() || player.isInvisible()) {
               continue;
            }
            if (player.position().distanceToSqr(camPos) > MAX_TRACK_DIST_SQ) {
               continue;
            }
            if (!InfinityStellarisItemSupport.isHoldingInfinityStellaris(player)) {
               continue;
            }
            TrackedEntry entry = this.tracked.get(player.getId());
            if (entry == null) {
               if (this.tracked.size() >= MAX_TRACKED_PLAYERS) {
                  continue;
               }
               entry = new TrackedEntry(player.getId(), player);
               this.tracked.put(player.getId(), entry);
            }
            entry.player = player;
            entry.holdingBlade = true;
            entry.missingTicks = 0;
         }
      }

      // 回收已完全收拢或离开视野的条目
      Iterator<Map.Entry<Integer, TrackedEntry>> it = this.tracked.entrySet().iterator();
      while (it.hasNext()) {
         TrackedEntry entry = it.next().getValue();
         if (!entry.holdingBlade) {
            entry.missingTicks++;
            boolean removed = entry.player == null || !entry.player.isAlive() || entry.player.isRemoved();
            if (removed || (entry.physics.deploySpring.value <= 0.015F && entry.missingTicks > 6) || entry.missingTicks > 40) {
               it.remove();
            }
         }
      }

      if (!this.tracked.isEmpty()) {
         this.ensureLiveFx();
         // 第一人称且启用光影包时，主通道已 0 耗跳过可见翼网格，此处同步刷新一次纯阴影代理轮廓，低头依然可见脚下真实翼影
         if (FxCompat.shaderPackActive() && !this.hasVisibleGeometry()) {
            StellarisShadowProxy.INSTANCE.beginRecordFrame();
            for (TrackedEntry entry : this.tracked.values()) {
               if (entry.player != null && !entry.player.isRemoved() && entry.player.isAlive()) {
                  entry.physics.updateForPlayer(entry.player, entry.holdingBlade, true, 1.0F);
                  if (entry.physics.deploySpring.value > 0.04F) {
                     StellarisShadowProxy.PlayerSlot slot = StellarisShadowProxy.INSTANCE.acquireForRecord(entry.entityId);
                     recordShadowOnlyWings(slot, entry.physics);
                  }
               }
            }
            StellarisShadowProxy.INSTANCE.commitAndSwap();
         }
      } else {
         this.lastVisibleCount = 0;
         if (StellarisShadowProxy.INSTANCE.activeShadowQuads() > 0) {
            StellarisShadowProxy.INSTANCE.clear();
         }
      }
   }

   private void ensureLiveFx() {
      if (this.liveFx == null || this.liveFx.finished()) {
         this.liveFx = PresenceFx.createLiveControllerFx();
         StellarisManager.add(this.liveFx);
      } else {
         this.liveFx.extendLife(20);
      }
   }

   void onLiveFxRemoved(PresenceFx fx) {
      if (this.liveFx == fx) {
         this.liveFx = null;
      }
   }

   public boolean hasActiveEntries() {
      return !this.tracked.isEmpty();
   }

   /** 若仅本地玩家持有且当前第一人称已完全淡出至 0，则直接短路返回 false，做到第一人称 0.00ms 零耗！ */
   public boolean hasVisibleGeometry() {
      if (this.tracked.isEmpty()) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      boolean isFirstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON
         && !StellarisDirectorCamera.INSTANCE.isDetachedActive();
      int localId = mc.player != null ? mc.player.getId() : Integer.MIN_VALUE;
      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.player == null || entry.player.isRemoved()) {
            continue;
         }
         boolean localFp = isFirstPerson && entry.entityId == localId;
         if (!localFp || entry.physics.fpFadeSpring.value > 0.008F) {
            return true;
         }
      }
      return false;
   }

   /** 构建全屏所有活跃持刀玩家的单批动态 VBO 并原子刷新光影阴影代理双缓冲。 */
   boolean buildFrameBatch(FxFrame frame, StellarisPresenceMeshBuilder builder, float dtSec) {
      if (this.tracked.isEmpty()) {
         this.lastVisibleCount = 0;
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      boolean directorDetached = StellarisDirectorCamera.INSTANCE.isDetachedActive();
      boolean snapLocalPresence = directorDetached && StellarisDirectorCamera.INSTANCE.consumePresenceSnapRequest();
      boolean isFirstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON && !directorDetached;
      int localId = mc.player != null ? mc.player.getId() : Integer.MIN_VALUE;
      float auraAlpha = StellarisConfigSnapshot.current().auraAlpha();

      StellarisShadowProxy.INSTANCE.beginRecordFrame();
      builder.beginFrame();
      int visible = 0;

      for (TrackedEntry entry : this.tracked.values()) {
         Player player = entry.player;
         if (player == null || player.isRemoved() || !player.isAlive()) {
            continue;
         }
         boolean hideInFp = isFirstPerson && entry.entityId == localId;
         if (snapLocalPresence && entry.entityId == localId) {
            // SA 本尊特写开场首帧瞬间全显浑天仪×六翼×22 星晶，消除第一人称切第三人称的淡入延迟
            entry.physics.fpFadeSpring.value = 1.0F;
            entry.physics.fpFadeSpring.vel = 0.0F;
            entry.physics.deploySpring.value = Math.max(entry.physics.deploySpring.value, 0.96F);
         }
         entry.physics.updateForPlayer(player, entry.holdingBlade, hideInFp, frame.partialTick);

         // 注意：即使本地玩家处于第一人称画面淡出，依然为第三人称光影阴影投射提供物理轮廓！
         boolean needShadow = entry.physics.deploySpring.value > 0.04F;
         boolean visibleInCam = entry.physics.effectiveAlpha() * auraAlpha > 0.005F;
         if (!visibleInCam && !needShadow) {
            continue;
         }

         double fx = Mth.lerp(frame.partialTick, player.xo, player.getX());
         double fy = Mth.lerp(frame.partialTick, player.yo, player.getY());
         double fz = Mth.lerp(frame.partialTick, player.zo, player.getZ());
         float bodyYaw = Mth.rotLerp(frame.partialTick, player.yBodyRotO, player.yBodyRot);
         Vec3 feet = new Vec3(fx, fy, fz);

         StellarisShadowProxy.PlayerSlot shadowSlot = needShadow ? StellarisShadowProxy.INSTANCE.acquireForRecord(entry.entityId) : null;
         if (visibleInCam) {
            builder.appendPresence(frame, feet, bodyYaw, entry.physics, 1.0F, shadowSlot, entry.wingTips);
            entry.physics.updateWingtipRibbons(entry.wingTips, dtSec);
            visible++;
         } else if (shadowSlot != null) {
            // 第一人称下仅写影子轮廓、不向可见主网格追加顶点（保持 0% 准星遮挡与 0 填充率）
            recordShadowOnlyWings(shadowSlot, entry.physics);
         }
      }

      StellarisShadowProxy.INSTANCE.commitAndSwap();
      this.lastVisibleCount = visible;
      return visible > 0 && builder.uploadFrame();
   }

   /** 第一人称时仍同步投射背后极星翼简化剪影到光影贴图，让玩家低头可见脚下真实翼影！ */
   private static void recordShadowOnlyWings(StellarisShadowProxy.PlayerSlot slot, StellarisPresencePhysics phys) {
      float deploy = Mth.clamp(phys.deploySpring.value, 0.0F, 1.0F);
      if (deploy < 0.05F) {
         return;
      }
      float[] spans = new float[]{1.85F, 1.42F, 0.98F};
      float[] rootYs = new float[]{1.46F, 1.24F, 1.00F};
      float[] elevs = new float[]{0.52F, 0.08F, -0.40F};
      for (int t = 0; t < 3; t++) {
         float s = spans[t] * deploy * (0.68F + 0.42F * Mth.clamp(phys.tierSpread[t].value, 0.15F, 1.2F));
         float el = elevs[t] + Mth.clamp(phys.tierLift[t].value, -0.5F, 0.6F) * 0.5F;
         float sw = 0.35F + Mth.clamp(phys.tierSweep[t].value, 0.05F, 1.0F) * 0.75F;
         float dx = Mth.cos(el) * Mth.cos(sw) * s;
         float dy = Mth.sin(el) * s;
         float dz = Mth.cos(el) * Mth.sin(sw) * s;
         float ch = 0.24F * deploy;
         for (int side = -1; side <= 1; side += 2) {
            float rx = 0.20F * side;
            float ry = rootYs[t];
            float rz = 0.36F + t * 0.05F;
            StellarisShadowProxy.INSTANCE.addQuadBodyLocal(
               slot,
               rx, ry - ch * 0.5F, rz,
               rx + dx * side, ry + dy - ch * 0.2F, rz + dz,
               rx + dx * side, ry + dy + ch * 0.2F, rz + dz,
               rx, ry + ch * 0.5F, rz
            );
         }
      }
   }

   void submitWingtipRibbons(FxFrame frame, StellarisRibbons ribbons) {
      float auraAlpha = StellarisConfigSnapshot.current().auraAlpha();
      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.player == null || entry.player.isRemoved()) {
            continue;
         }
         PresenceFx.submitPhysicsRibbons(frame, ribbons, entry.physics, auraAlpha);
      }
   }

   void emitAmbientParticles(ClientLevel level, StellarisParticles particles) {
      float auraAlpha = StellarisConfigSnapshot.current().auraAlpha();
      for (TrackedEntry entry : this.tracked.values()) {
         Player player = entry.player;
         if (player == null || player.isRemoved()) {
            continue;
         }
         float vis = entry.physics.effectiveAlpha() * auraAlpha;
         if (vis < 0.15F) {
            continue;
         }
         entry.particleTick++;
         // 极克制低频星尘（每 2 tick 1 粒，混合菱晶碎钻 / 星核 / 六边形焦外散景）
         if ((entry.particleTick & 1) != 0) {
            continue;
         }
         int slot = entry.particleTick / 2;
         int w = slot % StellarisPresencePhysics.WING_COUNT;
         Vec3 tip = entry.wingTips[w];
         Vec3 origin = tip != null ? tip : player.position().add(0.0, 1.33, 0.0);
         float jitterA = (entry.particleTick * 1.618F) % Mth.TWO_PI;
         double px = origin.x + Math.cos(jitterA) * 0.09;
         double py = origin.y + Math.sin(jitterA * 1.7F) * 0.09;
         double pz = origin.z + Math.sin(jitterA) * 0.09;
         int shapeKind = slot % 5;
         StellarisParticles.Shape shape = (shapeKind == 0)
            ? StellarisParticles.Shape.HEX_BOKEH
            : ((shapeKind == 2 || shapeKind == 4) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE);

         int baseRgb = (w < 2) ? 0x2CEBFF : ((w < 4) ? 0x76B8FF : 0x9C72FF);
         int phaseRgb = (w < 2) ? 0xE64BFF : ((w < 4) ? 0xFF4278 : 0xFFB84D);
         float phase = StellarisPhaseState.bladePhase();
         int rgb = blendRgb(baseRgb, phaseRgb, phase);

         particles.spawn(
            px, py, pz,
            (float)(Math.cos(jitterA) * 0.016), 0.015F, (float)(Math.sin(jitterA) * 0.016),
            player.getX(), player.getY() + 1.33, player.getZ(),
            0.0F, 1.0F, 0.0F, 0.44F,
            shape == StellarisParticles.Shape.HEX_BOKEH ? 0.042F : (0.024F + 0.012F * (w < 2 ? 1.0F : 0.4F)),
            0.12F,
            rgb,
            (shape == StellarisParticles.Shape.HEX_BOKEH ? 1.05F : 1.48F) * vis, 26,
            StellarisParticles.Operator.KEPLER_VORTEX,
            shape
         );
      }
   }

   private static int blendRgb(int rgbA, int rgbB, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int r = Mth.clamp(Math.round(((rgbA >> 16) & 255) * (1.0F - k) + ((rgbB >> 16) & 255) * k), 0, 255);
      int g = Mth.clamp(Math.round(((rgbA >> 8) & 255) * (1.0F - k) + ((rgbB >> 8) & 255) * k), 0, 255);
      int b = Mth.clamp(Math.round((rgbA & 255) * (1.0F - k) + (rgbB & 255) * k), 0, 255);
      return (r << 16) | (g << 8) | b;
   }

   /** 返回本地玩家当前技能超频能量（0..1），供 {@link StellarisPhaseState} 驱动动态相变。 */
   public float localSkillOverrideEnergy() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null) {
         return 0.0F;
      }
      TrackedEntry entry = this.tracked.get(mc.player.getId());
      if (entry == null || !entry.physics.skillOverride.active) {
         return 0.0F;
      }
      float boost = entry.physics.skillOverride.energyBoost;
      return boost > 0.01F ? Mth.clamp(boost, 0.0F, 1.0F) : 0.85F;
   }

   /** Step 4~7 技能释放调用钩子：瞬间超频浑天仪旋转并张开极星翼。 */
   public void applySkillOverride(int entityId, float spreadBoost, float spinMultiplier, float energyBoost, float durationSec) {
      TrackedEntry entry = this.tracked.get(entityId);
      if (entry == null) {
         return;
      }
      entry.physics.skillOverride.active = true;
      entry.physics.skillOverride.spreadBoost = spreadBoost;
      entry.physics.skillOverride.spinMultiplier = spinMultiplier;
      entry.physics.skillOverride.energyBoost = energyBoost;
      entry.physics.skillOverride.remainingSec = Math.max(0.1F, durationSec);
   }

   public int trackedPlayerCount() {
      return this.tracked.size();
   }

   public int visiblePlayerCount() {
      return this.lastVisibleCount;
   }

   public void clear() {
      this.tracked.clear();
      this.liveFx = null;
      this.lastVisibleCount = 0;
      StellarisShadowProxy.INSTANCE.clear();
   }
}
