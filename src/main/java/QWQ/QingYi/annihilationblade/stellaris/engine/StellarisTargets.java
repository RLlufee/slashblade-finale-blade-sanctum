package QWQ.QingYi.annihilationblade.stellaris.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * 星穹引擎全部离屏浮点目标的统一仓库（Step 3 终极升格：新增共享 24-bit 硬件自遮挡深度 RBO 供 body 与 hdrGeo 零穿模同步）。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisTargets {
   public static final int BLOOM_LEVELS = 6;

   /** 全分辨率线性 HDR 场景双附件乒乓目标（Attachment 0=改写世界, Attachment 1=场景纯自发光 SceneEmit）。 */
   public final StellarisSceneTarget sceneA = new StellarisSceneTarget();
   public final StellarisSceneTarget sceneB = new StellarisSceneTarget();
   /** GPU 首次 1 帧预烘焙 2048²/4096² 星穹浑天距离场缓存。 */
   public final StellarisRuneCache runeCache = new StellarisRuneCache();
   /** 3D 物理圆管浮雕法阵 2 附件 MRT（Attachment 0=HDR 辐射度, Attachment 1=RGBA32F ReliefMeta 深度与透射率）。 */
   public final StellarisReliefTarget relief = new StellarisReliefTarget();
   /** 预乘 Alpha 暗部本体层（按需分配，挂载共享 D24 硬件深度附件，不直接进入泛光）。 */
   public final FxTarget body = new FxTarget(FxTarget.Format.RGBA16F);
   /** 全分辨率 HDR 几何与 TBO 粒子/丝带累积层（加法混合，共享同一 D24 深度缓冲实现零穿模自遮挡发光）。 */
   public final FxTarget hdrGeo = new FxTarget(FxTarget.Format.RGBA16F);
   /** 低分辨率（0.5 ~ 1.0x）3 附件 MRT 目标：0=主辐射度/折射、1=线性深度/遮挡、2=纯自发光提取。 */
   public final StellarisMrtTarget heavyMrt = new StellarisMrtTarget();

   /** 6 级 HDR 泛光金字塔（降采样与升采样，导出近核锐利与远晕广域双频权重）。 */
   public final FxTarget[] bloomDown = new FxTarget[BLOOM_LEVELS];
   public final FxTarget[] bloomUp = new FxTarget[BLOOM_LEVELS];

   /** 1/4 分辨率电影级变形水平星芒（Anamorphic Streak）乒乓缓冲。 */
   public final FxTarget streakA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget streakB = new FxTarget(FxTarget.Format.RGBA16F);

   /** 自发光专属径向体积光（God Rays，带连续深度与 3D 浮雕遮挡）。 */
   public final FxTarget godRays = new FxTarget(FxTarget.Format.RGBA16F);

   /** 1×1 双缓冲全 GPU 自动曝光状态纹理（R = 当前曝光系数，G = 适应亮度），零 glReadPixels 阻塞。 */
   public final FxTarget exposureA = new FxTarget(FxTarget.Format.RG16F);
   public final FxTarget exposureB = new FxTarget(FxTarget.Format.RG16F);

   /** 半分辨率 Hold-Frame 视网膜闪盲残像持久目标（捕获完整预合成视觉烙印）。 */
   public final FxTarget holdFrame = new FxTarget(FxTarget.Format.RGBA16F);

   /** Step 3+ 通用三阶段空间扭曲偏移缓冲（RG=有符号屏幕 UV 偏移, B=加权刀光距离 arcDist*w, A=扭曲权重；RGBA16F 按需分配）。 */
   public final FxTarget warpMask = new FxTarget(FxTarget.Format.RGBA16F);
   /** Step 3.7 立体体积星海光幕 2 附件 MRT（0=HDR自发光+累计光学深度, 1=加权入射深度+相变元数据；按需惰性分配）。 */
   public final StellarisVeilTarget veil = new StellarisVeilTarget();
   /** Step 6.2 局部历史帧时间重投影乒乓目标（全分辨率 RGBA16F，按需惰性分配，内置 1.5/255 死区防脏痕）。 */
   public final FxTarget temporalA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget temporalB = new FxTarget(FxTarget.Format.RGBA16F);
   /** Step 6.3 GPU 2D Verlet 物理曲率波纹乒乓目标（低分辨率 RG16F：R=当前波高 u^n, G=上步波高 u^{n-1}，总显存 <400 KB）。 */
   public final FxTarget rippleA = new FxTarget(FxTarget.Format.RG16F);
   public final FxTarget rippleB = new FxTarget(FxTarget.Format.RG16F);
   /** Step 7.1 球壳 3 八度 Beer-Powder 体积云洞 2×2 棋盘时域乒乓目标（1/2 分辨率 RGBA16F，仅 SA 激活时惰性分配，约 7.9 MiB）。 */
   public final FxTarget cloudA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget cloudB = new FxTarget(FxTarget.Format.RGBA16F);
   /** Step 8.1 导演过场 Chapman 球面行星大气 Sky-View LUT 目标（256×192 RGBA16F，仅过场激活时惰性分配，约 384 KiB）。 */
   public final FxTarget skyLut = new FxTarget(FxTarget.Format.RGBA16F);

   // 共享 24-bit 硬件深度缓冲：同时挂接于 body 与 hdrGeo FBO，实现浑天仪/观测翼/双面星晶真 3D 硬件自遮挡
   private int sharedGeoDepthRbo;
   private int geoDepthWidth;
   private int geoDepthHeight;
   private int boundBodyFbo;
   private int boundHdrFbo;
   private boolean geoDepthReady;
   private boolean geoDepthFailed;

   public StellarisTargets() {
      for (int i = 0; i < BLOOM_LEVELS; i++) {
         this.bloomDown[i] = new FxTarget(FxTarget.Format.RGBA16F);
         this.bloomUp[i] = new FxTarget(FxTarget.Format.RGBA16F);
      }
   }

   /**
    * 按需惰性分配并同步挂接 24-bit 硬件深度 Renderbuffer 至 {@link #body} 与 {@link #hdrGeo} FBO。
    * 若驱动不支持则安全卸载并标记回退，绝不导致黑屏或崩溃。
    */
   public boolean ensureGeoDepthShared(int width, int height) {
      if (this.geoDepthFailed || !this.body.ready() || !this.hdrGeo.ready()) {
         return false;
      }
      int bodyFbo = this.body.framebuffer();
      int hdrFbo = this.hdrGeo.framebuffer();
      if (bodyFbo <= 0 || hdrFbo <= 0) {
         return false;
      }
      if (this.geoDepthReady
         && this.sharedGeoDepthRbo != 0
         && this.geoDepthWidth == width
         && this.geoDepthHeight == height
         && this.boundBodyFbo == bodyFbo
         && this.boundHdrFbo == hdrFbo) {
         return true;
      }

      int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int prevRbo = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
      try {
         if (this.sharedGeoDepthRbo == 0) {
            this.sharedGeoDepthRbo = GL30.glGenRenderbuffers();
         }
         if (this.geoDepthWidth != width || this.geoDepthHeight != height) {
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, this.sharedGeoDepthRbo);
            GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL14.GL_DEPTH_COMPONENT24, Math.max(1, width), Math.max(1, height));
            this.geoDepthWidth = width;
            this.geoDepthHeight = height;
            this.boundBodyFbo = 0;
            this.boundHdrFbo = 0;
         }

         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, bodyFbo);
         GL30.glFramebufferRenderbuffer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, this.sharedGeoDepthRbo);
         int statusBody = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);

         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, hdrFbo);
         GL30.glFramebufferRenderbuffer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, this.sharedGeoDepthRbo);
         int statusHdr = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);

         if (statusBody != GL30.GL_FRAMEBUFFER_COMPLETE || statusHdr != GL30.GL_FRAMEBUFFER_COMPLETE) {
            // 安全解绑并永久降级回无硬件深度模式
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, bodyFbo);
            GL30.glFramebufferRenderbuffer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, 0);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, hdrFbo);
            GL30.glFramebufferRenderbuffer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, 0);
            GL30.glDeleteRenderbuffers(this.sharedGeoDepthRbo);
            this.sharedGeoDepthRbo = 0;
            this.geoDepthReady = false;
            this.geoDepthFailed = true;
            Annihilationblade.LOGGER.warn(
               "[Stellaris Engine] Shared D24 GeoDepth incomplete (body=0x{}, hdr=0x{}); falling back cleanly.",
               Integer.toHexString(statusBody), Integer.toHexString(statusHdr)
            );
            return false;
         }

         this.boundBodyFbo = bodyFbo;
         this.boundHdrFbo = hdrFbo;
         this.geoDepthReady = true;
         return true;
      } catch (Throwable throwable) {
         this.geoDepthReady = false;
         this.geoDepthFailed = true;
         Annihilationblade.LOGGER.warn("[Stellaris Engine] Failed to attach shared D24 GeoDepth: {}", throwable.toString());
         return false;
      } finally {
         GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, prevRbo);
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
      }
   }

   /** 清空当前已绑定 FBO 的 24-bit 硬件深度缓冲（严格临时开启 depthMask(true) 防止 glClear 被驱动静默忽略）。 */
   public void clearGeoDepthOnBoundFbo() {
      if (!this.geoDepthReady) {
         return;
      }
      RenderSystem.depthMask(true);
      GL11.glClearDepth(1.0);
      GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
      RenderSystem.depthMask(false);
   }

   public boolean hasGeoDepthReady() {
      return this.geoDepthReady;
   }

   public void destroyAll() {
      if (this.sharedGeoDepthRbo != 0 && RenderSystem.isOnRenderThread()) {
         GL30.glDeleteRenderbuffers(this.sharedGeoDepthRbo);
         this.sharedGeoDepthRbo = 0;
      }
      this.geoDepthWidth = 0;
      this.geoDepthHeight = 0;
      this.boundBodyFbo = 0;
      this.boundHdrFbo = 0;
      this.geoDepthReady = false;
      this.geoDepthFailed = false;

      this.sceneA.destroy();
      this.sceneB.destroy();
      this.runeCache.destroy();
      this.relief.destroy();
      this.body.destroy();
      this.hdrGeo.destroy();
      this.heavyMrt.destroy();
      for (int i = 0; i < BLOOM_LEVELS; i++) {
         this.bloomDown[i].destroy();
         this.bloomUp[i].destroy();
      }
      this.streakA.destroy();
      this.streakB.destroy();
      this.godRays.destroy();
      this.exposureA.destroy();
      this.exposureB.destroy();
      this.holdFrame.destroy();
      this.warpMask.destroy();
      this.veil.destroy();
      this.temporalA.destroy();
      this.temporalB.destroy();
      this.rippleA.destroy();
      this.rippleB.destroy();
      this.cloudA.destroy();
      this.cloudB.destroy();
      this.skyLut.destroy();
   }
}
