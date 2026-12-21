package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.entropy;

import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEventPacket;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEffect;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePass;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.particles.StellarisStarlink;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.StellarisEntityMeshCapture;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.StellarisEntityShatterRenderer;
/**
 * SE 1「熵增蚀解」满层「热寂归零」电影级终幕（{@code FxTypes.STELLARIS_HEAT_DEATH = 21}）。
 * <p>
 * 四拍电影级时间轴（总时长 30 tick = 1.50s，核心高潮 0~24 tick）：
 * <ul>
 *   <li><b>0~6 tick</b>：{@link EntropyStackFx#lockZeroAndShatter} 瞬锁纯白 {@code 0.00 K} 收紧陀螺环；
 *       3.5 格热寂泡双输出 {@code SCENE} Pass 急速张开（抽色深靛冰蓝 + 世界锁 {@code stHashU32} 微闪 + 泡壁三重折射 + 3×3 轴吸附地面/墙面/台阶寒霜压暗与焦散）；
 *       3D 活体网格（经叠层预缓存防同 tick 处决竞态）原地冻结晶脉蔓延；</li>
 *   <li><b>t = 6 tick</b>：心脏炸开真 3D 4/8 芒解析衍射星芒 + 水平「熵灭视界薄盘」+ 纵轴极地冰针射线，同步唤醒变形星芒、径向体积光与克制微震屏；</li>
 *   <li><b>6~24 tick</b>：3D Voronoi 晶胞错峰剥离零重力自旋升华 + 120~240 枚 TBO 棱晶冰骸 + {@link StellarisStarlink} 6 格内 {@code k<=3} 星座连线；</li>
 *   <li><b>24~30 tick</b>：热寂泡、寒霜焦散与星座丝带柔和消散归零。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class EntropyHeatDeathFx extends EngineEffect {
   public static final int TOTAL_TICKS = 30;
   public static final int BURST_TICK = 6;
   public static final float BASE_BUBBLE_RADIUS = 3.5F;
   private static final int MAX_BATCHED_BUBBLES = 6;
   private static final int MAX_STARLINK_NODES = 52;

   // 每帧单次合批双输出 SCENE Pass 共享静态工作区（仅在渲染线程读写，零 GC）
   private static int lastSubmittedSceneFrameSeq = Integer.MIN_VALUE;
   private static int lastBatchedBubbleCount;
   private static final List<EntropyHeatDeathFx> BATCH_COLLECT = new ArrayList<>(16);
   private static final float[] BUF_POS_RAD = new float[MAX_BATCHED_BUBBLES * 4];
   private static final float[] BUF_TIMING = new float[MAX_BATCHED_BUBBLES * 4];
   private static final float[] BUF_SCREEN = new float[MAX_BATCHED_BUBBLES * 4];

   private final Vec3 feetPos;
   private final Vec3 heartPos;
   private final float width;
   private final float height;
   private final float visualScale;
   private final float bubbleRadius;
   private final float seed01;
   private final long seed;
   private final boolean preserveDeath;
   private final StellarisEntityMeshCapture.CapturedMesh mesh;

   private final StellarisEntityShatterRenderer shatterRenderer = new StellarisEntityShatterRenderer();
   private final ByteBufferBuilder coreByteBuffer = new ByteBufferBuilder(16384);
   @Nullable private BufferBuilder coreBuilder;
   @Nullable private VertexBuffer coreVbo;
   private boolean coreBuilding;
   private int coreUploadedVerts;
   private int builtFrameId = Integer.MIN_VALUE;

   // Starlink 冰骸主星节点（与 TBO 粒子同源 hashU32 运动，零 GC）
   private final int starNodeCount;
   private final double[] nodeX = new double[MAX_STARLINK_NODES];
   private final double[] nodeY = new double[MAX_STARLINK_NODES];
   private final double[] nodeZ = new double[MAX_STARLINK_NODES];
   private final double[] nodePrevX = new double[MAX_STARLINK_NODES];
   private final double[] nodePrevY = new double[MAX_STARLINK_NODES];
   private final double[] nodePrevZ = new double[MAX_STARLINK_NODES];
   private final float[] nodeVx = new float[MAX_STARLINK_NODES];
   private final float[] nodeVy = new float[MAX_STARLINK_NODES];
   private final float[] nodeVz = new float[MAX_STARLINK_NODES];
   private final float[] nodeAlpha = new float[MAX_STARLINK_NODES];
   private final float[] nodeSeed = new float[MAX_STARLINK_NODES];
   private final double[] interpX = new double[MAX_STARLINK_NODES];
   private final double[] interpY = new double[MAX_STARLINK_NODES];
   private final double[] interpZ = new double[MAX_STARLINK_NODES];
   private final StellarisStarlink.Scratch starlinkScratch = new StellarisStarlink.Scratch();
   private boolean burstParticlesSpawned;

   private EntropyHeatDeathFx(
      Vec3 feetPos,
      Vec3 heartPos,
      float width,
      float height,
      float visualScale,
      long seed,
      boolean preserveDeath,
      StellarisEntityMeshCapture.CapturedMesh mesh
   ) {
      super(TOTAL_TICKS);
      this.feetPos = feetPos;
      this.heartPos = heartPos;
      this.width = Math.max(0.45F, width);
      this.height = Math.max(0.60F, height);
      this.visualScale = Mth.clamp(visualScale, 0.35F, 2.5F);
      this.bubbleRadius = Mth.clamp(BASE_BUBBLE_RADIUS * this.visualScale + Math.max(0.0F, (this.width - 0.8F) * 0.45F), 2.2F, 8.5F);
      this.seed = seed;
      this.seed01 = StellarisEntityMeshCapture.hashU32Float((int)(seed ^ (seed >>> 32)));
      this.preserveDeath = preserveDeath;
      this.mesh = mesh;
      this.starNodeCount = Mth.clamp(36 + (int)(this.seed01 * 16.0F), 36, MAX_STARLINK_NODES);
      this.initStarlinkNodes();
   }

   /** 网络事件包工厂（{@code FxTypes.STELLARIS_HEAT_DEATH = 21}）。 */
   public static EntropyHeatDeathFx fromPacket(ClientLevel level, EngineEventPacket packet) {
      int packed = packet.intParam();
      int heightCm = packed & 0xFFFF;
      float fallbackHeight = heightCm > 20 ? (heightCm * 0.01F) : Math.max(1.0F, packet.radius() * 2.0F);
      int yawBits = (packed >>> 16) & 0x7FFF;
      float bodyYaw = (yawBits * 0.1F) % 360.0F;
      boolean preserveDeath = (packed & (1 << 31)) != 0;

      float width = Math.max(0.45F, packet.radius());
      float height = Mth.clamp(fallbackHeight, 0.55F, 14.0F);
      float visualScale = Mth.clamp(packet.scale() > 0.05F ? packet.scale() : 1.0F, 0.35F, 2.5F);
      int targetId = (packet.entityIds() != null && packet.entityIds().length > 0) ? packet.entityIds()[0] : -1;
      int maxMarks = (packet.targetTicks() != null && packet.targetTicks().length > 0 && packet.targetTicks()[0] > 0)
         ? packet.targetTicks()[0]
         : 10;

      Vec3 feet = packet.origin();
      Vec3 heart = packet.direction();
      if (heart.distanceToSqr(feet) < 0.01) {
         heart = feet.add(0.0, height * 0.55, 0.0);
      }

      // 1. 立即锁定并收束目标的 0.00 K 全息标尺（0~6t 锁死纯白，6~8t 随爆发碎散）
      EntropyStackFx.lockZeroAndShatter(targetId, feet, width, height, visualScale, maxMarks, packet.seed());

      // 2. 三级防竞态活体 3D 网格获取：实时存活抓拍 → 叠层静默预缓存 → 多面体晶化代理兜底
      StellarisEntityMeshCapture.CapturedMesh captured = null;
      if (targetId >= 0) {
         StellarisEntityMeshCapture.CapturedMesh precached = EntropyStackFx.consumeCachedMesh(targetId, level.getGameTime());
         Entity resolved = level.getEntity(targetId);
         if (resolved instanceof LivingEntity living && !living.isRemoved()) {
            feet = living.position();
            width = Math.max(0.45F, living.getBbWidth());
            height = Math.max(0.55F, living.getBbHeight());
            heart = feet.add(0.0, height * 0.55, 0.0);
            bodyYaw = living.yBodyRot;
            captured = StellarisEntityMeshCapture.captureOrProxy(living, width, height, packet.seed());
            // 非 Boss 击杀终幕在客户端抓拍完 3D 活体网格后立即移除客户端实体，消除服务端延迟 1t discard 前的红尸侧翻闪烁
            if (!preserveDeath) {
               living.discard();
            }
         }
         if ((captured == null || captured.proxy) && precached != null && (!precached.proxy || captured == null)) {
            captured = precached;
         }
      }
      if (captured == null) {
         captured = StellarisEntityMeshCapture.createCrystalProxy(width, height, bodyYaw, packet.seed());
      }

      return new EntropyHeatDeathFx(feet, heart, width, height, visualScale, packet.seed(), preserveDeath, captured);
   }

   /** 供 {@code /stellaris debug test heat_death} 调用的实机综合演示场景工厂。 */
   public static EntropyHeatDeathFx createShowcase(
      Vec3 feetPos,
      StellarisEntityMeshCapture.CapturedMesh mesh,
      int virtualEntityId,
      int maxMarks,
      long seed,
      boolean preserveDeath
   ) {
      Vec3 heart = feetPos.add(0.0, mesh.height * 0.55, 0.0);
      EntropyStackFx.lockZeroAndShatter(virtualEntityId, feetPos, mesh.width, mesh.height, 1.0F, maxMarks, seed);
      return new EntropyHeatDeathFx(feetPos, heart, mesh.width, mesh.height, 1.0F, seed, preserveDeath, mesh);
   }

   /** 返回上一帧合批进 st_heat_death_bubble 的活跃热寂泡数（供调试指令显示）。 */
   public static int lastBatchedBubbleCount() {
      return lastBatchedBubbleCount;
   }

   private void initStarlinkNodes() {
      int seedInt = (int)(this.seed ^ (this.seed >>> 32));
      for (int i = 0; i < this.starNodeCount; i++) {
         float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + i * 197 + 13);
         float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + i * 419 + 47);
         float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + i * 733 + 89);
         float h3 = StellarisEntityMeshCapture.hashU32Float(seedInt + i * 1013 + 131);

         float az = h0 * Mth.TWO_PI;
         float elev = (h1 - 0.36F) * 1.65F;
         float cosE = (float)Math.cos(elev);
         float dx = (float)Math.cos(az) * cosE;
         float dy = (float)Math.sin(elev);
         float dz = (float)Math.sin(az) * cosE;

         double sx = this.heartPos.x + dx * this.width * (0.28 + 0.42 * h2);
         double sy = this.feetPos.y + this.height * (0.18 + 0.72 * h1);
         double sz = this.heartPos.z + dz * this.width * (0.28 + 0.42 * h2);
         this.nodeX[i] = this.nodePrevX[i] = sx;
         this.nodeY[i] = this.nodePrevY[i] = sy;
         this.nodeZ[i] = this.nodePrevZ[i] = sz;

         // 爆裂初速度沿球面向外发散 + 零重力缓慢抬升
         float speed = (0.11F + 0.16F * h3) * this.visualScale;
         this.nodeVx[i] = dx * speed;
         this.nodeVy[i] = dy * speed * 0.75F + 0.055F + 0.045F * h2;
         this.nodeVz[i] = dz * speed;
         this.nodeAlpha[i] = 0.0F;
         this.nodeSeed[i] = h3;
      }
   }

   @Override
   public Vec3 focus() {
      return this.heartPos;
   }

   @Override
   public double cullDistance() {
      return 160.0;
   }

   @Override
   public boolean hasCustomGeometry() {
      return true;
   }

   @Override
   public void tick(ClientLevel level) {
      // 爆裂帧（t >= 6）开始推进 Starlink 冰骸主星节点的零重力微旋漂升轨迹
      if (this.age >= BURST_TICK) {
         float postTicks = this.age - BURST_TICK;
         float lifeAlpha = Mth.clamp(postTicks / 3.0F, 0.0F, 1.0F)
            * (1.0F - smoothstep(14.0F, (float)(TOTAL_TICKS - BURST_TICK - 1), postTicks));
         for (int i = 0; i < this.starNodeCount; i++) {
            this.nodePrevX[i] = this.nodeX[i];
            this.nodePrevY[i] = this.nodeY[i];
            this.nodePrevZ[i] = this.nodeZ[i];

            // 空气阻尼 + 极微弱零重力螺旋偏转
            float rx = (float)(this.nodeX[i] - this.heartPos.x);
            float rz = (float)(this.nodeZ[i] - this.heartPos.z);
            float swirl = 0.0042F * (this.nodeSeed[i] > 0.5F ? 1.0F : -1.0F);
            this.nodeVx[i] = this.nodeVx[i] * 0.905F - rz * swirl;
            this.nodeVy[i] = this.nodeVy[i] * 0.925F + 0.0055F;
            this.nodeVz[i] = this.nodeVz[i] * 0.905F + rx * swirl;

            this.nodeX[i] += this.nodeVx[i];
            this.nodeY[i] += this.nodeVy[i];
            this.nodeZ[i] += this.nodeVz[i];

            float individualFade = 1.0F - smoothstep(12.0F + this.nodeSeed[i] * 9.0F, 22.0F, postTicks);
            this.nodeAlpha[i] = Mth.clamp(lifeAlpha * individualFade, 0.0F, 1.0F);
         }
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      float phase = StellarisPhaseState.bladePhase();
      int colIceCyan = blendRgb(0x2CF2FF, 0x9C5CFF, phase * 0.35F);
      int colDeepBlue = blendRgb(0x3B8BFF, 0xD938FF, phase * 0.45F);
      int colStarWhite = 0xF4FDFF;
      int seedInt = (int)(this.seed ^ (this.seed >>> 32));

      // 1. 0~5t：少量向心凝聚低温冰霜粒子（预兆吸气）
      if (this.age < BURST_TICK) {
         for (int i = 0; i < 6; i++) {
            float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 79 + i * 211);
            float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 131 + i * 439);
            float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 197 + i * 719);
            float az = h0 * Mth.TWO_PI;
            float r = this.bubbleRadius * (0.42F + 0.48F * h1);
            double px = this.heartPos.x + Math.cos(az) * r;
            double py = this.heartPos.y + (h2 - 0.45) * this.height * 1.1;
            double pz = this.heartPos.z + Math.sin(az) * r;
            particles.spawn(
               px, py, pz,
               (float)((this.heartPos.x - px) * 0.09),
               (float)((this.heartPos.y - py) * 0.09),
               (float)((this.heartPos.z - pz) * 0.09),
               this.heartPos.x, this.heartPos.y, this.heartPos.z,
               0.0F, 1.0F, 0.0F,
               0.08F,
               0.036F + 0.028F * h2,
               0.85F,
               i == 0 ? colStarWhite : colIceCyan,
               i == 0 ? 4.4F : 2.1F,
               7 + (int)(h0 * 4.0F),
               GpuParticles.Operator.GRAVITY_PULL,
               GpuParticles.Shape.VELOCITY_STREAK
            );
         }
         return;
      }

      // 2. t = 6t：一次性释放 120~240 枚主棱晶冰骸与星核（严格按画质档分级）
      if (!this.burstParticlesSpawned) {
         this.burstParticlesSpawned = true;
         EngineQuality.Spec spec = EnginePipeline.INSTANCE.quality().effectiveSpec();
         int burstCount = switch (spec.preset()) {
            case ULTIMATE -> 240;
            case CINEMATIC -> 180;
            case BALANCED -> 120;
            case FALLBACK -> 48;
         };
         for (int i = 0; i < burstCount; i++) {
            float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + i * 197 + 1009);
            float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + i * 419 + 2027);
            float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + i * 733 + 3061);
            float h3 = StellarisEntityMeshCapture.hashU32Float(seedInt + i * 1013 + 4099);

            float az = h0 * Mth.TWO_PI;
            // 约 35% 粒子贴近水平熵灭视界薄盘扇面炸开，其余球状立体散射
            boolean equatorial = (i % 3 == 0);
            float elev = equatorial ? ((h1 - 0.5F) * 0.28F) : ((h1 - 0.35F) * 1.65F);
            float cosE = (float)Math.cos(elev);
            float dx = (float)Math.cos(az) * cosE;
            float dy = (float)Math.sin(elev);
            float dz = (float)Math.sin(az) * cosE;

            float speed = (equatorial ? (0.14F + 0.22F * h2) : (0.06F + 0.17F * h2)) * this.visualScale;
            double px = this.heartPos.x + dx * this.width * (0.20 + 0.50 * h3);
            double py = this.feetPos.y + this.height * (0.15 + 0.75 * h1);
            double pz = this.heartPos.z + dz * this.width * (0.20 + 0.50 * h3);

            int rgb;
            float emit;
            GpuParticles.Shape shape;
            if (i % 7 == 0) {
               rgb = colStarWhite;
               emit = 5.2F + 2.4F * h3;
               shape = GpuParticles.Shape.STAR_CORE;
            } else if (i % 11 == 0) {
               rgb = colIceCyan;
               emit = 1.9F;
               shape = GpuParticles.Shape.HEX_BOKEH;
            } else {
               rgb = (h3 < 0.62F) ? colIceCyan : colDeepBlue;
               emit = 2.3F + 1.4F * h2;
               shape = GpuParticles.Shape.DIAMOND_CRYSTAL;
            }

            particles.spawn(
               px, py, pz,
               dx * speed,
               dy * speed * 0.78F + 0.042F + 0.045F * h3,
               dz * speed,
               this.heartPos.x, this.heartPos.y + 1.2, this.heartPos.z,
               0.0F, 1.0F, 0.0F,
               0.016F,
               (shape == GpuParticles.Shape.HEX_BOKEH ? 0.085F : 0.042F) + 0.048F * h2,
               0.22F,
               rgb,
               emit,
               14 + (int)(h0 * 14.0F),
               GpuParticles.Operator.ZERO_G_DRIFT,
               shape
            );
         }
      } else if (this.age <= 16 && (this.age % 2 == 0)) {
         // 3. 8~16t：随晶胞剥离持续补撒零重力细冰星屑
         for (int i = 0; i < 10; i++) {
            float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 311 + i * 193);
            float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 523 + i * 419);
            float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 829 + i * 733);
            float az = h0 * Mth.TWO_PI;
            float r = (0.35F + 1.65F * h1) * this.visualScale;
            particles.spawn(
               this.heartPos.x + Math.cos(az) * r,
               this.feetPos.y + this.height * (0.2 + 0.95 * h2),
               this.heartPos.z + Math.sin(az) * r,
               (float)Math.cos(az) * 0.025F,
               0.048F + 0.040F * h2,
               (float)Math.sin(az) * 0.025F,
               this.heartPos.x, this.heartPos.y + 2.0, this.heartPos.z,
               0.0F, 1.0F, 0.0F,
               0.010F,
               0.034F + 0.032F * h1,
               0.18F,
               (i & 1) == 0 ? colIceCyan : colStarWhite,
               (i & 1) == 0 ? 2.4F : 4.2F,
               12 + (int)(h0 * 10.0F),
               GpuParticles.Operator.ZERO_G_DRIFT,
               (i % 3 == 0) ? GpuParticles.Shape.STAR_CORE : GpuParticles.Shape.DIAMOND_CRYSTAL
            );
         }
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      if (this.age == 0 || this.age == BURST_TICK) {
         int count = this.age == BURST_TICK ? 18 : 6;
         for (int i = 0; i < count; i++) {
            double ox = (level.random.nextDouble() - 0.5) * this.width * 1.8;
            double oy = (level.random.nextDouble() - 0.3) * this.height * 0.9;
            double oz = (level.random.nextDouble() - 0.5) * this.width * 1.8;
            level.addParticle(
               (i % 3 == 0) ? ParticleTypes.END_ROD : ParticleTypes.SNOWFLAKE,
               this.heartPos.x + ox, this.heartPos.y + oy, this.heartPos.z + oz,
               ox * 0.12, 0.05 + level.random.nextDouble() * 0.06, oz * 0.12
            );
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles outRibbons) {
      if (this.age < BURST_TICK) {
         return;
      }
      float pt = frame.partialTick;
      float tPost = (this.age - BURST_TICK) + pt;
      float netAlpha = Mth.clamp((tPost - 0.5F) / 3.5F, 0.0F, 1.0F)
         * (1.0F - smoothstep(13.0F, (float)(TOTAL_TICKS - BURST_TICK), tPost))
         * this.cancelAlpha(pt);
      if (netAlpha <= 0.01F) {
         return;
      }

      for (int i = 0; i < this.starNodeCount; i++) {
         this.interpX[i] = Mth.lerp(pt, this.nodePrevX[i], this.nodeX[i]);
         this.interpY[i] = Mth.lerp(pt, this.nodePrevY[i], this.nodeY[i]);
         this.interpZ[i] = Mth.lerp(pt, this.nodePrevZ[i], this.nodeZ[i]);
      }

      float phase = StellarisPhaseState.bladePhase();
      int primaryRgb = blendRgb(0x36F2FF, 0x9C68FF, phase * 0.42F);
      int accentRgb = blendRgb(0xF2FDFF, 0xFFD888, phase * 0.35F);

      // 调用可复用 Starlink 近邻星座连线算子（6 格内最近 ≤3 邻居）
      StellarisStarlink.emitConstellation(
         frame,
         outRibbons,
         this.starlinkScratch,
         this.starNodeCount,
         this.interpX,
         this.interpY,
         this.interpZ,
         this.nodeAlpha,
         this.nodeSeed,
         0.30F,
         6.0F * Math.max(0.85F, this.visualScale),
         3,
         0.017F * Math.max(0.75F, this.visualScale),
         primaryRgb,
         accentRgb,
         2.35F,
         netAlpha * 0.88F,
         RibbonParticles.Style.FLOWING_PULSE
      );
   }

   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      if (EngineShaders.heatDeathBubble == null) {
         return;
      }
      int frameSeq = EngineManager.renderFrameSeq();
      if (lastSubmittedSceneFrameSeq == frameSeq) {
         return;
      }
      lastSubmittedSceneFrameSeq = frameSeq;

      BATCH_COLLECT.clear();
      EngineManager.collectActive(EntropyHeatDeathFx.class, BATCH_COLLECT);
      if (BATCH_COLLECT.isEmpty()) {
         lastBatchedBubbleCount = 0;
         return;
      }

      Vec3 cam = frame.camera;
      if (BATCH_COLLECT.size() > 1) {
         BATCH_COLLECT.sort(Comparator.comparingDouble(fx -> fx.heartPos.distanceToSqr(cam)));
      }

      int count = 0;
      float pt = frame.partialTick;
      Vector4f clip = new Vector4f();
      float aspect = frame.width / (float)Math.max(1, frame.height);
      // 从投影矩阵提取垂直焦距缩放 fy，用于精确计算保守屏幕投影半径
      float projFy = Math.max(0.35F, Math.abs(frame.projection.m11()));

      for (int i = 0; i < BATCH_COLLECT.size() && count < MAX_BATCHED_BUBBLES; i++) {
         EntropyHeatDeathFx fx = BATCH_COLLECT.get(i);
         float tTicks = fx.age(pt);
         float env = fx.bubbleEnvelope(tTicks) * fx.cancelAlpha(pt);
         float curR = fx.currentBubbleRadius(tTicks);
         if (env <= 0.004F || curR <= 0.05F) {
            continue;
         }

         Vector3f rel = frame.rel(fx.heartPos);
         float dist = rel.length();
         float boundR = curR * 1.42F; // 含 1.35× 地面/墙面寒霜焦散扩展域

         boolean camInsideOrNear = dist <= boundR * 1.25F;
         float screenU = 0.5F;
         float screenV = 0.5F;
         float screenRad = 2.0F;
         if (!camInsideOrNear) {
            frame.viewProjection.transform(clip.set(rel.x, rel.y, rel.z, 1.0F));
            if (clip.w <= 0.05F) {
               // 完全在相机背后且超出焦散覆盖半径 → 直接跳过
               continue;
            }
            screenU = (clip.x / clip.w) * 0.5F + 0.5F;
            screenV = (clip.y / clip.w) * 0.5F + 0.5F;
            // 角半径映射到以高度为单位的归一化屏距（与 shader 中 (uv - center) * vec2(aspect, 1.0) 一致）
            float halfRadNdcY = (boundR / Math.max(0.25F, clip.w)) * projFy;
            screenRad = Math.min(2.5F, halfRadNdcY * 0.58F + 0.04F);
            // 整泡完全落在屏幕之外则零开销跳过
            float dx = Math.max(0.0F, Math.max(-screenU, screenU - 1.0F)) * aspect;
            float dy = Math.max(0.0F, Math.max(-screenV, screenV - 1.0F));
            if (dx * dx + dy * dy > (screenRad + 0.06F) * (screenRad + 0.06F)) {
               continue;
            }
         }

         int base = count * 4;
         BUF_POS_RAD[base] = rel.x;
         BUF_POS_RAD[base + 1] = rel.y;
         BUF_POS_RAD[base + 2] = rel.z;
         BUF_POS_RAD[base + 3] = curR;

         BUF_TIMING[base] = Mth.clamp(tTicks / (float)TOTAL_TICKS, 0.0F, 1.0F);
         BUF_TIMING[base + 1] = fx.burstFlash(tTicks);
         BUF_TIMING[base + 2] = env;
         BUF_TIMING[base + 3] = fx.seed01;

         BUF_SCREEN[base] = screenU;
         BUF_SCREEN[base + 1] = screenV;
         BUF_SCREEN[base + 2] = screenRad;
         BUF_SCREEN[base + 3] = camInsideOrNear ? 1.0F : 0.0F;
         count++;
      }

      lastBatchedBubbleCount = count;
      if (count <= 0) {
         return;
      }

      final int finalCount = count;
      final float qualityTier = (float)quality.preset().ordinal();
      final float camFx = (float)(cam.x - Math.floor(cam.x / 64.0) * 64.0);
      final float camFy = (float)(cam.y - Math.floor(cam.y / 64.0) * 64.0);
      final float camFz = (float)(cam.z - Math.floor(cam.z / 64.0) * 64.0);
      final float phase = StellarisPhaseState.bladePhase();
      final float relic = StellarisPhaseState.relicPulseEnergy();

      out.add(EnginePass.scene(
         () -> EngineShaders.heatDeathBubble,
         shader -> {
            shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(frameSeq & 4095));
            shader.safeGetUniform("BladePhase").set(phase, relic, 0.0F, 0.0F);
            shader.safeGetUniform("BubbleMeta").set((float)finalCount, qualityTier, 0.0F, 0.0F);
         },
         programId -> {
            EnginePipeline.uploadVec4Array(programId, "BubblePosRad", BUF_POS_RAD);
            EnginePipeline.uploadVec4Array(programId, "BubbleTiming", BUF_TIMING);
            EnginePipeline.uploadVec4Array(programId, "BubbleScreen", BUF_SCREEN);
         }
      ));
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      float t = this.age(frame.partialTick);
      float flash = this.burstFlash(t);
      if (flash <= 0.01F) {
         return;
      }
      float dist = (float)frame.camera.distanceTo(this.heartPos);
      float distAtten = 1.0F - smoothstep(16.0F, 64.0F, dist);
      if (distAtten <= 0.01F) {
         return;
      }
      float w = flash * distAtten * this.cancelAlpha(frame.partialTick);
      float phase = StellarisPhaseState.bladePhase();
      int streakRgb = blendRgb(0x9CF4FF, 0xE6A8FF, phase * 0.45F);

      // 唤醒冷冽水平变形星芒（高阈值 2.15 仅点亮针尖核心与视界锋线）
      optics.addAnamorphicStreak(0.72F * w, 2.15F, streakRgb);
      // 心脏衍射奇点径向体积光
      optics.addGodRaySource(frame, this.heartPos, 0.44F * w, 0.948F, streakRgb);
      // 克制微色散与短促径向收束感，绝不喧宾夺主
      optics.addAberration(0.14F * w);
      float[] screenUv = frame.screenUv(this.heartPos);
      if (screenUv != null) {
         optics.addZoomBlur(0.075F * w, screenUv);
      }
      optics.addVignette(0x061630, 0.11F * w);
      optics.enableAutoExposure(0.35F * w, 0.62F, 0.52F, 0.48F);
   }

   @Override
   public float shake(FxFrame frame) {
      float t = this.age(frame.partialTick);
      if (t < BURST_TICK - 0.5F || t > BURST_TICK + 7.5F) {
         return 0.0F;
      }
      float dist = (float)frame.camera.distanceTo(this.heartPos);
      float distAtten = 1.0F - smoothstep(10.0F, 36.0F, dist);
      float pulse = (float)Math.exp(-Math.pow((t - BURST_TICK) / 2.6, 2.0));
      return 0.24F * pulse * distAtten * this.cancelAlpha(frame.partialTick);
   }

   private void ensureBuilt(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (this.builtFrameId == ctx.frameCounter()) {
         return;
      }
      this.builtFrameId = ctx.frameCounter();
      float t = this.age(frame.partialTick);
      float cancel = this.cancelAlpha(frame.partialTick);

      // 1. 3D 活体网格 FROST_CRACK（0~6t 晶脉冻结蔓延 progress 0→0.25，6~24t 晶胞剥离自旋升华 0.25→1.0）
      float shatterProgress;
      if (t <= BURST_TICK) {
         shatterProgress = (t / (float)BURST_TICK) * 0.25F;
      } else {
         shatterProgress = 0.25F + Mth.clamp((t - BURST_TICK) / 18.0F, 0.0F, 1.0F) * 0.75F;
      }
      float meshFade = (1.0F - smoothstep(20.0F, 26.0F, t)) * cancel;
      // 对保留原生死亡序列的 Boss，晶化壳体略降不透明避免遮挡原版死亡升天动画
      float bossAlphaScale = this.preserveDeath ? 0.72F : 1.0F;

      this.shatterRenderer.beginFrame();
      if (meshFade > 0.005F) {
         Vec3 drawFeet = this.preserveDeath ? this.feetPos.add(0.0, 0.04, 0.0) : this.feetPos;
         this.shatterRenderer.addFrostCrack(frame, this.mesh, drawFeet, shatterProgress, 1.15F, meshFade * bossAlphaScale);
      }
      this.shatterRenderer.finishAndUpload();

      // 2. 心脏 4/8 芒解析衍射星芒 + 水平「熵灭视界薄盘」+ 纵轴极地冰针（st_heat_death_core）
      this.buildCoreVbo(frame, t, cancel);
   }

   private void buildCoreVbo(FxFrame frame, float t, float cancel) {
      this.abortCoreBuilding();
      this.coreBuilder = new BufferBuilder(this.coreByteBuffer, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.coreBuilding = true;

      float flash = this.burstFlash(t);
      float hx = (float)(this.heartPos.x - frame.camera.x);
      float hy = (float)(this.heartPos.y - frame.camera.y);
      float hz = (float)(this.heartPos.z - frame.camera.z);

      Vector3f camRight = new Vector3f(frame.left).negate();
      Vector3f camUp = new Vector3f(frame.up);
      Vector3f camForward = new Vector3f(camRight).cross(camUp);
      if (camForward.lengthSquared() > 1.0E-6F) {
         camForward.normalize();
      } else {
         camForward.set(0.0F, 0.0F, 1.0F);
      }

      float bodyScale = Math.max(1.0F, (this.width + this.height * 0.45F) * 0.75F) * this.visualScale;
      int spinPacked = packAngle(this.seed01 * Mth.TWO_PI + t * 0.09F);
      int extraPacked = Mth.clamp(Math.round(this.seed01 * 30000.0F), 0, 30000);

      // Part 0：水平「熵灭视界薄盘」（t=4~21t，t=6t 骤然展开至 3.6m 锋锐切盘）
      if (t >= 3.0F && t <= 22.0F) {
         float discP = Mth.clamp((t - BURST_TICK + 1.0F) / 14.0F, 0.0F, 1.0F);
         float discEase = 1.0F - (1.0F - discP) * (1.0F - discP) * (1.0F - discP);
         float discAlpha = smoothstep(3.0F, 5.8F, t) * (1.0F - smoothstep(13.5F, 21.5F, t)) * cancel;
         if (discAlpha > 0.005F) {
            float discR = (0.65F + 2.95F * discEase) * bodyScale;
            emitCoreQuad(
               hx, hy, hz,
               discR, 0.0F, 0.0F,
               0.0F, 0.0F, discR,
               0.0F, 1.0F, 0.0F,
               discEase, flash, this.seed01, discAlpha,
               0, spinPacked, extraPacked
            );
         }
      }

      // Part 1：心脏 4 芒 + 8 芒解析衍射星芒（0~18t：0~6t 针尖聚拢预兆 → t=6t 骤然绽放 → 6~18t 优雅收敛）
      if (t <= 19.0F) {
         float starProg = t <= BURST_TICK ? (1.0F - t / (float)BURST_TICK) * 0.35F : Mth.clamp((t - BURST_TICK) / 12.0F, 0.0F, 1.0F);
         float starAlpha = (t < BURST_TICK
            ? (0.28F + 0.72F * smoothstep(0.0F, (float)BURST_TICK, t))
            : (1.0F - smoothstep(10.0F, 18.5F, t))) * cancel;
         if (starAlpha > 0.005F) {
            float expand = t < BURST_TICK
               ? Mth.lerp(t / (float)BURST_TICK, 0.55F, 1.15F)
               : Mth.lerp(1.0F - (1.0F - starProg) * (1.0F - starProg), 2.85F, 1.45F);
            float starHalfW = expand * 1.15F * bodyScale;
            float starHalfH = expand * 0.92F * bodyScale;
            emitCoreQuad(
               hx, hy, hz,
               camRight.x * starHalfW, camRight.y * starHalfW, camRight.z * starHalfW,
               camUp.x * starHalfH, camUp.y * starHalfH, camUp.z * starHalfH,
               camForward.x, camForward.y, camForward.z,
               starProg, flash, this.seed01, starAlpha,
               1, spinPacked, extraPacked
            );
         }
      }

      // Part 2：纵轴极地冰针射线（5.5~15t：垂直贯穿心脏与视界薄盘的冷冽极轴针芒，围绕 Y 轴面向相机）
      if (t >= 5.2F && t <= 15.5F) {
         float spireP = Mth.clamp((t - BURST_TICK) / 9.0F, 0.0F, 1.0F);
         float spireAlpha = smoothstep(5.2F, 6.0F, t) * (1.0F - smoothstep(9.0F, 15.2F, t)) * cancel;
         if (spireAlpha > 0.005F) {
            // 沿世界 Y 轴垂直拉起，水平横轴与相机视线正交（柱面公告板）
            Vector3f horizRight = new Vector3f(-hz, 0.0F, hx);
            if (horizRight.lengthSquared() < 1.0E-5F) {
               horizRight.set(camRight.x, 0.0F, camRight.z);
            }
            if (horizRight.lengthSquared() < 1.0E-5F) {
               horizRight.set(1.0F, 0.0F, 0.0F);
            } else {
               horizRight.normalize();
            }
            float spireHalfW = (0.34F * (1.0F - 0.55F * spireP)) * bodyScale;
            float spireHalfH = (1.65F + 1.35F * (1.0F - (1.0F - spireP) * (1.0F - spireP))) * bodyScale;
            emitCoreQuad(
               hx, hy, hz,
               horizRight.x * spireHalfW, 0.0F, horizRight.z * spireHalfW,
               0.0F, spireHalfH, 0.0F,
               camForward.x, camForward.y, camForward.z,
               spireP, flash, this.seed01, spireAlpha,
               2, spinPacked, extraPacked
            );
         }
      }

      this.coreBuilding = false;
      MeshData rendered = this.coreBuilder != null ? this.coreBuilder.build() : null;
      this.coreBuilder = null;
      if (rendered == null) {
         this.coreUploadedVerts = 0;
         return;
      }
      int verts = rendered.drawState().vertexCount();
      if (verts <= 0) {
         rendered.close();
         this.coreUploadedVerts = 0;
         return;
      }
      if (this.coreVbo == null) {
         this.coreVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.coreVbo.bind();
      // VertexBuffer#upload 内部自带 release，禁止外部二次 release
      this.coreVbo.upload(rendered);
      VertexBuffer.unbind();
      this.coreUploadedVerts = verts;
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureBuilt(frame, ctx);
      boolean drewShatter = this.shatterRenderer.drawBody(frame, ctx, 1.0F);
      boolean drewCore = this.drawCorePass(frame, ctx, false);
      return drewShatter || drewCore;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureBuilt(frame, ctx);
      boolean drewShatter = this.shatterRenderer.drawHdr(frame, ctx, 1.0F);
      boolean drewCore = this.drawCorePass(frame, ctx, true);
      return drewShatter || drewCore;
   }

   private boolean drawCorePass(FxFrame frame, EnginePipeline.RenderContext ctx, boolean hdrPass) {
      ShaderInstance shader = hdrPass ? EngineShaders.heatDeathCoreHdr : EngineShaders.heatDeathCoreBody;
      if (shader == null || this.coreVbo == null || this.coreUploadedVerts <= 0) {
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
      if (hdrPass) {
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      } else {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      }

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
      shader.safeGetUniform("CoreParams").set(hdrPass ? 1.0F : 0.0F, 1.0F, hdrPass ? 0.00020F : 0.0F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);

      this.coreVbo.bind();
      shader.apply();
      try {
         this.coreVbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   private void emitCoreQuad(
      float cx, float cy, float cz,
      float rx, float ry, float rz,
      float ux, float uy, float uz,
      float nx, float ny, float nz,
      float r, float g, float b, float a,
      int partType, int uv2u, int uv2v
   ) {
      float x0 = cx - rx - ux, y0 = cy - ry - uy, z0 = cz - rz - uz;
      float x1 = cx + rx - ux, y1 = cy + ry - uy, z1 = cz + rz - uz;
      float x2 = cx + rx + ux, y2 = cy + ry + uy, z2 = cz + rz + uz;
      float x3 = cx - rx + ux, y3 = cy - ry + uy, z3 = cz - rz + uz;

      putCoreVert(x0, y0, z0, r, g, b, a, 0.0F, 0.0F, partType, 0, uv2u, uv2v, nx, ny, nz);
      putCoreVert(x1, y1, z1, r, g, b, a, 1.0F, 0.0F, partType, 0, uv2u, uv2v, nx, ny, nz);
      putCoreVert(x2, y2, z2, r, g, b, a, 1.0F, 1.0F, partType, 0, uv2u, uv2v, nx, ny, nz);

      putCoreVert(x0, y0, z0, r, g, b, a, 0.0F, 0.0F, partType, 0, uv2u, uv2v, nx, ny, nz);
      putCoreVert(x2, y2, z2, r, g, b, a, 1.0F, 1.0F, partType, 0, uv2u, uv2v, nx, ny, nz);
      putCoreVert(x3, y3, z3, r, g, b, a, 0.0F, 1.0F, partType, 0, uv2u, uv2v, nx, ny, nz);
   }

   private void putCoreVert(
      float x, float y, float z,
      float r, float g, float b, float a,
      float u, float v,
      int uv1u, int uv1v, int uv2u, int uv2v,
      float nx, float ny, float nz
   ) {
      this.coreBuilder
         .addVertex(x, y, z)
         .setColor(Mth.clamp(r, 0.0F, 1.0F), Mth.clamp(g, 0.0F, 1.0F), Mth.clamp(b, 0.0F, 1.0F), Mth.clamp(a, 0.0F, 1.0F))
         .setUv(u, v)
         .setUv1(uv1u, uv1v)
         .setUv2(uv2u, uv2v)
         .setNormal(nx, ny, nz);
   }

   private float currentBubbleRadius(float tTicks) {
      if (tTicks <= BURST_TICK) {
         float u = Mth.clamp(tTicks / (float)BURST_TICK, 0.0F, 1.0F);
         float ease = 1.0F - (1.0F - u) * (1.0F - u);
         return this.bubbleRadius * Mth.lerp(ease, 0.36F, 1.00F);
      }
      float post = Mth.clamp((tTicks - BURST_TICK) / (float)(TOTAL_TICKS - BURST_TICK), 0.0F, 1.0F);
      return this.bubbleRadius * (1.00F + 0.14F * (float)Math.sin(post * Math.PI * 0.72));
   }

   private float bubbleEnvelope(float tTicks) {
      float fadeIn = smoothstep(0.0F, 2.8F, tTicks);
      float fadeOut = 1.0F - smoothstep(18.0F, (float)TOTAL_TICKS, tTicks);
      return fadeIn * fadeOut;
   }

   private float burstFlash(float tTicks) {
      if (tTicks < BURST_TICK - 1.5F || tTicks > BURST_TICK + 10.0F) {
         return 0.0F;
      }
      if (tTicks < BURST_TICK) {
         float u = (tTicks - (BURST_TICK - 1.5F)) / 1.5F;
         return u * u * 0.65F;
      }
      float dt = tTicks - BURST_TICK;
      return (float)Math.exp(-dt * 0.34);
   }

   private static int packAngle(float rad) {
      float turns = rad / Mth.TWO_PI;
      float frac = turns - (float)Math.floor(turns);
      return Mth.clamp(Math.round(frac * 30000.0F), 0, 30000);
   }

   private static float smoothstep(float e0, float e1, float x) {
      if (Math.abs(e1 - e0) < 1.0E-5F) {
         return x >= e1 ? 1.0F : 0.0F;
      }
      float t = Mth.clamp((x - e0) / (e1 - e0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private static int blendRgb(int c0, int c1, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int r = Math.round(((c0 >> 16) & 0xFF) * (1.0F - k) + ((c1 >> 16) & 0xFF) * k);
      int g = Math.round(((c0 >> 8) & 0xFF) * (1.0F - k) + ((c1 >> 8) & 0xFF) * k);
      int b = Math.round((c0 & 0xFF) * (1.0F - k) + (c1 & 0xFF) * k);
      return (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
   }

   private void abortCoreBuilding() {
      if (this.coreBuilder != null) {
         try {
            MeshData stray = this.coreBuilder.build();
            if (stray != null) {
               stray.close();
            }
         } catch (Throwable ignored) {
         }
         this.coreBuilder = null;
      }
      this.coreBuilding = false;
   }

   @Override
   public void onRemoved() {
      this.shatterRenderer.close();
      this.abortCoreBuilding();
      if (this.coreVbo != null && RenderSystem.isOnRenderThread()) {
         this.coreVbo.close();
         this.coreVbo = null;
      }
      this.coreByteBuffer.close();
      this.coreUploadedVerts = 0;
   }
}
