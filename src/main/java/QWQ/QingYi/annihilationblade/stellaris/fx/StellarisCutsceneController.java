package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.NamedGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * SA「真空衰变·坍缩」2.4s「星海跃迁」全屏程序化导演过场控制器（Step 8.1 底座 × S1 破云七星星球；预留 Step 8.2 S2/S3 无缝对接）。
 * <p>
 * <ul>
 *   <li><b>零 Camera Mixin</b>：纯程序化虚拟相机，由解析二阶临界阻尼弹簧（{@link CritSpring}）驱动对数海拔、轨道偏移、回望目标、电影滚转与焦段；</li>
 *   <li><b>暂停/切屏安全纳秒时钟</b>：以 {@code System.nanoTime()} 驱动，单人 ESC 暂停绝对冻结，窗口切屏单帧步长钳位于 {@code 0.06s} 防跳帧；</li>
 *   <li><b>全维度自适应变体</b>：自动识别主世界露天 / 封闭洞穴 / 下界深渊 / 末地虚空，并支持调试指令强制指定维度预览；</li>
 *   <li><b>电影级沉浸包装</b>：过场期经由既有手部 Mixin 干净隐手、于 {@code RenderGuiOverlayEvent.Pre} 退让干扰 HUD 与开场幕标，
 *       于主合成后以零开销 {@code glScissor} 铺设 2.39:1 纯黑宽银幕黑边，并于 {@code RenderGuiEvent.Post} 渲染极简跳过提示与天文遥测微标。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class StellarisCutsceneController {
   public static final StellarisCutsceneController INSTANCE = new StellarisCutsceneController();

   /** 行星物理基准半径（km）与大气层高度（km），与 st_sky_lut / st_cinematic_s1 严格同源。 */
   public static final float PLANET_RADIUS_KM = 6360.0F;
   public static final float ATMO_HEIGHT_KM = 100.0F;

   /** S1 实战原速时长（20~36t = 0.80s）与高规格慢赏审片时长（5.6s）。 */
   private static final float S1_FAST_DURATION_SEC = 0.80F;
   private static final float S1_SLOW_DURATION_SEC = 5.60F;
   private static final float FADE_IN_SEC = 0.22F;
   private static final float FADE_OUT_SEC = 0.34F;
   private static final float SKIP_GRACE_SEC = 0.28F;
   private static final float SKIP_FADE_SEC = 0.22F;

   /** 导演过场运行模式（Step 8.1 实装 S1 慢赏/实战，预留 Step 8.2 全三幕/S2/S3 枚举）。 */
   public enum PlayMode {
      IDLE("IDLE"),
      DEBUG_S1_SLOW("S1-SLOW"),
      DEBUG_S1_FAST("S1-FAST");

      public final String tag;

      PlayMode(String tag) {
         this.tag = tag;
      }
   }

   /** 四维度自适应视觉变体编号（与着色器 envVariant 0..3 严格一致）。 */
   public enum EnvVariant {
      OVERWORLD_OPEN(0, "OVERWORLD"),
      CAVE_ENCLOSED(1, "CAVE"),
      NETHER_CAVERN(2, "NETHER"),
      END_VOID(3, "END");

      public final int code;
      public final String tag;

      EnvVariant(int code, String tag) {
         this.code = code;
         this.tag = tag;
      }
   }

   /**
    * 二阶临界阻尼弹簧（ζ = 1 解析精确积分）：任意帧率绝对无条件稳定、零过冲、电影摇臂级丝滑惯性。
    */
   private static final class CritSpring {
      float value;
      float velocity;

      void snap(float target) {
         this.value = target;
         this.velocity = 0.0F;
      }

      float step(float target, float omega, float dt) {
         if (dt <= 1.0E-5F) {
            return this.value;
         }
         float diff = this.value - target;
         float expTerm = (float)Math.exp(-omega * dt);
         float coeff = this.velocity + omega * diff;
         this.value = target + (diff + coeff * dt) * expTerm;
         this.velocity = (this.velocity - omega * coeff * dt) * expTerm;
         return this.value;
      }
   }

   /** 每帧向着色器与调试 HUD 发布的不可变虚拟镜头快照。 */
   public record FrameSnapshot(
      boolean active,
      PlayMode mode,
      EnvVariant envVariant,
      float s1Progress,
      float opacity,
      float letterboxAmount,
      float cloudBreakBurst,
      float pillarSurge,
      float speedNorm,
      float camLocalXKm,
      float camLocalYKm,
      float camLocalZKm,
      float camRadialAltKm,
      float tanHalfFov,
      float fovDeg,
      Vector3f camRight,
      Vector3f camUp,
      Vector3f camForward,
      Vector3f sunDirWorld,
      float sunIntensity,
      float seed01,
      float timeSec,
      float[] starSitesPacked
   ) {
   }

   private PlayMode mode = PlayMode.IDLE;
   private EnvVariant envVariant = EnvVariant.OVERWORLD_OPEN;
   private long seed = 0x57E11A21L;
   private float seed01 = 0.37F;
   private float durationSec = S1_SLOW_DURATION_SEC;
   private float elapsedSec;
   private float skipFadeRemainingSec;
   private boolean skipping;
   private long lastFrameNs;

   private final float[] starSitesPacked = new float[14];
   private final CritSpring spLogAlt = new CritSpring();
   private final CritSpring spOffX = new CritSpring();
   private final CritSpring spOffZ = new CritSpring();
   private final CritSpring spTgtX = new CritSpring();
   private final CritSpring spTgtY = new CritSpring();
   private final CritSpring spTgtZ = new CritSpring();
   private final CritSpring spRoll = new CritSpring();
   private final CritSpring spFov = new CritSpring();
   private final CritSpring spLetterbox = new CritSpring();

   // 最新一帧平滑相机与遥测快照（供 HUD、手部隐藏与管线直接读取）
   private volatile FrameSnapshot latestSnapshot;
   private volatile float cachedOpacity;
   private volatile float cachedLetterbox;
   private volatile float cachedAltKm;

   private StellarisCutsceneController() {
      this.rebuildStarSites(this.seed);
   }

   /** 供 `/stellaris debug test cutscene ...` 启动 S1 独立高规格预览（慢赏 / 原速 / 指定维度）。 */
   public boolean startDebugS1(boolean slowMotion, EnvVariant forcedEnv, long castSeed) {
      if (!StellarisShaders.cutsceneS1Ready() || !StellarisPipeline.INSTANCE.active()) {
         return false;
      }
      this.mode = slowMotion ? PlayMode.DEBUG_S1_SLOW : PlayMode.DEBUG_S1_FAST;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.seed = castSeed;
      this.seed01 = (float)(Math.abs(castSeed ^ (castSeed >>> 23)) % 10000L) / 10000.0F;
      this.durationSec = slowMotion ? S1_SLOW_DURATION_SEC : S1_FAST_DURATION_SEC;
      this.elapsedSec = 0.0F;
      this.skipping = false;
      this.skipFadeRemainingSec = 0.0F;
      this.lastFrameNs = System.nanoTime();
      this.rebuildStarSites(castSeed);
      this.snapSpringsToPose(0.0F);
      this.cachedOpacity = 0.05F;
      this.cachedLetterbox = 0.0F;
      this.cachedAltKm = 2.2F;
      this.latestSnapshot = this.buildSnapshot(0.0F, 0.05F, 0.0F);
      return true;
   }

   /** 立即请求平滑跳过（0.22s 快速黑丝绒收尾，不硬闪帧）。 */
   public void requestSkip() {
      if (this.mode == PlayMode.IDLE || this.skipping) {
         return;
      }
      this.skipping = true;
      this.skipFadeRemainingSec = SKIP_FADE_SEC;
   }

   /** 立即硬清空过场状态（切维度、登出、/stellaris debug clear 调用）。 */
   public void clear() {
      this.mode = PlayMode.IDLE;
      this.elapsedSec = 0.0F;
      this.skipping = false;
      this.skipFadeRemainingSec = 0.0F;
      this.lastFrameNs = 0L;
      this.cachedOpacity = 0.0F;
      this.cachedLetterbox = 0.0F;
      this.cachedAltKm = 0.0F;
      this.latestSnapshot = null;
   }

   public boolean isActive() {
      return this.mode != PlayMode.IDLE;
   }

   public PlayMode mode() {
      return this.mode;
   }

   public EnvVariant envVariant() {
      return this.envVariant;
   }

   public float currentOpacity() {
      return this.cachedOpacity;
   }

   public float currentLetterbox() {
      return this.cachedLetterbox;
   }

   public float currentAltKm() {
      return this.cachedAltKm;
   }

   @javax.annotation.Nullable
   public FrameSnapshot latestSnapshot() {
      return this.latestSnapshot;
   }

   /** 过场显著覆盖画面时通知既有手部 Mixin 彻底隐藏第一人称手臂/持刀（原版与 Iris 双兼容）。 */
   public boolean shouldHideFirstPersonHand() {
      return this.mode != PlayMode.IDLE && this.cachedOpacity > 0.30F;
   }

   /** 过场激活期间退让原版准星、快捷栏、血条及 A1 开场幕标，保障纯净 2.39:1 电影银幕。 */
   public boolean shouldSuppressHud() {
      return this.mode != PlayMode.IDLE && this.cachedOpacity > 0.14F;
   }

   /** 在渲染线程以暂停/切屏安全的高精度纳秒时钟推进虚拟镜头并返回本帧不可变快照。 */
   public FrameSnapshot advanceRenderFrame() {
      if (this.mode == PlayMode.IDLE) {
         this.cachedOpacity = 0.0F;
         this.cachedLetterbox = 0.0F;
         this.latestSnapshot = null;
         return null;
      }

      Minecraft mc = Minecraft.getInstance();
      boolean paused = mc.isPaused();
      long nowNs = System.nanoTime();
      float dt = 0.0F;
      if (!paused && this.lastFrameNs != 0L) {
         dt = Math.max(0.0F, Math.min(0.06F, (nowNs - this.lastFrameNs) / 1.0E9F));
      }
      this.lastFrameNs = nowNs;

      if (!paused) {
         this.elapsedSec += dt;
         if (this.skipping) {
            this.skipFadeRemainingSec -= dt;
            if (this.skipFadeRemainingSec <= 0.0F) {
               this.clear();
               return null;
            }
         } else if (this.elapsedSec >= this.durationSec) {
            this.clear();
            return null;
         }
      }

      float rawU = Mth.clamp(this.elapsedSec / Math.max(this.durationSec, 0.1F), 0.0F, 1.0F);
      // 淡入与收尾淡出包络（短速模式自动按比例压缩淡入淡出确保主体满屏充足展示）
      float fadeInDur = Math.min(FADE_IN_SEC, this.durationSec * 0.22F);
      float fadeOutDur = Math.min(FADE_OUT_SEC, this.durationSec * 0.24F);
      float inAlpha = smoothstep(0.0F, fadeInDur, this.elapsedSec);
      float outAlpha = 1.0F - smoothstep(Math.max(fadeInDur, this.durationSec - fadeOutDur), this.durationSec, this.elapsedSec);
      float opacity = Mth.clamp(inAlpha * outAlpha, 0.0F, 1.0F);
      if (this.skipping) {
         opacity *= Mth.clamp(this.skipFadeRemainingSec / SKIP_FADE_SEC, 0.0F, 1.0F);
      }

      float targetLetterbox = smoothstep(0.02F, 0.28F, opacity);
      this.stepSpringsToPose(rawU, targetLetterbox, dt);

      float letterbox = Mth.clamp(this.spLetterbox.value, 0.0F, 1.0F);
      FrameSnapshot snap = this.buildSnapshot(rawU, opacity, letterbox);
      this.cachedOpacity = opacity;
      this.cachedLetterbox = letterbox;
      this.cachedAltKm = snap.camRadialAltKm();
      this.latestSnapshot = snap;
      return snap;
   }

   /** 客户端 tick 仅负责世界切换保护与暂停后时钟续接，核心动画由纳秒渲染帧驱动保 144Hz 丝滑。 */
   public void tick(ClientLevel level, boolean paused) {
      if (this.mode == PlayMode.IDLE) {
         return;
      }
      if (level == null) {
         this.clear();
         return;
      }
      if (paused) {
         this.lastFrameNs = System.nanoTime();
      }
   }

   /** 向星穹引擎光学状态机注入电影级 S1 过场光效参数（与顶点 7-tap 自动曝光协同防打架）。 */
   public void contributeOptics(StellarisOpticsState optics) {
      FrameSnapshot snap = this.latestSnapshot;
      if (snap == null || !snap.active() || snap.opacity() <= 0.01F) {
         return;
      }
      float op = snap.opacity();
      optics.addBloomMultiplier(1.08F + 0.14F * snap.cloudBreakBurst());
      // 破云刹那与高空大气太阳日珥微唤醒冷青电影变形水平星芒（高阈值严控不糊屏）
      float streak = (0.28F + 0.56F * snap.cloudBreakBurst() + 0.26F * smoothstep(0.45F, 0.92F, snap.s1Progress())) * op;
      optics.addAnamorphicStreak(streak, 1.65F, 0x7AE8FF);
      // 过场已内置零 CS 顶点级 7-tap 物理大气自动曝光，满屏期间置低全局 1×1 自动曝光防止双曝光震荡
      if (op >= 0.95F) {
         optics.autoExposureWeight = 0.0F;
      }
   }

   /** 破云穿顶瞬间注入极轻微音爆感低频震屏（受原版 screenEffectScale 严格保护）。 */
   public float shakeStrength() {
      FrameSnapshot snap = this.latestSnapshot;
      if (snap == null || !snap.active()) {
         return 0.0F;
      }
      return (0.08F * snap.speedNorm() + 0.26F * snap.cloudBreakBurst()) * snap.opacity();
   }

   public String statusTag() {
      if (this.mode == PlayMode.IDLE) {
         return "IDLE";
      }
      FrameSnapshot snap = this.latestSnapshot;
      float u = snap != null ? snap.s1Progress() : 0.0F;
      return String.format(
         Locale.ROOT, "%s/%s %.0f%% alt=%.0fkm",
         this.mode.tag, this.envVariant.tag, u * 100.0F, this.cachedAltKm
      );
   }

   /** 根据当前客户端所在维度与玩家头顶天空光照自动推断最贴切的过场维度变体。 */
   public static EnvVariant detectCurrentEnvironment() {
      Minecraft mc = Minecraft.getInstance();
      ClientLevel level = mc.level;
      if (level == null) {
         return EnvVariant.OVERWORLD_OPEN;
      }
      if (level.dimension() == Level.END) {
         return EnvVariant.END_VOID;
      }
      if (level.dimension() == Level.NETHER) {
         return EnvVariant.NETHER_CAVERN;
      }
      if (mc.player != null && !level.canSeeSky(mc.player.blockPosition().above(2))) {
         return EnvVariant.CAVE_ENCLOSED;
      }
      return EnvVariant.OVERWORLD_OPEN;
   }

   /** 依据 SevenStarPattern 确定性星座锚点构造 7 个归一化极平面坐标，与实景 100% 同源对齐。 */
   private void rebuildStarSites(long castSeed) {
      for (int i = 0; i < SevenStarPattern.STAR_COUNT; i++) {
         Vec3 off = SevenStarPattern.starAnchorOffset(castSeed, i, 1.0);
         this.starSitesPacked[i * 2] = Mth.clamp((float)off.x, -1.0F, 1.0F);
         this.starSitesPacked[i * 2 + 1] = Mth.clamp((float)off.z, -1.0F, 1.0F);
      }
   }

   /** 计算 S1 进度 u ∈ [0,1] 对应的导演目标关键帧（破云跃升 → 平流层回望 → 近地轨道斜角俯瞰七星星球）。 */
   private void evaluateTargetPose(float u, float[] out) {
      // S1 三段平滑进度：
      //   p1: 0.00 -> 0.28（冲破云层）
      //   p2: 0.28 -> 0.65（冲出平流层俯仰回望弧形大气临边）
      //   p3: 0.65 -> 1.00（高轨道斜角宏伟俯瞰七星星球与太阳临边）
      float altLog;
      float offX;
      float offZ;
      float tgtX;
      float tgtY;
      float tgtZ;
      float rollDeg;
      float fovDeg;

      if (u < 0.28F) {
         float k = smoothstep(0.0F, 0.28F, u);
         altLog = Mth.lerp(k, (float)Math.log(3.6), (float)Math.log(26.0));
         offX = Mth.lerp(k, -8.5F, -24.0F);
         offZ = Mth.lerp(k, 24.0F, 54.0F);
         tgtX = Mth.lerp(k, 0.0F, 10.0F);
         tgtY = Mth.lerp(k, 11.0F, 28.0F);
         tgtZ = Mth.lerp(k, 0.0F, -12.0F);
         rollDeg = Mth.lerp(k, -1.5F, -5.8F);
         fovDeg = Mth.lerp(k, 74.0F, 70.0F);
      } else if (u < 0.65F) {
         float k = smoothstep(0.28F, 0.65F, u);
         altLog = Mth.lerp(k, (float)Math.log(26.0), (float)Math.log(460.0));
         offX = Mth.lerp(k, -24.0F, -280.0F);
         offZ = Mth.lerp(k, 54.0F, 640.0F);
         tgtX = Mth.lerp(k, 10.0F, 140.0F);
         tgtY = Mth.lerp(k, 28.0F, -95.0F);
         tgtZ = Mth.lerp(k, -12.0F, -130.0F);
         rollDeg = Mth.lerp(k, -5.8F, -7.6F);
         fovDeg = Mth.lerp(k, 70.0F, 60.0F);
      } else {
         float k = smoothstep(0.65F, 1.0F, u);
         float endBoost = (this.envVariant == EnvVariant.END_VOID) ? 1.24F : 1.0F;
         altLog = Mth.lerp(k, (float)Math.log(460.0), (float)Math.log(2450.0 * endBoost));
         offX = Mth.lerp(k, -280.0F, -1080.0F * endBoost);
         offZ = Mth.lerp(k, 640.0F, 2450.0F * endBoost);
         tgtX = Mth.lerp(k, 140.0F, 240.0F);
         tgtY = Mth.lerp(k, -95.0F, -520.0F);
         tgtZ = Mth.lerp(k, -130.0F, -280.0F);
         rollDeg = Mth.lerp(k, -7.6F, -4.0F);
         fovDeg = Mth.lerp(k, 60.0F, this.envVariant == EnvVariant.END_VOID ? 62.0F : 56.0F);
      }

      out[0] = altLog;
      out[1] = offX;
      out[2] = offZ;
      out[3] = tgtX;
      out[4] = tgtY;
      out[5] = tgtZ;
      out[6] = rollDeg * ((float)Math.PI / 180.0F);
      out[7] = fovDeg;
   }

   private void snapSpringsToPose(float u) {
      float[] p = new float[8];
      this.evaluateTargetPose(u, p);
      this.spLogAlt.snap(p[0]);
      this.spOffX.snap(p[1]);
      this.spOffZ.snap(p[2]);
      this.spTgtX.snap(p[3]);
      this.spTgtY.snap(p[4]);
      this.spTgtZ.snap(p[5]);
      this.spRoll.snap(p[6]);
      this.spFov.snap(p[7]);
      this.spLetterbox.snap(0.0F);
   }

   private void stepSpringsToPose(float u, float targetLetterbox, float dt) {
      float[] p = new float[8];
      this.evaluateTargetPose(u, p);
      // 实战 0.8s 节奏紧致迅疾（较高固有频率 ω），慢赏 5.6s 展现雄浑电影摇臂阻尼
      float paceScale = (this.mode == PlayMode.DEBUG_S1_FAST) ? 2.4F : 1.0F;
      float omegaPos = 7.5F * paceScale;
      float omegaAim = 6.2F * paceScale;
      this.spLogAlt.step(p[0], omegaPos, dt);
      this.spOffX.step(p[1], omegaPos, dt);
      this.spOffZ.step(p[2], omegaPos, dt);
      this.spTgtX.step(p[3], omegaAim, dt);
      this.spTgtY.step(p[4], omegaAim, dt);
      this.spTgtZ.step(p[5], omegaAim, dt);
      this.spRoll.step(p[6], 5.5F * paceScale, dt);
      this.spFov.step(p[7], 6.0F * paceScale, dt);
      this.spLetterbox.step(targetLetterbox, 11.0F, dt);
   }

   private FrameSnapshot buildSnapshot(float u, float opacity, float letterbox) {
      float localY = (float)Math.exp(this.spLogAlt.value);
      float localX = this.spOffX.value;
      float localZ = this.spOffZ.value;

      float roX = localX;
      float roY = PLANET_RADIUS_KM + localY;
      float roZ = localZ;
      float rCam = (float)Math.sqrt((double)roX * roX + (double)roY * roY + (double)roZ * roZ);
      float radialAltKm = Math.max(0.15F, rCam - PLANET_RADIUS_KM);

      Vector3f localUp = new Vector3f(roX / rCam, roY / rCam, roZ / rCam);
      Vector3f forward = new Vector3f(
         this.spTgtX.value - localX,
         this.spTgtY.value - localY,
         this.spTgtZ.value - localZ
      );
      if (forward.lengthSquared() < 1.0E-5F) {
         forward.set(0.0F, 0.0F, -1.0F);
      } else {
         forward.normalize();
      }

      // 以球面局部天顶构造零万向节锁右/上基，再施加电影级平滑滚转 roll
      Vector3f refUp = Math.abs(forward.dot(localUp)) > 0.96F ? new Vector3f(0.0F, 0.0F, -1.0F) : localUp;
      Vector3f right = new Vector3f(forward).cross(refUp).normalize();
      Vector3f up = new Vector3f(right).cross(forward).normalize();
      float cosR = Mth.cos(this.spRoll.value);
      float sinR = Mth.sin(this.spRoll.value);
      Vector3f rolledRight = new Vector3f(right).mul(cosR).add(new Vector3f(up).mul(sinR)).normalize();
      Vector3f rolledUp = new Vector3f(rolledRight).cross(forward).normalize();

      // 太阳落于右后晨昏新月临边：令施法北极稳居极夜暗半球、右上缘绽放刀锋瑞利蓝弧与太阳日珥！
      Vector3f sunDir = new Vector3f(0.76F, -0.22F, -0.61F).normalize();
      float sunIntensity = switch (this.envVariant) {
         case NETHER_CAVERN -> 15.5F;
         case END_VOID -> 14.0F;
         default -> 18.5F;
      };

      // 破云瞬间银白雾涌峰值（恰好吻合相机穿破 12~15 km 云顶刹那）
      float breakDist = (radialAltKm - 13.5F) / 4.2F;
      float cloudBreakBurst = (this.envVariant == EnvVariant.END_VOID)
         ? 0.0F
         : (float)Math.exp(-breakDist * breakDist) * (1.0F - smoothstep(0.42F, 0.58F, u));
      float pillarSurge = 0.55F + 0.45F * smoothstep(0.08F, 0.85F, u);
      float speedNorm = smoothstep(0.04F, 0.22F, u) * (1.0F - smoothstep(0.55F, 0.88F, u));

      float fovDeg = Mth.clamp(this.spFov.value, 42.0F, 88.0F);
      float tanHalfFov = (float)Math.tan(Math.toRadians(fovDeg * 0.5F));

      return new FrameSnapshot(
         true,
         this.mode,
         this.envVariant,
         u,
         opacity,
         letterbox,
         cloudBreakBurst,
         pillarSurge,
         speedNorm,
         localX,
         localY,
         localZ,
         radialAltKm,
         tanHalfFov,
         fovDeg,
         rolledRight,
         rolledUp,
         forward,
         sunDir,
         sunIntensity,
         this.seed01,
         this.elapsedSec,
         this.starSitesPacked.clone()
      );
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   // ═══════════════════════════════════════════════════════════════════════════════
   // Forge 客户端事件监听：HUD 退让 + 极简跳过提示/遥测微标 + 安全按键跳过
   // ═══════════════════════════════════════════════════════════════════════════════

   @SubscribeEvent(priority = EventPriority.HIGH)
   public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
      if (!INSTANCE.shouldSuppressHud()) {
         return;
      }
      NamedGuiOverlay overlay = event.getOverlay();
      ResourceLocation id = overlay.id();
      if (id.equals(VanillaGuiOverlay.CROSSHAIR.id())
         || id.equals(VanillaGuiOverlay.HOTBAR.id())
         || id.equals(VanillaGuiOverlay.PLAYER_HEALTH.id())
         || id.equals(VanillaGuiOverlay.ARMOR_LEVEL.id())
         || id.equals(VanillaGuiOverlay.FOOD_LEVEL.id())
         || id.equals(VanillaGuiOverlay.AIR_LEVEL.id())
         || id.equals(VanillaGuiOverlay.MOUNT_HEALTH.id())
         || id.equals(VanillaGuiOverlay.JUMP_BAR.id())
         || id.equals(VanillaGuiOverlay.EXPERIENCE_BAR.id())
         || id.equals(VanillaGuiOverlay.ITEM_NAME.id())
         || id.equals(VanillaGuiOverlay.POTION_ICONS.id())
         || id.equals(VanillaGuiOverlay.BOSS_EVENT_PROGRESS.id())
         || id.equals(VanillaGuiOverlay.VIGNETTE.id())
         || id.equals(VanillaGuiOverlay.SPYGLASS.id())
         || id.equals(VanillaGuiOverlay.HELMET.id())
         || id.equals(VanillaGuiOverlay.FROSTBITE.id())
         || id.equals(VanillaGuiOverlay.PORTAL.id())) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onRenderGuiPost(RenderGuiEvent.Post event) {
      FrameSnapshot snap = INSTANCE.latestSnapshot;
      if (snap == null || !snap.active() || snap.opacity() <= 0.12F) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.options.hideGui) {
         return;
      }
      float screenScale = (float)Mth.clamp(mc.options.screenEffectScale().get(), 0.0, 1.0);
      if (screenScale <= 0.02F) {
         return;
      }

      GuiGraphics g = event.getGuiGraphics();
      Font font = mc.font;
      int sw = event.getWindow().getGuiScaledWidth();
      int sh = event.getWindow().getGuiScaledHeight();

      // 计算与 2.39:1 物理黑边精确对齐的安全文字基线
      int barGuiH = computeLetterboxGuiHeight(sw, sh, snap.letterboxAmount());
      float textAlpha = Mth.clamp(snap.opacity() * smoothstep(0.06F, 0.22F, snap.s1Progress() + 0.08F), 0.0F, 1.0F);
      int alphaByte = Math.round(textAlpha * 210.0F);
      if (alphaByte < 8) {
         return;
      }

      // 1. 右下角黑边内极简冷银青跳过提示（不遮挡一像素有效画幅！）
      Component skipHint = Component.translatable("hud.annihilationblade.cutscene.skip_hint");
      int hintW = font.width(skipHint);
      int hintX = sw - hintW - 14;
      int hintY = barGuiH >= 14 ? (sh - barGuiH / 2 - 4) : (sh - 16);
      int hintCol = (alphaByte << 24) | 0xA8DCF8;
      g.drawString(font, skipHint, hintX, hintY, hintCol, false);

      // 2. 左上角黑边内克制天文轨道遥测微标（ALT / ORBITAL LOCK，凸显星穹「尺度并置」美学）
      if (barGuiH >= 14 && StellarisConfigSnapshot.current().saCastBannerEnabled()) {
         String tele = String.format(
            Locale.ROOT, "STELLARIS // ALT %04.0f KM  |  %s  |  SEVEN-STAR ORBIT",
            snap.camRadialAltKm(), snap.envVariant().tag
         );
         int teleAlpha = Math.round(textAlpha * 165.0F);
         if (teleAlpha >= 8) {
            int teleY = Math.max(4, barGuiH / 2 - 4);
            g.drawString(font, tele, 14, teleY, (teleAlpha << 24) | 0x7AD8FF, false);
         }
      }
   }

   @SubscribeEvent
   public static void onKeyInput(InputEvent.Key event) {
      if (!INSTANCE.isActive() || INSTANCE.skipping || INSTANCE.elapsedSec < SKIP_GRACE_SEC) {
         return;
      }
      if (event.getAction() != GLFW.GLFW_PRESS) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.screen != null) {
         return;
      }
      int key = event.getKey();
      // 保留 ESC（暂停）、F1/F2/F3/F11（隐藏 HUD / 截图 / 调试 / 全屏）和修饰键，其余按键直接安全跳过
      if (key == GLFW.GLFW_KEY_ESCAPE
         || key == GLFW.GLFW_KEY_F1
         || key == GLFW.GLFW_KEY_F2
         || key == GLFW.GLFW_KEY_F3
         || key == GLFW.GLFW_KEY_F11
         || key == GLFW.GLFW_KEY_LEFT_SHIFT
         || key == GLFW.GLFW_KEY_RIGHT_SHIFT
         || key == GLFW.GLFW_KEY_LEFT_CONTROL
         || key == GLFW.GLFW_KEY_RIGHT_CONTROL
         || key == GLFW.GLFW_KEY_LEFT_ALT
         || key == GLFW.GLFW_KEY_RIGHT_ALT) {
         return;
      }
      INSTANCE.requestSkip();
   }

   @SubscribeEvent
   public static void onMouseClick(InputEvent.MouseButton.Pre event) {
      if (!INSTANCE.isActive() || INSTANCE.skipping || INSTANCE.elapsedSec < SKIP_GRACE_SEC) {
         return;
      }
      if (event.getAction() != GLFW.GLFW_PRESS) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.screen != null) {
         return;
      }
      INSTANCE.requestSkip();
      event.setCanceled(true);
   }

   /** 计算 2.39:1 宽银幕电影黑边在当前视口下的单侧像素高度（21:9 超宽屏自动归零不挤压画面）。 */
   public static int computeLetterboxPixelHeight(int pixelWidth, int pixelHeight, float letterboxAmount) {
      if (pixelWidth <= 0 || pixelHeight <= 0 || letterboxAmount <= 0.002F) {
         return 0;
      }
      float targetAspect = 2.39F;
      float activeH = pixelWidth / targetAspect;
      float rawBar = (pixelHeight - activeH) * 0.5F;
      if (rawBar <= 1.0F) {
         return 0;
      }
      return Math.min(pixelHeight / 3, Math.round(rawBar * Mth.clamp(letterboxAmount, 0.0F, 1.0F)));
   }

   private static int computeLetterboxGuiHeight(int guiWidth, int guiHeight, float letterboxAmount) {
      return computeLetterboxPixelHeight(guiWidth, guiHeight, letterboxAmount);
   }
}
