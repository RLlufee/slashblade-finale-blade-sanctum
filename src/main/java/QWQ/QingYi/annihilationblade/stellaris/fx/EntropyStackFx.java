package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SE 1「熵增蚀解」叠层全息标尺池化单实例管理器（Step 4.1 · {@code FxTypes.STELLARIS_ENTROPY_STACK}）。
 * <p>
 * <ul>
 *   <li>单实例合批托管全屏最多 {@value #MAX_TARGETS} 个受蚀目标，整场仅消耗 1 次 {@code body} + 1 次 {@code hdrGeo} DrawCall；</li>
 *   <li>每个目标渲染 3 类精密天体观测仪部件：双倾角 72 刻度反旋陀螺收缩环（热寂骤缓动力学 + 极夜暗核托底）、
 *       面向相机斜切六边形科学计数法开尔文读数面板（{@code 1.00×10⁷ K → 10³ K → 0.00 K}，每次叠层 0.25s 机械对数急坠滚字 + 晶体格条）、
 *       脚底低温测距微环；</li>
 *   <li>命中瞬间自攻击者刀锋向目标中心拉出 1 条弧长弯曲星河虹吸丝带（{@link StellarisRibbons}）并溅射低温菱晶星芒；</li>
 *   <li>支持 {@code FALLBACK} 档与引擎关闭时的客户端轻量降级，零服务端粒子流量。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class EntropyStackFx extends StellarisEffect {
   public static final int MAX_TARGETS = 48;
   private static final int MAX_RIBBONS = 24;
   /** 单目标无新命中后的保持时长（tick，12 秒）。 */
   private static final int TARGET_IDLE_TICKS = 240;
   /** 目标死亡/超时后的平滑淡出时长（tick，0.5 秒）。 */
   private static final int FADE_OUT_TICKS = 10;
   /** Step 4.2 满层热寂归零：0~6t 锁死纯白 0.00 K 剧烈收紧，6~8t 随心脏爆发外弹碎散。 */
   public static final int ZERO_LOCK_HOLD_TICKS = 6;
   private static final int ZERO_LOCK_TOTAL_TICKS = 8;
   /** 叠层期间静默预抓拍 3D 活体网格缓存配置（防满层同 tick 处决 discard 竞态）。 */
   private static final int MAX_PRECAPTURED_MESHES = 48;
   private static final long MESH_CACHE_TTL_TICKS = 160L;
   private static final long MESH_REFRESH_INTERVAL_TICKS = 12L;
   /** 温度对数滚动动画时长（秒，0.25s 机械急坠）。 */
   private static final float TEMP_ROLL_DURATION_SEC = 0.25F;
   /** 命中瞬间虹吸丝带存续时长（tick）。 */
   private static final int RIBBON_LIFE_TICKS = 9;

   private static final Int2ObjectLinkedOpenHashMap<CachedMeshRecord> PRECAPTURED_MESHES = new Int2ObjectLinkedOpenHashMap<>();

   private final Int2ObjectLinkedOpenHashMap<TargetEntry> targets = new Int2ObjectLinkedOpenHashMap<>();
   private final List<SiphonRibbon> ribbons = new ArrayList<>();
   private final List<PendingHitBurst> pendingBursts = new ArrayList<>();

   private final BufferBuilder builder = new BufferBuilder(131072);
   @Nullable private VertexBuffer sharedVbo;
   private boolean building;
   private int uploadedVerts;
   private int builtFrameId = Integer.MIN_VALUE;
   private Vec3 cachedFocus = Vec3.ZERO;

   private EntropyStackFx(Vec3 initialFocus) {
      super(120);
      this.cachedFocus = initialFocus;
   }

   /** 池化单例入口：优先复用活跃 {@link EntropyStackFx}，否则新建并注册进 {@link StellarisManager}。 */
   public static void absorbOrCreate(ClientLevel level, FxEventPacket packet) {
      if (level == null || packet == null || !packet.hasFinitePayload()) {
         return;
      }
      EntropyStackFx pool = StellarisManager.findActive(EntropyStackFx.class);
      if (pool == null) {
         pool = new EntropyStackFx(packet.direction());
         StellarisManager.add(pool);
      }
      pool.absorbPacket(level, packet);
   }

   /** Step 4.2：满层热寂归零触发时，令该目标全息标尺进入 0~6t 纯白 0.00 K 绝对零度锁死收束态，并于 t=6~8t 随心脏爆裂碎散退场。 */
   public static void lockZeroAndShatter(
      int entityId,
      Vec3 feetPos,
      float width,
      float height,
      float visualScale,
      int maxMarks,
      long seed
   ) {
      EntropyStackFx pool = StellarisManager.findActive(EntropyStackFx.class);
      if (pool == null) {
         pool = new EntropyStackFx(feetPos);
         StellarisManager.add(pool);
      }
      int safeMax = Math.max(1, maxMarks);
      int key = entityId >= 0 ? entityId : (int)(seed ^ (seed >>> 32));
      TargetEntry entry = pool.targets.getAndMoveToLast(key);
      if (entry == null) {
         while (pool.targets.size() >= MAX_TARGETS) {
            pool.targets.removeFirst();
         }
         entry = new TargetEntry(key, feetPos, width, height, visualScale, safeMax, safeMax, seed, false, feetPos);
         pool.targets.putAndMoveToLast(key, entry);
      }
      entry.enterZeroLock(feetPos, width, height, visualScale, safeMax);
      pool.cachedFocus = feetPos.add(0.0, height * 0.55, 0.0);
      pool.extendLife(Math.max(ZERO_LOCK_TOTAL_TICKS + 12, 30));
   }

   /** 兼容接口：快速淡出指定目标的叠层标尺。 */
   public static void removeTarget(int entityId) {
      EntropyStackFx pool = StellarisManager.findActive(EntropyStackFx.class);
      if (pool != null) {
         TargetEntry entry = pool.targets.get(entityId);
         if (entry != null && !entry.zeroLocked) {
            entry.fadingOut = true;
            entry.fadeTicks = Math.max(entry.fadeTicks, FADE_OUT_TICKS - 3);
         }
      }
   }

   /** 消费（取出并移除）叠层阶段为指定实体静默预抓拍的真实 3D 活体网格（超时自动丢弃）。 */
   @Nullable
   public static StellarisEntityMeshCapture.CapturedMesh consumeCachedMesh(int entityId, long nowGameTime) {
      if (entityId < 0 || PRECAPTURED_MESHES.isEmpty()) {
         return null;
      }
      CachedMeshRecord rec = PRECAPTURED_MESHES.remove(entityId);
      if (rec == null || rec.mesh == null) {
         return null;
      }
      if (nowGameTime - rec.gameTime > MESH_CACHE_TTL_TICKS) {
         return null;
      }
      return rec.mesh;
   }

   /** 清空预抓拍活体网格缓存（切世界或 /stellaris debug clear 时调用）。 */
   public static void clearMeshCache() {
      PRECAPTURED_MESHES.clear();
   }

   /** 返回当前缓存的预抓拍活体网格数量（供调试状态指令显示）。 */
   public static int cachedMeshCount() {
      return PRECAPTURED_MESHES.size();
   }

   private static void precacheLivingMesh(
      LivingEntity living,
      float width,
      float height,
      int marks,
      int maxMarks,
      long seed,
      long nowGameTime
   ) {
      if (living == null || !living.isAlive() || living.isRemoved()) {
         return;
      }
      int id = living.getId();
      CachedMeshRecord existing = PRECAPTURED_MESHES.get(id);
      boolean nearFull = marks >= Math.max(1, maxMarks - 2);
      boolean stale = existing == null || (nowGameTime - existing.gameTime) >= MESH_REFRESH_INTERVAL_TICKS;
      if (!nearFull && !stale) {
         return;
      }
      StellarisEntityMeshCapture.CapturedMesh captured = StellarisEntityMeshCapture.captureOrProxy(living, width, height, seed);
      if (captured != null && captured.triCount > 0) {
         while (PRECAPTURED_MESHES.size() >= MAX_PRECAPTURED_MESHES) {
            PRECAPTURED_MESHES.removeFirst();
         }
         PRECAPTURED_MESHES.putAndMoveToLast(id, new CachedMeshRecord(captured, nowGameTime));
      }
      // 顺带清理过期尾部条目（单次最多扫 4 条，零开销）
      int pruned = 0;
      while (!PRECAPTURED_MESHES.isEmpty() && pruned++ < 4) {
         CachedMeshRecord oldest = PRECAPTURED_MESHES.get(PRECAPTURED_MESHES.firstIntKey());
         if (oldest != null && nowGameTime - oldest.gameTime > MESH_CACHE_TTL_TICKS) {
            PRECAPTURED_MESHES.removeFirst();
         } else {
            break;
         }
      }
   }

   /** 返回当前活跃受蚀目标数量（供调试面板与状态指令显示）。 */
   public static int activeTargetCount() {
      EntropyStackFx pool = StellarisManager.findActive(EntropyStackFx.class);
      return pool == null ? 0 : pool.targets.size();
   }

   /** 供 {@code /stellaris debug test entropy_stack} 调用：在指定世界位置生成自动阶梯演进的虚拟观测目标。 */
   public static void spawnDebugShowcase(Vec3 casterHandPos, Vec3[] virtualFeetPositions, int maxMarks) {
      if (virtualFeetPositions == null || virtualFeetPositions.length == 0) {
         return;
      }
      EntropyStackFx pool = StellarisManager.findActive(EntropyStackFx.class);
      if (pool == null) {
         pool = new EntropyStackFx(virtualFeetPositions[0]);
         StellarisManager.add(pool);
      }
      int safeMax = Math.max(4, Math.min(16, maxMarks));
      for (int i = 0; i < virtualFeetPositions.length; i++) {
         int virtualId = -9000 - i;
         Vec3 feet = virtualFeetPositions[i];
         int initMarks = i == 0 ? 1 : (i == 1 ? Math.max(2, safeMax / 2) : Math.max(3, safeMax - 1));
         TargetEntry entry = new TargetEntry(
            virtualId,
            feet,
            0.75F,
            1.95F,
            1.0F,
            initMarks,
            safeMax,
            0x5E1A9000L + i * 7919L,
            true,
            casterHandPos
         );
         entry.showcaseStepOffset = i * 22;
         pool.targets.putAndMoveToLast(virtualId, entry);
         pool.addSiphonRibbon(casterHandPos, feet.add(0.0, 1.15, 0.0), entry.ratio(), entry.seed01);
         pool.pendingBursts.add(new PendingHitBurst(feet.add(0.0, 1.05, 0.0), 0.75F, 1.95F, entry.ratio()));
      }
      pool.extendLife(320);
   }

   private void absorbPacket(ClientLevel level, FxEventPacket packet) {
      int packed = packet.intParam();
      int marks = Math.max(1, packed & 0xFF);
      int maxMarks = Math.max(marks, (packed >>> 8) & 0xFF);
      if (maxMarks <= 0) {
         maxMarks = 10;
      }
      int entityId = (packet.entityIds() != null && packet.entityIds().length > 0) ? packet.entityIds()[0] : -1;
      float fallbackWidth = Math.max(0.45F, packet.radius());
      float fallbackHeight = (packet.targetTicks() != null && packet.targetTicks().length > 0 && packet.targetTicks()[0] > 0)
         ? (packet.targetTicks()[0] * 0.01F)
         : Math.max(0.9F, fallbackWidth * 2.1F);
      float visualScale = Mth.clamp(packet.scale() > 0.05F ? packet.scale() : 1.0F, 0.35F, 2.5F);

      Vec3 targetCenter = packet.direction();
      Vec3 feetPos = targetCenter.subtract(0.0, fallbackHeight * 0.5, 0.0);
      float width = fallbackWidth;
      float height = fallbackHeight;
      if (entityId >= 0) {
         Entity resolved = level.getEntity(entityId);
         if (resolved instanceof LivingEntity living) {
            feetPos = living.position();
            width = Math.max(0.42F, living.getBbWidth());
            height = Math.max(0.55F, living.getBbHeight());
            targetCenter = feetPos.add(0.0, height * 0.55, 0.0);
            // Step 4.2 防竞态：叠层期间静默预抓拍真实 3D 活体网格，确保满层同 tick 处决时 100% 拿到真实生物碎裂姿态
            precacheLivingMesh(living, width, height, marks, maxMarks, packet.seed(), level.getGameTime());
         }
      }

      int key = entityId >= 0 ? entityId : (int)(packet.seed() ^ (packet.seed() >>> 32));
      TargetEntry existing = this.targets.getAndMoveToLast(key);
      if (existing != null) {
         existing.applyHit(marks, maxMarks, width, height, visualScale, feetPos);
      } else {
         while (this.targets.size() >= MAX_TARGETS) {
            this.targets.removeFirst();
         }
         TargetEntry created = new TargetEntry(key, feetPos, width, height, visualScale, marks, maxMarks, packet.seed(), false, packet.origin());
         this.targets.putAndMoveToLast(key, created);
         existing = created;
      }

      // 命中瞬间由攻击者刀锋向目标中心拉出弯曲星河虹吸丝带
      Vec3 ribbonStart = packet.origin();
      if (packet.casterId() >= 0) {
         Entity caster = level.getEntity(packet.casterId());
         if (caster instanceof LivingEntity livingCaster) {
            Vec3 look = livingCaster.getLookAngle().normalize();
            ribbonStart = livingCaster.getEyePosition().add(look.scale(0.85)).subtract(0.0, 0.28, 0.0);
         }
      }
      this.addSiphonRibbon(ribbonStart, targetCenter, existing.ratio(), existing.seed01);
      this.pendingBursts.add(new PendingHitBurst(targetCenter, width, height, existing.ratio()));
      this.cachedFocus = targetCenter;
      this.extendLife(TARGET_IDLE_TICKS + 40);
   }

   private void addSiphonRibbon(Vec3 start, Vec3 end, float entropyRatio, float seed01) {
      if (start.distanceToSqr(end) < 0.04) {
         return;
      }
      while (this.ribbons.size() >= MAX_RIBBONS) {
         this.ribbons.remove(0);
      }
      this.ribbons.add(new SiphonRibbon(start, end, entropyRatio, seed01));
   }

   @Override
   public Vec3 focus() {
      return this.cachedFocus;
   }

   @Override
   public double cullDistance() {
      return 180.0;
   }

   @Override
   public boolean isVisuallyIdle() {
      return this.targets.isEmpty() && this.ribbons.isEmpty();
   }

   @Override
   public boolean hasCustomGeometry() {
      return !this.targets.isEmpty();
   }

   @Override
   public void tick(ClientLevel level) {
      Minecraft mc = Minecraft.getInstance();
      Vec3 camPos = mc.gameRenderer != null ? mc.gameRenderer.getMainCamera().getPosition() : this.cachedFocus;
      double nearestDistSq = Double.MAX_VALUE;
      Vec3 nearestPos = null;

      Iterator<TargetEntry> it = this.targets.values().iterator();
      while (it.hasNext()) {
         TargetEntry e = it.next();
         e.ageTicks++;
         e.idleTicks++;

         if (e.zeroLocked) {
            // Step 4.2 热寂锁死收束态：固定于终结坐标，0~6t 绝对零度锁死收紧，6~8t 随心脏爆发外弹碎散（不因目标被同 tick discard 提前中止）
            e.zeroLockTicks++;
            e.prevFeetPos = e.feetPos;
            e.prevSpinA = e.spinA;
            e.prevSpinB = e.spinB;
            // 绝对零度时间凝滞：角速度趋近于零
            e.spinA += 0.004F;
            e.spinB -= 0.003F;
            e.prevHitPulse = e.hitPulse;
            e.hitPulse = e.zeroLockTicks <= ZERO_LOCK_HOLD_TICKS ? (0.72F + 0.28F * (e.zeroLockTicks / (float)ZERO_LOCK_HOLD_TICKS)) : 1.0F;
            e.prevDisplayLog10K = -2.0F;
            e.displayLog10K = -2.0F;
            if (e.zeroLockTicks >= ZERO_LOCK_TOTAL_TICKS) {
               it.remove();
               continue;
            }
            double d2 = e.feetPos.distanceToSqr(camPos);
            if (d2 < nearestDistSq) {
               nearestDistSq = d2;
               nearestPos = e.feetPos;
            }
            continue;
         }

         if (e.showcase) {
            // 调试沙盒自动每 26 tick 递增一层并循环演示 1 → max-1 → 0.00 K → 重置
            int cycleTick = e.ageTicks + e.showcaseStepOffset;
            if (e.ageTicks >= 260) {
               e.fadingOut = true;
            } else if (cycleTick % 26 == 0) {
               int nextMarks = (e.marks >= e.maxMarks) ? 1 : (e.marks + 1);
               e.applyHit(nextMarks, e.maxMarks, e.width, e.height, e.visualScale, e.feetPos);
               Vec3 casterPos = mc.player != null
                  ? mc.player.getEyePosition().add(mc.player.getLookAngle().scale(0.85)).subtract(0.0, 0.25, 0.0)
                  : e.showcaseOrigin;
               this.addSiphonRibbon(casterPos, e.feetPos.add(0.0, e.height * 0.56, 0.0), e.ratio(), e.seed01);
               this.pendingBursts.add(new PendingHitBurst(e.feetPos.add(0.0, e.height * 0.55, 0.0), e.width, e.height, e.ratio()));
            }
         } else if (e.entityId >= 0) {
            Entity entity = level.getEntity(e.entityId);
            if (entity instanceof LivingEntity living && living.isAlive() && !living.isRemoved()) {
               e.prevFeetPos = e.feetPos;
               e.feetPos = living.position();
               e.width = Math.max(0.42F, living.getBbWidth());
               e.height = Math.max(0.55F, living.getBbHeight());
            } else {
               e.fadingOut = true;
            }
         }

         if (e.idleTicks >= TARGET_IDLE_TICKS) {
            e.fadingOut = true;
         }

         // 旋转积分：越逼近绝对零度角速度越凝滞（热寂骤缓）
         float r = e.ratio();
         float slowFactor = 1.0F - 0.78F * r * r;
         float baseOmega = (0.095F + 0.040F * e.seed01) * slowFactor + e.hitPulse * 0.14F;
         e.prevSpinA = e.spinA;
         e.prevSpinB = e.spinB;
         e.spinA += baseOmega;
         e.spinB -= baseOmega * 0.76F;

         // 命中脉冲衰减与 0.25s 温度滚动积分
         e.prevHitPulse = e.hitPulse;
         e.hitPulse *= 0.74F;
         if (e.hitPulse < 0.004F) {
            e.hitPulse = 0.0F;
         }
         e.prevDisplayLog10K = e.displayLog10K;
         if (e.rollElapsedSec < TEMP_ROLL_DURATION_SEC) {
            e.rollElapsedSec = Math.min(TEMP_ROLL_DURATION_SEC, e.rollElapsedSec + 0.05F);
            float u = e.rollElapsedSec / TEMP_ROLL_DURATION_SEC;
            float ease = 1.0F - (1.0F - u) * (1.0F - u) * (1.0F - u);
            e.displayLog10K = Mth.lerp(ease, e.rollStartLog10K, e.targetLog10K);
         } else {
            e.displayLog10K = e.targetLog10K;
         }

         if (e.fadingOut) {
            e.fadeTicks++;
            if (e.fadeTicks >= FADE_OUT_TICKS) {
               it.remove();
               continue;
            }
         }

         double d2 = e.feetPos.distanceToSqr(camPos);
         if (d2 < nearestDistSq) {
            nearestDistSq = d2;
            nearestPos = e.feetPos;
         }
      }

      Iterator<SiphonRibbon> rit = this.ribbons.iterator();
      while (rit.hasNext()) {
         SiphonRibbon rib = rit.next();
         rib.age++;
         if (rib.age >= RIBBON_LIFE_TICKS) {
            rit.remove();
         }
      }

      if (nearestPos != null) {
         this.cachedFocus = nearestPos;
      }
      if (!this.targets.isEmpty() || !this.ribbons.isEmpty()) {
         this.extendLife(40);
      } else {
         this.lifetime = Math.min(this.lifetime, this.age + 2);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      if (this.pendingBursts.isEmpty()) {
         return;
      }
      for (PendingHitBurst burst : this.pendingBursts) {
         int count = 16;
         float ratio = burst.entropyRatio;
         int colCyan = 0x26F2FF;
         int colViolet = 0x8C6BFF;
         int colWhite = 0xF0FCFF;
         for (int i = 0; i < count; i++) {
            float h0 = StellarisEntityMeshCapture.hashU32Float(i * 197 + (int)(burst.center.x * 31.0));
            float h1 = StellarisEntityMeshCapture.hashU32Float(i * 419 + (int)(burst.center.z * 37.0));
            float h2 = StellarisEntityMeshCapture.hashU32Float(i * 733 + this.age * 17);
            float ang = h0 * Mth.TWO_PI;
            float elev = (h1 - 0.35F) * 1.6F;
            float speed = 0.045F + 0.085F * h2;
            float vx = (float)Math.cos(ang) * speed;
            float vy = (float)Math.sin(elev) * speed + 0.025F;
            float vz = (float)Math.sin(ang) * speed;

            int rgb = (i % 5 == 0) ? colWhite : (h1 < ratio ? colViolet : colCyan);
            float emit = (i % 5 == 0) ? 4.2F : (2.1F + 1.1F * ratio);
            StellarisParticles.Shape shape = (i % 3 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.DIAMOND_CRYSTAL;
            particles.spawn(
               burst.center.x + (h0 - 0.5) * burst.width * 0.7,
               burst.center.y + (h1 - 0.5) * burst.height * 0.5,
               burst.center.z + (h2 - 0.5) * burst.width * 0.7,
               vx, vy, vz,
               burst.center.x, burst.center.y + 0.8, burst.center.z,
               0.0F, 1.0F, 0.0F,
               0.015F,
               0.045F + 0.045F * h2,
               0.35F,
               rgb,
               emit,
               14 + (int)(h0 * 10.0F),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               shape
            );
         }
      }
      this.pendingBursts.clear();
   }

   @Override
   public void tickFallback(ClientLevel level) {
      if (this.pendingBursts.isEmpty()) {
         return;
      }
      for (PendingHitBurst burst : this.pendingBursts) {
         double spread = Math.max(0.32, burst.width * 0.45);
         for (int i = 0; i < 4; i++) {
            double ox = (level.random.nextDouble() - 0.5) * spread * 2.0;
            double oy = (level.random.nextDouble() - 0.5) * burst.height * 0.6;
            double oz = (level.random.nextDouble() - 0.5) * spread * 2.0;
            level.addParticle(
               (i & 1) == 0 ? ParticleTypes.END_ROD : ParticleTypes.SNOWFLAKE,
               burst.center.x + ox, burst.center.y + oy, burst.center.z + oz,
               ox * 0.04, 0.03, oz * 0.04
            );
         }
      }
      this.pendingBursts.clear();
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons outRibbons) {
      if (this.ribbons.isEmpty()) {
         return;
      }
      float pt = frame.partialTick;
      float phase = StellarisPhaseState.bladePhase();
      for (SiphonRibbon rib : this.ribbons) {
         float tNorm = Mth.clamp((rib.age + pt) / (float)RIBBON_LIFE_TICKS, 0.0F, 1.0F);
         float lifeAlpha = (1.0F - tNorm) * (1.0F - tNorm * 0.45F);
         if (lifeAlpha <= 0.01F) {
            continue;
         }
         Vec3 delta = rib.end.subtract(rib.start);
         double len = delta.length();
         if (len < 0.1) {
            continue;
         }
         // 构造弧拱控制偏移（轻柔侧弓 + 上扬，形成刀锋向目标倾泻的星河弧线）
         Vec3 dir = delta.scale(1.0 / len);
         Vec3 side = dir.cross(new Vec3(0.0, 1.0, 0.0));
         if (side.lengthSqr() < 1.0E-4) {
            side = new Vec3(1.0, 0.0, 0.0);
         } else {
            side = side.normalize();
         }
         double arcSide = (rib.seed01 - 0.5) * Math.min(1.6, len * 0.28);
         double arcUp = Math.min(1.15, 0.28 + len * 0.14);
         Vec3 ctrlOffset = side.scale(arcSide).add(0.0, arcUp, 0.0);

         int mainRgb = blendRgb(
            blendRgb(0x22EEFF, 0x8A5CFF, rib.entropyRatio),
            0xFF3E68,
            phase * 0.55F
         );
         // 主星河虹吸丝带 + 内芯白热流脉冲
         outRibbons.addCurvedRibbon(
            frame, rib.start, rib.end, ctrlOffset, 14,
            0.052F * (1.0F - 0.35F * tNorm),
            mainRgb,
            2.4F * (1.0F - 0.3F * tNorm),
            lifeAlpha * 0.92F,
            StellarisRibbons.Style.CELESTIAL_SIPHON,
            rib.seed01
         );
         outRibbons.addCurvedRibbon(
            frame, rib.start, rib.end, ctrlOffset.scale(0.92), 10,
            0.020F * (1.0F - 0.4F * tNorm),
            0xF2FCFF,
            4.2F * (1.0F - 0.5F * tNorm),
            lifeAlpha * 0.85F,
            StellarisRibbons.Style.FLOWING_PULSE,
            rib.seed01
         );
      }
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.entropyHudBody;
      if (shader == null || this.targets.isEmpty()) {
         return false;
      }
      this.ensureFrameBuilt(frame, ctx);
      if (this.sharedVbo == null || this.uploadedVerts <= 0) {
         return false;
      }

      // 读共享 D24 深度但不写 D24（确保实体星晶/浑天仪可正确遮挡后方全息，同时半透柔晕绝不自遮挡）
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

      bindHudUniforms(shader, frame, ctx, false);
      this.sharedVbo.bind();
      shader.apply();
      try {
         this.sharedVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.entropyHudHdr;
      if (shader == null || this.targets.isEmpty()) {
         return false;
      }
      this.ensureFrameBuilt(frame, ctx);
      if (this.sharedVbo == null || this.uploadedVerts <= 0) {
         return false;
      }

      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      bindHudUniforms(shader, frame, ctx, true);
      this.sharedVbo.bind();
      shader.apply();
      try {
         this.sharedVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   private static void bindHudUniforms(
      ShaderInstance shader,
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      boolean hdrPass
   ) {
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("HudParams").set(hdrPass ? 1.0F : 0.0F, 1.0F, hdrPass ? 0.00022F : 0.0F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);
   }

   private void ensureFrameBuilt(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (this.builtFrameId == ctx.frameCounter()) {
         return;
      }
      this.builtFrameId = ctx.frameCounter();
      this.abortIfBuilding();
      this.builder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;

      float pt = frame.partialTick;
      Vector3f camRight = new Vector3f(frame.left).negate();
      Vector3f camUp = new Vector3f(frame.up);
      Vector3f panelNormal = new Vector3f(camRight).cross(camUp);
      if (panelNormal.lengthSquared() > 1.0E-6F) {
         panelNormal.normalize();
      } else {
         panelNormal.set(0.0F, 0.0F, 1.0F);
      }

      for (TargetEntry e : this.targets.values()) {
         float fadeIn = e.zeroLocked ? 1.0F : Mth.clamp((e.ageTicks + pt) / 4.0F, 0.0F, 1.0F);
         float fadeOut;
         float lockScaleMod = 1.0F;
         float tremorAmp = 0.0F;
         if (e.zeroLocked) {
            float lt = e.zeroLockTicks + pt;
            if (lt <= ZERO_LOCK_HOLD_TICKS) {
               float holdP = Mth.clamp(lt / (float)ZERO_LOCK_HOLD_TICKS, 0.0F, 1.0F);
               // 0~6t 急速收紧陀螺环至 0.72× 并伴高频低温微颤
               lockScaleMod = Mth.lerp(holdP * holdP, 1.0F, 0.72F);
               tremorAmp = 0.024F * holdP;
               fadeOut = 1.0F;
            } else {
               float shatterP = Mth.clamp((lt - ZERO_LOCK_HOLD_TICKS) / (float)Math.max(1, ZERO_LOCK_TOTAL_TICKS - ZERO_LOCK_HOLD_TICKS), 0.0F, 1.0F);
               // 6~8t 与心脏爆裂同步向外炸开碎散消退
               lockScaleMod = Mth.lerp(shatterP, 0.74F, 1.42F);
               fadeOut = 1.0F - shatterP;
            }
         } else {
            fadeOut = e.fadingOut ? (1.0F - Mth.clamp((e.fadeTicks + pt) / (float)FADE_OUT_TICKS, 0.0F, 1.0F)) : 1.0F;
         }
         float alpha = fadeIn * fadeOut * fadeOut;
         if (alpha <= 0.004F) {
            continue;
         }

         double fx = Mth.lerp(pt, e.prevFeetPos.x, e.feetPos.x);
         double fy = Mth.lerp(pt, e.prevFeetPos.y, e.feetPos.y);
         double fz = Mth.lerp(pt, e.prevFeetPos.z, e.feetPos.z);

         float tremorX = tremorAmp > 0.0F ? (float)Math.sin(frame.time * 135.0F + e.seed01 * 17.0F) * tremorAmp : 0.0F;
         float tremorY = tremorAmp > 0.0F ? (float)Math.cos(frame.time * 162.0F + e.seed01 * 29.0F) * tremorAmp * 0.65F : 0.0F;
         float tremorZ = tremorAmp > 0.0F ? (float)Math.sin(frame.time * 148.0F + e.seed01 * 43.0F) * tremorAmp : 0.0F;

         float relX = (float)(fx - frame.camera.x) + tremorX;
         float relY = (float)(fy - frame.camera.y) + tremorY;
         float relZ = (float)(fz - frame.camera.z) + tremorZ;

         float bodyRadius = Math.max(0.42F, e.width * 0.62F);
         float centerY = relY + e.height * 0.54F;
         float camDist = (float)Math.sqrt(relX * relX + centerY * centerY + relZ * relZ);
         if (camDist > 135.0F) {
            continue;
         }

         float ratio = e.zeroLocked ? 1.0F : e.ratio();
         float hitPulse = Mth.lerp(pt, e.prevHitPulse, e.hitPulse);
         boolean zeroLocked = e.zeroLocked || e.marks >= e.maxMarks;
         float isCrit = (zeroLocked || e.marks >= Math.max(1, e.maxMarks - 1)) ? 1.0F : 0.0F;
         float log10K = zeroLocked ? -2.0F : Mth.lerp(pt, e.prevDisplayLog10K, e.displayLog10K);
         float spinA = Mth.lerp(pt, e.prevSpinA, e.spinA);
         float spinB = Mth.lerp(pt, e.prevSpinB, e.spinB);

         // 随熵增收紧陀螺环半径（1.18 → 0.84），满层锁死期再压紧至 0.72×，爆发瞬外弹碎散
         float tighten = (Mth.lerp(ratio, 1.18F, 0.84F) + hitPulse * 0.08F) * lockScaleMod;
         float ringRadiusA = (bodyRadius * 1.48F + 0.30F) * tighten * e.visualScale;
         float ringRadiusB = (bodyRadius * 1.82F + 0.36F) * tighten * e.visualScale;
         float groundRadius = (bodyRadius * 1.38F + 0.22F) * (e.zeroLocked ? lockScaleMod : 1.0F) * e.visualScale;

         int logPacked = packLog10Kelvin(log10K);
         int zeroBit = zeroLocked ? 16 : 0;
         int seedPacked = Mth.clamp(Math.round(e.seed01 * 30000.0F), 0, 30000);
         int marksPacked = (Math.min(63, e.marks) & 63) | ((Math.min(63, e.maxMarks) & 63) << 6);

         // 1. Part 0: 内倾 3D 陀螺仪 72 刻度收缩环（倾角 +26° + 随 seed 定向偏航）
         float yawA = e.seed01 * Mth.TWO_PI + frame.time * 0.14F * (1.0F - 0.65F * ratio);
         emitTiltedPlaneQuad(
            relX, centerY, relZ,
            ringRadiusA, ringRadiusA,
            0.46F, yawA,
            ratio, hitPulse, isCrit, alpha,
            0 | zeroBit, logPacked, packAngle(spinA), seedPacked
         );

         // 2. Part 1: 外倾反旋 3D 轨道游标环（倾角 -24° + 正交偏航）
         float yawB = yawA + 1.5707964F;
         emitTiltedPlaneQuad(
            relX, centerY, relZ,
            ringRadiusB, ringRadiusB,
            -0.42F, yawB,
            ratio, hitPulse, isCrit, alpha * 0.92F,
            1 | zeroBit, logPacked, packAngle(spinB), seedPacked
         );

         // 3. Part 3: 脚底低温测距微环（贴地 +0.06m 零穿模）
         emitHorizontalQuad(
            relX, relY + 0.06F, relZ,
            groundRadius,
            ratio, hitPulse, isCrit, alpha * 0.88F,
            3 | zeroBit, logPacked, packAngle(spinA * 0.5F), seedPacked
         );

         // 4. Part 2: 面向相机斜切六边形科学计数法开尔文读数面板（稳锚目标上肩外侧，绝不遮挡面部剪影）
         float distScale = Mth.clamp(0.36F + camDist * 0.022F, 0.36F, 1.32F) * e.visualScale;
         float panelHalfH = 0.28F * distScale;
         float panelHalfW = panelHalfH * 2.50F;
         float sideOffset = bodyRadius * 1.15F + panelHalfW * 0.72F + 0.12F;
         float upOffset = e.height * 0.80F + panelHalfH * 0.25F;

         float px = relX + camRight.x * sideOffset + camUp.x * upOffset;
         float py = relY + upOffset + camRight.y * sideOffset;
         float pz = relZ + camRight.z * sideOffset + camUp.z * upOffset;

         emitOrientedQuad(
            px, py, pz,
            camRight.x * panelHalfW, camRight.y * panelHalfW, camRight.z * panelHalfW,
            camUp.x * panelHalfH, camUp.y * panelHalfH, camUp.z * panelHalfH,
            panelNormal.x, panelNormal.y, panelNormal.z,
            ratio, hitPulse, isCrit, alpha,
            2 | zeroBit, logPacked, packAngle(spinA), marksPacked
         );
      }

      this.building = false;
      BufferBuilder.RenderedBuffer rendered = this.builder.endOrDiscardIfEmpty();
      if (rendered == null) {
         this.uploadedVerts = 0;
         return;
      }
      int count = rendered.drawState().vertexCount();
      if (count <= 0) {
         rendered.release();
         this.uploadedVerts = 0;
         return;
      }
      if (this.sharedVbo == null) {
         this.sharedVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.sharedVbo.bind();
      // VertexBuffer#upload 内部自带 release()，禁止外部再次 release()
      this.sharedVbo.upload(rendered);
      VertexBuffer.unbind();
      this.uploadedVerts = count;
   }

   private void emitTiltedPlaneQuad(
      float cx, float cy, float cz,
      float halfW, float halfH,
      float tiltRad, float yawRad,
      float r, float g, float b, float a,
      int uv1u, int uv1v, int uv2u, int uv2v
   ) {
      float cyaw = (float)Math.cos(yawRad);
      float syaw = (float)Math.sin(yawRad);
      float ct = (float)Math.cos(tiltRad);
      float st = (float)Math.sin(tiltRad);

      // 局部基底：U 沿水平偏航轴，V 绕 U 倾斜 tiltRad，N 与 U/V 正交
      float ux = cyaw, uy = 0.0F, uz = syaw;
      float vx = -syaw * ct, vy = st, vz = cyaw * ct;
      float nx = syaw * st, ny = ct, nz = -cyaw * st;

      emitOrientedQuad(
         cx, cy, cz,
         ux * halfW, uy * halfW, uz * halfW,
         vx * halfH, vy * halfH, vz * halfH,
         nx, ny, nz,
         r, g, b, a,
         uv1u, uv1v, uv2u, uv2v
      );
   }

   private void emitHorizontalQuad(
      float cx, float cy, float cz,
      float halfR,
      float r, float g, float b, float a,
      int uv1u, int uv1v, int uv2u, int uv2v
   ) {
      emitOrientedQuad(
         cx, cy, cz,
         halfR, 0.0F, 0.0F,
         0.0F, 0.0F, halfR,
         0.0F, 1.0F, 0.0F,
         r, g, b, a,
         uv1u, uv1v, uv2u, uv2v
      );
   }

   private void emitOrientedQuad(
      float cx, float cy, float cz,
      float rx, float ry, float rz,
      float ux, float uy, float uz,
      float nx, float ny, float nz,
      float r, float g, float b, float a,
      int uv1u, int uv1v, int uv2u, int uv2v
   ) {
      float x0 = cx - rx - ux, y0 = cy - ry - uy, z0 = cz - rz - uz;
      float x1 = cx + rx - ux, y1 = cy + ry - uy, z1 = cz + rz - uz;
      float x2 = cx + rx + ux, y2 = cy + ry + uy, z2 = cz + rz + uz;
      float x3 = cx - rx + ux, y3 = cy - ry + uy, z3 = cz - rz + uz;

      putVert(x0, y0, z0, r, g, b, a, 0.0F, 0.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
      putVert(x1, y1, z1, r, g, b, a, 1.0F, 0.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
      putVert(x2, y2, z2, r, g, b, a, 1.0F, 1.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);

      putVert(x0, y0, z0, r, g, b, a, 0.0F, 0.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
      putVert(x2, y2, z2, r, g, b, a, 1.0F, 1.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
      putVert(x3, y3, z3, r, g, b, a, 0.0F, 1.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
   }

   private void putVert(
      float x, float y, float z,
      float r, float g, float b, float a,
      float u, float v,
      int uv1u, int uv1v, int uv2u, int uv2v,
      float nx, float ny, float nz
   ) {
      this.builder
         .vertex(x, y, z)
         .color(r, g, b, Mth.clamp(a, 0.0F, 1.0F))
         .uv(u, v)
         .overlayCoords(uv1u, uv1v)
         .uv2(uv2u, uv2v)
         .normal(nx, ny, nz)
         .endVertex();
   }

   private static int packLog10Kelvin(float log10K) {
      float norm = Mth.clamp((log10K + 2.0F) * 0.1F, 0.0F, 1.0F);
      return Mth.clamp(Math.round(norm * 30000.0F), 0, 30000);
   }

   private static int packAngle(float rad) {
      float turns = rad / Mth.TWO_PI;
      float frac = turns - (float)Math.floor(turns);
      return Mth.clamp(Math.round(frac * 30000.0F), 0, 30000);
   }

   private static float computeTargetLog10Kelvin(int marks, int maxMarks) {
      if (marks >= maxMarks) {
         return -2.0F; // 锁存 0.00 K
      }
      float ratio = Mth.clamp(marks / (float)Math.max(1, maxMarks), 0.0F, 1.0F);
      // 1 层约 1.8×10^6 K，中段 10^4~10^3 K，倒数第 1 层约 4~12 K 逼近绝对零度
      return Mth.lerp((float)Math.pow(ratio, 0.80), 7.0F, 0.48F);
   }

   private static int blendRgb(int c0, int c1, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int r = Math.round(((c0 >> 16) & 0xFF) * (1.0F - k) + ((c1 >> 16) & 0xFF) * k);
      int g = Math.round(((c0 >> 8) & 0xFF) * (1.0F - k) + ((c1 >> 8) & 0xFF) * k);
      int b = Math.round((c0 & 0xFF) * (1.0F - k) + (c1 & 0xFF) * k);
      return (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
   }

   private void abortIfBuilding() {
      if (this.building && this.builder.building()) {
         BufferBuilder.RenderedBuffer stray = this.builder.endOrDiscardIfEmpty();
         if (stray != null) {
            stray.release();
         }
      }
      this.building = false;
   }

   @Override
   public void onRemoved() {
      this.abortIfBuilding();
      if (this.sharedVbo != null && RenderSystem.isOnRenderThread()) {
         this.sharedVbo.close();
         this.sharedVbo = null;
      }
      this.uploadedVerts = 0;
      this.targets.clear();
      this.ribbons.clear();
      this.pendingBursts.clear();
   }

   private static final class TargetEntry {
      final int entityId;
      final boolean showcase;
      final Vec3 showcaseOrigin;
      final float seed01;

      Vec3 feetPos;
      Vec3 prevFeetPos;
      float width;
      float height;
      float visualScale;
      int marks;
      int maxMarks;

      float rollStartLog10K;
      float targetLog10K;
      float displayLog10K;
      float prevDisplayLog10K;
      float rollElapsedSec;

      float spinA;
      float prevSpinA;
      float spinB;
      float prevSpinB;
      float hitPulse;
      float prevHitPulse;

      int ageTicks;
      int idleTicks;
      boolean fadingOut;
      int fadeTicks;
      boolean zeroLocked;
      int zeroLockTicks;
      int showcaseStepOffset;

      TargetEntry(
         int entityId,
         Vec3 feetPos,
         float width,
         float height,
         float visualScale,
         int marks,
         int maxMarks,
         long seed,
         boolean showcase,
         Vec3 showcaseOrigin
      ) {
         this.entityId = entityId;
         this.showcase = showcase;
         this.showcaseOrigin = showcaseOrigin;
         this.seed01 = StellarisEntityMeshCapture.hashU32Float((int)(seed ^ (seed >>> 32)));
         this.feetPos = feetPos;
         this.prevFeetPos = feetPos;
         this.width = width;
         this.height = height;
         this.visualScale = visualScale;
         this.marks = marks;
         this.maxMarks = Math.max(1, maxMarks);

         this.rollStartLog10K = 7.2F;
         this.targetLog10K = computeTargetLog10Kelvin(marks, this.maxMarks);
         this.displayLog10K = this.rollStartLog10K;
         this.prevDisplayLog10K = this.rollStartLog10K;
         this.rollElapsedSec = 0.0F;
         this.spinA = this.seed01 * Mth.TWO_PI;
         this.prevSpinA = this.spinA;
         this.spinB = -this.spinA * 0.7F;
         this.prevSpinB = this.spinB;
         this.hitPulse = 1.0F;
         this.prevHitPulse = 1.0F;
      }

      void applyHit(int newMarks, int newMaxMarks, float w, float h, float scale, Vec3 pos) {
         this.marks = newMarks;
         this.maxMarks = Math.max(1, newMaxMarks);
         this.width = w;
         this.height = h;
         this.visualScale = scale;
         this.feetPos = pos;
         this.rollStartLog10K = this.displayLog10K;
         this.targetLog10K = computeTargetLog10Kelvin(this.marks, this.maxMarks);
         this.rollElapsedSec = 0.0F;
         this.hitPulse = 1.0F;
         this.idleTicks = 0;
         this.fadingOut = false;
         this.fadeTicks = 0;
         this.zeroLocked = false;
         this.zeroLockTicks = 0;
      }

      void enterZeroLock(Vec3 pos, float w, float h, float scale, int maxMarks) {
         this.feetPos = pos;
         this.prevFeetPos = pos;
         this.width = Math.max(0.42F, w);
         this.height = Math.max(0.55F, h);
         this.visualScale = Mth.clamp(scale, 0.35F, 2.5F);
         this.maxMarks = Math.max(1, maxMarks);
         this.marks = this.maxMarks;
         this.rollStartLog10K = -2.0F;
         this.targetLog10K = -2.0F;
         this.displayLog10K = -2.0F;
         this.prevDisplayLog10K = -2.0F;
         this.rollElapsedSec = TEMP_ROLL_DURATION_SEC;
         this.hitPulse = 1.0F;
         this.prevHitPulse = 1.0F;
         this.fadingOut = false;
         this.fadeTicks = 0;
         this.zeroLocked = true;
         this.zeroLockTicks = 0;
      }

      float ratio() {
         return Mth.clamp(this.marks / (float)Math.max(1, this.maxMarks), 0.0F, 1.0F);
      }
   }

   private record CachedMeshRecord(StellarisEntityMeshCapture.CapturedMesh mesh, long gameTime) {
   }

   private static final class SiphonRibbon {
      final Vec3 start;
      final Vec3 end;
      final float entropyRatio;
      final float seed01;
      int age;

      SiphonRibbon(Vec3 start, Vec3 end, float entropyRatio, float seed01) {
         this.start = start;
         this.end = end;
         this.entropyRatio = entropyRatio;
         this.seed01 = seed01;
      }
   }

   private record PendingHitBurst(Vec3 center, float width, float height, float entropyRatio) {
   }
}
