package QWQ.QingYi.annihilationblade.render_engine;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxGeometry;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationblade.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.target.ReliefArray;
/**
 * 星穹引擎（Stellaris Engine）客户端特效实例基类。
 * <p>
 * 新增能力：
 * <ul>
 *   <li>平滑取消淡出生命周期（{@link #beginCancelFade(int)} / {@link #cancelAlpha(float)}），持续技能中断或替换时平滑收拢绝不 1 帧硬断；</li>
 *   <li>3D 物理圆管浮雕法阵提交钩子（{@link #collectReliefArrays}）；</li>
 *   <li>GPU 实例化 3D 能量丝带/虹吸轨迹提交钩子（{@link #collectRibbons}）；</li>
 *   <li>前透明阶段（{@code AFTER_BLOCK_ENTITIES}）提前渲染钩子（{@link #renderPreTranslucent}），供极少数需要写入水/玻璃前的星穹基元使用。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public abstract class EngineEffect {
   protected int age;
   protected int lifetime;
   private int handle = -1;
   private boolean indefiniteSustained;
   private boolean cancelling;
   private int cancelAge;
   private int cancelDuration;
   private float cancelStartAlpha = 1.0F;

   protected EngineEffect(int lifetime) {
      this.lifetime = Math.max(1, lifetime);
   }

   public final void bindSustained(int handle, int elapsed, int duration) {
      this.handle = handle;
      this.age = Math.max(0, elapsed);
      this.indefiniteSustained = (duration <= 0);
      this.cancelling = false;
      this.cancelAge = 0;
      this.cancelDuration = 0;
      this.cancelStartAlpha = 1.0F;
      this.onSustainedStart(duration);
   }

   public final int handle() {
      return this.handle;
   }

   public final boolean isIndefiniteSustained() {
      return this.indefiniteSustained;
   }

   /** 解除服务端持续句柄绑定，使其以独立平滑淡出残影形态自然收尾（避免被新技能覆盖时瞬间消失）。 */
   final void detachHandleForFade(int fadeTicks) {
      this.handle = -1;
      this.beginCancelFade(fadeTicks);
   }

   protected void onSustainedStart(int duration) {
      if (duration > 0) {
         this.lifetime = Math.max(this.lifetime, duration);
      }
   }

   /** 持续特效收到服务端 {@code UPDATE} 增量同步包时回调（供曲率领域、真空衰变等使用）。 */
   public void onSustainedUpdate(ClientLevel level, EngineEventPacket packet) {
   }

   /** 收到服务端时间轴快进同步（如施法者按 ESC 跳过 SA 过场）时调用；仅向前推进 {@code age}。 */
   public final void syncAgeFromServer(int elapsed, int duration) {
      if (this.cancelling || elapsed < 0) {
         return;
      }
      if (duration > 0) {
         this.lifetime = Math.max(this.lifetime, duration);
      }
      if (elapsed > this.age) {
         this.age = elapsed;
         this.onSustainedResync(elapsed, duration);
      }
   }

   /** 子类重写以在服务端快进时间轴时跳过已过期的音效/粒子/一次性状态。 */
   public void onSustainedResync(int elapsed, int duration) {
   }

   /** 持续特效被服务端停止时默认进入 10 tick（0.5s）平滑淡出收尾，不再 1 tick 硬砍闪灭。 */
   public void onSustainedStop() {
      this.beginCancelFade(10);
   }

   /**
    * 返回当前帧（取消前）的瞬时可见包络系数（{@code [0, 1]}），
    * 供 {@link #beginCancelFade(int)} 锁存 {@code discardStartAlpha}，杜绝“刚开 0.2s 秒关时先跳满 1.0 再淡出”的视觉瑕疵。
    */
   protected float currentVisibilityAlpha(float partialTick) {
      return 1.0F;
   }

   /** 主动进入平滑取消淡出阶段（首次进入时锁存当前可见系数 {@code discardStartAlpha}）。 */
   public final void beginCancelFade(int fadeTicks) {
      int duration = Math.max(1, fadeTicks);
      if (!this.cancelling) {
         this.cancelStartAlpha = Math.max(0.04F, Math.min(1.0F, this.currentVisibilityAlpha(0.0F)));
         this.cancelling = true;
         this.cancelAge = 0;
         this.cancelDuration = duration;
      } else {
         int remaining = Math.max(1, this.cancelDuration - this.cancelAge);
         if (duration < remaining) {
            this.cancelDuration = this.cancelAge + duration;
         }
      }
      this.lifetime = Math.max(this.lifetime, this.age + Math.max(1, this.cancelDuration - this.cancelAge));
   }

   public final boolean isCancelling() {
      return this.cancelling;
   }

   /** 返回取消淡出系数（正常态恒为 {@code 1.0}，淡出期间自锁存值 {@code cancelStartAlpha} 按平方缓动平滑归零）。 */
   public final float cancelAlpha(float partialTick) {
      if (!this.cancelling || this.cancelDuration <= 0) {
         return 1.0F;
      }
      float t = Math.max(0.0F, Math.min(1.0F, (this.cancelAge + partialTick) / (float)this.cancelDuration));
      float remain = 1.0F - t;
      return this.cancelStartAlpha * remain * remain;
   }

   /** 返回平滑取消淡出的归一化进度（{@code 0.0} 未取消，{@code 0..1} 淡出进行中）。 */
   public final float cancelProgress(float partialTick) {
      if (!this.cancelling || this.cancelDuration <= 0) {
         return 0.0F;
      }
      return Math.max(0.0F, Math.min(1.0F, (this.cancelAge + partialTick) / (float)this.cancelDuration));
   }

   public void extendLife(int ticks) {
      if (!this.cancelling) {
         this.lifetime = Math.max(this.lifetime, this.age + Math.max(1, ticks));
      }
   }

   public abstract Vec3 focus();

   public double cullDistance() {
      return 220.0;
   }

   public void tick(ClientLevel level) {
   }

   /** 引擎熔断或处于 FALLBACK 档时的客户端降级粒子表现。 */
   public void tickFallback(ClientLevel level) {
   }

   /** 每客户端 tick 向纯客户端 TBO 物理粒子池注入粒子。 */
   public void emitParticles(ClientLevel level, GpuParticles particles) {
   }

   /** 每帧向 GPU 实例化 3D 能量丝带池注入动态虹吸线/星轨连线/电弧丝带。 */
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
   }

   /** 每帧向 3D 物理圆管浮雕法阵通道（ReliefPass）提交立体天体仪描述符。 */
   public void collectReliefArrays(FxFrame frame, EngineQuality.Spec quality, List<ReliefArray> out) {
   }

   /** 可选：若本特效需要三轨 3×2 世界捕获（如史瓦西黑洞），返回捕获中心与半径请求。 */
   @Nullable
   public WorldCapture.Request worldCaptureRequest(FxFrame frame, EngineQuality.Spec quality) {
      return null;
   }

   /** 可选：在 {@code AFTER_SKY}（区块渲染前）向 {@code WorldSliceController} 提交本帧精确插值的 3D 世界空间切片。 */
   public void prepareWorldSlice(Vec3 cameraPos, float partialTicks) {
   }

   /** 可选：在 {@code AFTER_BLOCK_ENTITIES}（不透明世界刚画完、水与半透明块前）执行的前置钩子。 */
   public void renderPreTranslucent(FxFrame frame) {
   }

   public boolean hasBody() {
      return false;
   }

   public void renderBody(FxGeometry body, FxFrame frame) {
   }

   public void renderGeometry(FxGeometry geometry, FxFrame frame) {
   }

   /** 可选（+）：是否存在 Stage 1b 单 Pass 硬件明暗同混焦散层（{@code GL_DST_COLOR, GL_SRC_ALPHA} 直混于线性场景 {@code sceneA}）。 */
   public boolean hasSceneModulate() {
      return false;
   }

   /**
    * 可选（+）：向线性 HDR 场景 {@code sceneA} 执行硬件 {@code GL_DST_COLOR, GL_SRC_ALPHA} 单 Pass 明暗同混绘制
    * （{@code out = dst * (srcRGB + srcA)}，严禁采样当前写入的 {@code sceneA}，仅读取深度与 3D 噪声）。
    */
   public boolean renderSceneModulate(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return false;
   }

   /** 可选（+）：是否存在需要直接使用自定义着色器绘制进 {@code body} / {@code hdrGeo} 的高级几何（如浑天仪×观测翼、双阶段星空刀光）。 */
   public boolean hasCustomGeometry() {
      return false;
   }

   /** 可选（+）：向预乘 Alpha 暗部/折射本体层 {@code body} 绘制自定义着色器几何（此时 {@code ctx.sceneColorTex} 已就绪）。 */
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return false;
   }

   /** 向线性 HDR 自发光层 {@code hdrGeo} 绘制自定义着色器几何。 */
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return false;
   }

   /** 是否存在需要向 {@code hdrGeo.a} 写入吞光吸收遮罩的实体（如魔龙黑蚀核与吞光龙息）。 */
   public boolean hasAbsorption() {
      return false;
   }

   /** 向 {@code hdrGeo} 写入吞光吸收遮罩（Alpha 通道承载吸收率，RGB 可叠加边缘自发光）。 */
   public boolean renderAbsorption(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return false;
   }

   /** 可选（+）：是否存在双阶段复用网格空间扭曲 Pass（写入 {@code warpMask RGBA16F}）。 */
   public boolean hasWarpGeometry() {
      return false;
   }

   /** 可选（+）：向 {@code warpMask} 加法累积屏幕空间 UV 扭曲向量与色散权重（与 Stage 1 复用同一 VBO）。 */
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return false;
   }

   /** 可选：是否存在立体体积星海光幕或全分辨率骨架/星渊棱晶剑体绘制需求。 */
   public boolean hasVolumetricVeil() {
      return false;
   }

   /** 可选：向动态分辨率 MRT-2 {@code veilTarget} 执行 Far-Face-Only 单遍体积步进。 */
   public boolean renderVeilVolume(FxFrame frame, EnginePipeline.RenderContext ctx, int activeW, int activeH) {
      return false;
   }

   /** 可选：返回本特效在光幕 Resolve 阶段的保守屏幕裁剪矩形（null 表示全屏执行，EMPTY 表示跳过）。 */
   @Nullable
   public EnginePass.ScreenRect veilResolveScissorRect(FxFrame frame) {
      return null;
   }

   /** 可选：向全分辨率 {@code body}（含 D24 硬件深度）绘制星渊棱晶幻影剑等前景实体层。 */
   public boolean renderVeilOverlayBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return false;
   }

   /** 可选：向全分辨率 {@code hdrGeo} 绘制星海骨架白丝、破空锥光与星渊棱晶幻影剑自发光层。 */
   public boolean renderVeilOverlayHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return false;
   }

   /** 可选（+）：若本实例当前帧没有任何可见绘制（如第一人称已完全淡出的常驻单例），返回 true 让调度器 0 耗短路。 */
   public boolean isVisuallyIdle() {
      return false;
   }

   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
   }

   /** 可选（+）：向 Stage 2e {@code SKY} 统一聚合器提交局部天顶裂口、全天立体星海穹顶或球壳体积云洞请求。 */
   public void collectSkyRequests(FxFrame frame, EngineQuality.Spec quality, SkyRequest out) {
   }

   /** 可选（+）：声明本特效对 256 格多人并发天空渲染预算的负载权重（SA=1.0, 轨道炮=0.45, 默认=0）。 */
   public float skyBudgetWeight() {
      return 0.0F;
   }

   /** 可选（+）：向 Stage 4b {@code TEMPORAL} 局部历史帧重投影通道提交时间膨胀残影球域与施法者豁免配置。 */
   public void collectTemporalRequests(FxFrame frame, EngineQuality.Spec quality, TemporalRequest out) {
   }

   /** 可选（+）：向 Stage 4c {@code RIPPLE} GPU 2D Verlet 物理波场提交瞬态环形脉冲与解析波环兜底请求。 */
   public void collectRippleRequests(FxFrame frame, EngineQuality.Spec quality, RippleRequest out) {
   }

   public void contributeOptics(FxFrame frame, OpticsState optics) {
   }

   public float shake(FxFrame frame) {
      return 0.0F;
   }

   public void onRemoved() {
   }

   final void advance(ClientLevel level, boolean engineActive, GpuParticles particles) {
      this.tick(level);
      if (engineActive) {
         if (!this.cancelling) {
            this.emitParticles(level, particles);
         }
      } else if (!this.cancelling) {
         this.tickFallback(level);
      }
      this.age++;
      if (this.cancelling) {
         this.cancelAge++;
      }
   }

   public boolean finished() {
      if (this.cancelling && this.cancelAge >= this.cancelDuration) {
         return true;
      }
      if (this.indefiniteSustained) {
         return false;
      }
      return this.age >= this.lifetime;
   }

   public float age(float partialTick) {
      if (this.indefiniteSustained) {
         return this.age + partialTick;
      }
      return Math.min(this.age + partialTick, this.lifetime);
   }

   public int ageTicks() {
      return this.age;
   }
}
