package QWQ.QingYi.annihilationblade.stellaris.fx.vacuum;

import QWQ.QingYi.annihilationblade.annihilation_blade.client.ClientBladeVision;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.geometry.FxGeometry;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSkyRequest;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.audio.StellarisProceduralAudio;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCraterAbyssRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.CelestialNebulaDomePass;
import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisCastBanner;
import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisCloudHolePass;
/**
 * SA「真空衰变·坍缩」独立轻量化四级错峰退场余韵实体（Step 7.5 · 决策 3A）。
 * <p>
 * 与 184t 实战冷却/锁招完全解耦：仅当 {@link VacuumCollapseFx} 完整经历 134t 终幕爆裂且未被中途打断时，
 * 于 {@code 168t} 无缝交接生成，零重型通道（无黑洞 HEAVY_MRT / 无 WorldCapture / 无 ReliefPass / 无 StarSeaVeil / 无天雷），
 * 用可配置的 <b>30s 主余韵 + 可选持续漂移云洞伤疤</b> 铸就战后纪念碑：
 * <ul>
 *   <li><b>L1 静谧余波（0~4s）</b>：无缝承接 168t 星系盘残雾与冷青余晖，底部浮现极简天文余韵注脚，0.8s 起渐入深空和声循环音；</li>
 *   <li><b>L2 战场冷却与天穹黎明（0~27s）</b>：星图大地率先于 0~7.5s 消退，冷黑曜焦痕与 14+28 非 Voronoi 冷却裂脉持续发光冷却至 27s；
 *       天穹星海于 5~16s 如拂晓般从地平线向天顶缓缓退回原天色；爆心升起轻盈飘逸的上升电离气丝与双向垂直星尘（高空落星灰 × 地表升浮光尘），将天空完整留给深空星海与旋涡星系；</li>
 *   <li><b>L3 3D 视差深渊陨坑三阶段仪式收官（0~30s）</b>：0~18s 满口展示无底深空星海与冷却黑曜断崖 → 18~26s 缓收 →
 *       26~30s 收缩并亮起冰青×星白×星金维度缝合环 → 30.0s 闭合瞬间绽放 8 芒韦布衍射星光并敲响 {@code stellaris_horizon_seal} 利底亚晶钟；</li>
 *   <li><b>L4 主世界露天持续漂移云洞伤疤（可选，默认关闭）</b>：9 步 2×2 棋盘低成本体积云洞随高空风慢速漂移，由夜幕风暴眼无缝过渡为自然冷银积云伤疤，
 *       于 45~75s 缓慢向内愈合消散。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class VacuumAftermathFx extends StellarisEffect {
   public static final int MAX_CONCURRENT = 2;

   private static final int COL_SAPPHIRE = 0x1E6BFF;
   private static final int COL_CYAN = 0x1DF5FF;
   private static final int COL_WHITE = 0xF2FAFF;
   private static final int COL_GOLD = 0xF4C86A;
   private static final int COL_INDIGO = 0x263EBA;

   private static int activeInstances;
   private static String lastStageTag = "IDLE";
   private static float lastRemainingSec;
   private static boolean lastCloudScarActive;

   private final Vec3 groundCenter;
   private final float zoneRadius;
   private final float visualScale;
   private final float craterMouthR;
   private final long seed;
   private final float seed01;
   private final VacuumCollapseFx.EnvironmentKind environmentKind;
   private final float ceilingClearance;
   private final float cloudBaseRelY;
   private final boolean enclosedSpace;
   private final Vec3 windDirXZ;
   private final Vec3[] starSkyDirs;

   private final int aftermathTicks;
   private final int cloudScarTicks;
   private final float initialCooling;
   private final float initialStarMapAlpha;

   @Nullable private StellarisProceduralAudio.Handle droneHandle;
   private boolean droneStarted;
   private boolean sealChimePlayed;
   private float sealGlintStartAge = -1.0F;

   private final float[] zeroAnchors = new float[7 * 4];

   private VacuumAftermathFx(
      Vec3 groundCenter,
      float zoneRadius,
      float visualScale,
      float craterMouthR,
      long seed,
      VacuumCollapseFx.EnvironmentKind envKind,
      float ceilingClearance,
      float cloudBaseRelY,
      Vec3[] starSkyDirs,
      int aftermathTicks,
      int cloudScarTicks,
      float initialCooling,
      float initialStarMapAlpha
   ) {
      super(Math.max(aftermathTicks + 16, cloudScarTicks) + 6);
      this.groundCenter = groundCenter;
      this.zoneRadius = Mth.clamp(zoneRadius, 16.0F, 96.0F);
      this.visualScale = Mth.clamp(visualScale, 0.72F, 1.55F);
      this.craterMouthR = Mth.clamp(craterMouthR, 6.5F, 18.0F);
      this.seed = seed;
      this.seed01 = hash01(seed, 37);
      this.environmentKind = envKind != null ? envKind : VacuumCollapseFx.EnvironmentKind.OVERWORLD_OPEN;
      this.ceilingClearance = Math.max(4.0F, ceilingClearance);
      this.cloudBaseRelY = Math.max(54.0F, cloudBaseRelY);
      this.enclosedSpace = (this.environmentKind == VacuumCollapseFx.EnvironmentKind.CAVE_ENCLOSED
         || this.environmentKind == VacuumCollapseFx.EnvironmentKind.NETHER_CAVERN);
      double windAng = this.seed01 * Math.PI * 2.0 + 0.65;
      this.windDirXZ = new Vec3(Math.cos(windAng), 0.0, Math.sin(windAng));
      this.starSkyDirs = starSkyDirs != null ? Arrays.copyOf(starSkyDirs, starSkyDirs.length) : null;
      this.aftermathTicks = Math.max(0, aftermathTicks);
      this.cloudScarTicks = (this.environmentKind == VacuumCollapseFx.EnvironmentKind.OVERWORLD_OPEN) ? Math.max(0, cloudScarTicks) : 0;
      this.initialCooling = Mth.clamp(initialCooling, 0.0F, 0.65F);
      this.initialStarMapAlpha = Mth.clamp(initialStarMapAlpha, 0.0F, 1.0F);
      activeInstances++;
   }

   /**
    * 由 {@link VacuumCollapseFx} 在 {@code 168t} 无缝交接生成独立余韵实例。
    * 自动读取配置项 {@code stellaris_sa_aftermath_seconds / stellaris_sa_cloud_scar_seconds}，
    * 并严格维持同屏最多 {@value #MAX_CONCURRENT} 座余韵（超出时令最旧一座 1.5s 平滑淡出）。
    */
   public static void spawnFromCollapse(
      Vec3 groundCenter,
      float zoneRadius,
      float visualScale,
      float craterMouthR,
      long seed,
      VacuumCollapseFx.EnvironmentKind envKind,
      float ceilingClearance,
      @Nullable Vec3[] starSkyDirs,
      float initialCooling,
      float initialStarMapAlpha
   ) {
      spawnFromCollapse(
         groundCenter, zoneRadius, visualScale, craterMouthR, seed,
         envKind, ceilingClearance, 56.0F, starSkyDirs, initialCooling, initialStarMapAlpha
      );
   }

   /** 与 {@link VacuumCollapseFx} 云洞底高同步的交接入口，确保 168t 交接瞬间零高低跳变。 */
   public static void spawnFromCollapse(
      Vec3 groundCenter,
      float zoneRadius,
      float visualScale,
      float craterMouthR,
      long seed,
      VacuumCollapseFx.EnvironmentKind envKind,
      float ceilingClearance,
      float cloudBaseRelY,
      @Nullable Vec3[] starSkyDirs,
      float initialCooling,
      float initialStarMapAlpha
   ) {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      int aftTicks = Math.round(Mth.clamp(snap.saAftermathSeconds(), 0.0F, 90.0F) * 20.0F);
      int scarTicks = (envKind == VacuumCollapseFx.EnvironmentKind.OVERWORLD_OPEN)
         ? Math.round(Mth.clamp(snap.saCloudScarSeconds(), 0.0F, 180.0F) * 20.0F)
         : 0;
      if (aftTicks <= 0 && scarTicks <= 0) {
         return;
      }

      // 维持最多 MAX_CONCURRENT 座并发余韵：超出上限时让最旧的一座在 30t (1.5s) 内优雅退场并停音
      List<VacuumAftermathFx> existing = new ArrayList<>();
      StellarisManager.collectActive(VacuumAftermathFx.class, existing);
      int nonCancelling = 0;
      for (int i = 0; i < existing.size(); i++) {
         if (!existing.get(i).isCancelling()) {
            nonCancelling++;
         }
      }
      int toFade = (nonCancelling + 1) - MAX_CONCURRENT;
      for (int i = 0; i < existing.size() && toFade > 0; i++) {
         VacuumAftermathFx old = existing.get(i);
         if (!old.isCancelling()) {
            old.fadeOutGracefully(30);
            toFade--;
         }
      }

      VacuumAftermathFx fx = new VacuumAftermathFx(
         groundCenter,
         zoneRadius,
         visualScale,
         craterMouthR,
         seed,
         envKind,
         ceilingClearance,
         cloudBaseRelY,
         starSkyDirs,
         aftTicks,
         scarTicks,
         initialCooling,
         initialStarMapAlpha
      );
      StellarisManager.add(fx);
      if (aftTicks > 0) {
         StellarisCastBanner.triggerAftermathFootnote(groundCenter);
      }
   }

   /** 新 SA 在附近释放或并发超限时优雅提前退场。 */
   public void fadeOutGracefully(int fadeTicks) {
      if (this.droneHandle != null) {
         this.droneHandle.stopNow();
         this.droneHandle = null;
      }
      this.beginCancelFade(Math.max(8, fadeTicks));
   }

   /** 供新 {@link VacuumCollapseFx} 开场时柔和收敛极近距离的旧余韵，防止两座巨坑叠在一起。 */
   public static void softenOverlapping(Vec3 newCenter, double radius) {
      List<VacuumAftermathFx> existing = new ArrayList<>();
      StellarisManager.collectActive(VacuumAftermathFx.class, existing);
      double r2 = radius * radius;
      for (int i = 0; i < existing.size(); i++) {
         VacuumAftermathFx fx = existing.get(i);
         if (!fx.isCancelling() && fx.groundCenter.distanceToSqr(newCenter) <= r2) {
            fx.fadeOutGracefully(24);
         }
      }
   }

   public static int activeCount() {
      return Math.max(0, activeInstances);
   }

   public static String lastStageTag() {
      return activeInstances > 0 ? lastStageTag : "IDLE";
   }

   public static float lastRemainingSeconds() {
      return activeInstances > 0 ? lastRemainingSec : 0.0F;
   }

   public static boolean lastCloudScarActive() {
      return activeInstances > 0 && lastCloudScarActive;
   }

   public static void resetDiagnostics() {
      activeInstances = 0;
      lastStageTag = "IDLE";
      lastRemainingSec = 0.0F;
      lastCloudScarActive = false;
   }

   @Override
   public void onRemoved() {
      if (this.droneHandle != null) {
         this.droneHandle.stopNow();
         this.droneHandle = null;
      }
      activeInstances = Math.max(0, activeInstances - 1);
      if (activeInstances == 0) {
         resetDiagnostics();
      }
   }

   @Override
   public Vec3 focus() {
      return this.groundCenter;
   }

   @Override
   public double cullDistance() {
      return Math.max(340.0, this.zoneRadius * 5.2);
   }

   @Override
   public float skyBudgetWeight() {
      return 0.28F;
   }

   private float aftRatio(float partialTick) {
      if (this.aftermathTicks <= 0) {
         return 2.0F;
      }
      return this.age(partialTick) / (float)this.aftermathTicks;
   }

   private float scarRatio(float partialTick) {
      if (this.cloudScarTicks <= 0) {
         return 2.0F;
      }
      return this.age(partialTick) / (float)this.cloudScarTicks;
   }

   private float masterAlpha(float partialTick) {
      return this.cancelAlpha(partialTick);
   }

   private float cloudScarAlpha(float sr, float gAlpha) {
      if (this.cloudScarTicks <= 0 || sr >= 1.0F) {
         return 0.0F;
      }
      float outFade = 1.0F - smoothstep(0.84F, 1.0F, sr);
      return outFade * gAlpha;
   }

   private Vec3 driftingCloudCenter(float partialTick) {
      float sec = this.age(partialTick) * 0.05F;
      double driftDist = sec * 0.34;
      return this.groundCenter.add(this.windDirXZ.x * driftDist, 0.0, this.windDirXZ.z * driftDist);
   }

   @Override
   public void tick(ClientLevel level) {
      float ar = this.aftRatio(0.0F);
      float sr = this.scarRatio(0.0F);
      float gAlpha = this.masterAlpha(0.0F);

      int remainTicks = Math.max(0, this.lifetime - this.age);
      lastRemainingSec = remainTicks * 0.05F;
      lastCloudScarActive = (this.cloudScarTicks > 0 && sr < 1.0F && !this.isCancelling());
      if (ar < 0.14F) {
         lastStageTag = "L1:余波静谧";
      } else if (ar < 0.60F) {
         lastStageTag = "L2:冷却×烟柱";
      } else if (ar < 1.0F) {
         lastStageTag = "L3:视界闭合";
      } else if (sr < 1.0F) {
         lastStageTag = "L4:云洞伤疤";
      } else {
         lastStageTag = "DONE";
      }

      // 1. 仅在云洞伤疤仍显著存在且玩家处于观景区时抑制原版方块平云，末期柔和放回
      if (!this.isCancelling()) {
         Minecraft mc = Minecraft.getInstance();
         boolean inView = mc.player != null
            && mc.player.position().distanceToSqr(this.groundCenter) <= 290.0 * 290.0;
         if (inView) {
            if (this.environmentKind == VacuumCollapseFx.EnvironmentKind.OVERWORLD_OPEN && sr < 0.92F) {
               StellarisCloudSuppression.requestSuppress(4);
            } else if (ar < 0.50F) {
               ClientBladeVision.suppressFullbrightForTicks(4);
            }
         }
      }

      // 2. L2 深空余韵低频和声循环音（0.8s 渐入 → 温柔持续 → 65% 时长丝滑渐隐关闭）
      if (this.aftermathTicks >= 80 && !this.isCancelling()) {
         float sec = this.age * 0.05F;
         if (!this.droneStarted && sec >= 0.65F && ar < 0.60F) {
            this.droneStarted = true;
            this.droneHandle = StellarisProceduralAudio.startAftermathDrone(this.groundCenter, 0.56F);
         }
         if (this.droneHandle != null) {
            float envIn = smoothstep(0.65F, 2.2F, sec);
            float envOut = 1.0F - smoothstep(0.46F, 0.68F, ar);
            float env = envIn * envOut * gAlpha;
            if (env <= 0.008F && ar > 0.45F) {
               this.droneHandle.stopNow();
               this.droneHandle = null;
            } else {
               this.droneHandle.setEnvelope(env);
            }
         }
      }

      // 3. L3 30.0s 陨坑视界彻底闭合瞬间：敲响利底亚星穹晶钟 + 点亮最后一枚 8 芒韦布衍射星光与升空星辉
      if (!this.sealChimePlayed && !this.isCancelling() && this.aftermathTicks >= 40 && ar >= 0.985F) {
         this.sealChimePlayed = true;
         this.sealGlintStartAge = (float)this.age;
         StellarisProceduralAudio.playHorizonSeal(this.groundCenter, 0.95F);
         this.burstFinalSealSparks(StellarisManager.particles(), gAlpha);
      }
   }

   private void burstFinalSealSparks(StellarisParticles particles, float gAlpha) {
      Vec3 core = this.groundCenter.add(0.0, 0.65, 0.0);
      int count = 24;
      for (int i = 0; i < count; i++) {
         double ang = (Math.PI * 2.0 * i / count) + hash01(this.seed + 5100L, i) * 0.35;
         float spd = 0.08F + hash01(this.seed + 5300L, i * 7) * 0.18F;
         float vy = 0.14F + hash01(this.seed + 5700L, i * 11) * 0.22F;
         int rgb = (i % 4 == 0) ? COL_GOLD : ((i % 2 == 0) ? COL_WHITE : COL_CYAN);
         particles.spawn(
            core.x + Math.cos(ang) * 0.6, core.y, core.z + Math.sin(ang) * 0.6,
            (float)(Math.cos(ang) * spd), vy, (float)(Math.sin(ang) * spd),
            core.x, core.y + 18.0, core.z,
            0.0F, 1.0F, 0.0F, 0.18F,
            0.068F + (i % 3) * 0.022F, 0.35F,
            rgb, 3.2F * gAlpha, 34 + (i % 18),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (i % 2 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   @Override
   public void collectSkyRequests(FxFrame frame, StellarisQuality.Spec quality, StellarisSkyRequest out) {
      float ar = this.aftRatio(frame.partialTick);
      float sr = this.scarRatio(frame.partialTick);
      float gAlpha = this.masterAlpha(frame.partialTick);
      if (gAlpha <= 0.004F) {
         return;
      }

      boolean allowOverworldClouds = (this.environmentKind == VacuumCollapseFx.EnvironmentKind.OVERWORLD_OPEN);
      boolean deepSpaceVoid = (this.environmentKind == VacuumCollapseFx.EnvironmentKind.END_VOID
         || this.environmentKind == VacuumCollapseFx.EnvironmentKind.NETHER_CAVERN);
      boolean cloudPassAllowed = allowOverworldClouds && StellarisPipeline.INSTANCE.cloudHoleAllowed(quality);

      // 1. L2 拂晓式天穹退场（0~5s 稳态冷星海 → 5~16s 从地平线向天顶缓缓退回原天色，无突兀硬切）
      float dawnReturn = smoothstep(0.16F, 0.56F, ar);
      float domeStrength = (1.0F - smoothstep(0.50F, 0.60F, ar)) * gAlpha;
      if (this.aftermathTicks > 0 && domeStrength > 0.004F) {
         float signedDawn = (dawnReturn > 0.001F) ? -dawnReturn : 0.0F;
         CelestialNebulaDomePass.FullDomeDesc dome = new CelestialNebulaDomePass.FullDomeDesc(
            this.groundCenter.add(0.0, 38.0, 0.0),
            Math.max(135.0F, this.zoneRadius * 3.2F),
            domeStrength,
            1.0F,
            0.12F * (1.0F - dawnReturn),
            this.seed01,
            1.0F - dawnReturn * 0.85F,
            1.0F - dawnReturn,
            signedDawn,
            12.0F,
            this.starSkyDirs,
            null,
            allowOverworldClouds && !cloudPassAllowed,
            deepSpaceVoid
         );
         out.submitFullDome(dome, frame.camera, this.isCancelling());
      }

      // 2. L4 持续 75s 高空漂移云洞伤疤（9 步 + 2×2 棋盘，随风漂移并由夜幕风暴眼无缝过渡为自然冷银积云，45~75s 缓慢愈合）
      float cAlpha = this.cloudScarAlpha(sr, gAlpha);
      if (cloudPassAllowed && cAlpha > 0.004F) {
         float healClose = smoothstep(0.58F, 1.0F, sr);
         float holeOpen = Mth.lerp(healClose * healClose, 1.0F, 0.08F);
         float targetHoleR = Math.max(52.0F, this.zoneRadius * 1.12F) * Mth.lerp(healClose, 1.0F, 0.24F);
         float wallOuterR = targetHoleR + Math.max(54.0F, this.zoneRadius * 1.25F);
         float scarDayBlend = (this.aftermathTicks > 0)
            ? smoothstep(0.18F, 0.58F, ar)
            : smoothstep(0.02F, 0.20F, sr);
         float wallIntensity = Mth.lerp(healClose, 0.78F, 0.22F) * (1.0F - scarDayBlend * 0.32F);
         float lightPower = (1.0F - smoothstep(0.0F, 0.55F, ar)) * 1.15F + 0.28F * (1.0F - healClose);
         Vec3 driftCenter = this.driftingCloudCenter(frame.partialTick);

         StellarisCloudHolePass.CloudHoleDesc hole = new StellarisCloudHolePass.CloudHoleDesc(
            driftCenter,
            targetHoleR,
            wallOuterR,
            this.cloudBaseRelY,
            26.0F,
            holeOpen,
            wallIntensity,
            cAlpha,
            driftCenter.add(0.0, 32.0, 0.0),
            COL_CYAN,
            lightPower,
            this.seed01,
            -scarDayBlend,
            14.0F,
            9
         );
         out.submitCloudHole(hole, frame.camera, this.isCancelling());
      }
   }

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      float ar = this.aftRatio(frame.partialTick);
      float gAlpha = this.masterAlpha(frame.partialTick);
      if (this.aftermathTicks <= 0 || gAlpha <= 0.004F || ar >= 1.0F || !StellarisShaders.vacuumDomainReady()) {
         return;
      }

      // 双时钟地表冷却：星图大地率先于 0~25% (0~7.5s) 丝滑消退，冷黑曜焦痕与 14+28 裂脉持续冷却至 92% (27.6s) 噪声溶解
      float starMapAlpha = this.initialStarMapAlpha * (1.0F - smoothstep(0.0F, 0.25F, ar));
      float scorchCool = Mth.clamp(Mth.lerp(smoothstep(0.0F, 0.88F, ar), this.initialCooling, 1.0F), 0.0F, 1.0F);
      // 痕迹沿陨坑的同一开口曲线收束，避免坑尚未闭合时地表痕迹先消失。
      float scorchAlpha = this.craterOpenScale(ar);
      float domainAlpha = Math.max(starMapAlpha, scorchAlpha) * gAlpha;
      if (domainAlpha <= 0.004F) {
         return;
      }

      Vector3f centerRel = frame.rel(this.groundCenter);
      Vector3f lightRel = frame.rel(this.groundCenter.add(0.0, 14.0, 0.0));
      float residualLight = (1.0F - smoothstep(0.0F, 0.55F, ar)) * 0.42F * gAlpha;
      float camModX = positiveMod64(frame.camera.x);
      float camModY = positiveMod64(frame.camera.y);
      float camModZ = positiveMod64(frame.camera.z);

      final float fZoneR = this.zoneRadius;
      final float fAlpha = domainAlpha;
      final float fBubbleR = this.zoneRadius * 1.15F;
      final float fPhase = StellarisPhaseState.bladePhase() * 0.35F;
      final float fStarMap = starMapAlpha;
      final float fSeed = this.seed01;
      final float fClock = this.age(frame.partialTick) * 0.05F;
      final float fCool = scorchCool;
      final float fCraterR = Math.max(1.5F, this.craterMouthR * this.craterOpenScale(ar));
      final float fScorchA = scorchAlpha;

      out.add(StellarisPass.scene(
         () -> StellarisShaders.vacuumDomain,
         shader -> {
            shader.safeGetUniform("VacCenterRad").set(centerRel.x, centerRel.y, centerRel.z, fZoneR);
            shader.safeGetUniform("VacMeta").set(fAlpha, 0.0F, fBubbleR, fPhase);
            shader.safeGetUniform("VacTimeline").set(0.0F, fStarMap, 0.0F, fSeed);
            shader.safeGetUniform("VacLight").set(lightRel.x, lightRel.y, lightRel.z, residualLight);
            shader.safeGetUniform("VacCamFrac").set(camModX, camModY, camModZ, fClock);
            shader.safeGetUniform("AftermathMeta").set(1.0F, fCool, fCraterR, fScorchA);
            shader.safeGetUniform("RedrawMeta").set(0.0F, 12.0F, 0.0F, 0.0F);
         },
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "StarAnchorPos", this.zeroAnchors);
            StellarisPipeline.uploadVec4Array(programId, "StarAnchorData", this.zeroAnchors);
         }
      ));
   }

   @Override
   public boolean hasCustomGeometry() {
      return StellarisShaders.craterAbyssReady();
   }

   private float craterOpenScale(float ar) {
      if (ar < 0.60F) {
         return 1.0F;
      }
      if (ar < 0.86F) {
         float t = smoothstep(0.60F, 0.86F, ar);
         return Mth.lerp(t, 1.0F, 0.72F);
      }
      float t = smoothstep(0.86F, 1.0F, ar);
      return Mth.lerp(t * t, 0.72F, 0.0F);
   }

   @Nullable
   private StellarisCraterAbyssRenderer.CraterDesc buildMonumentCrater(float partialTick) {
      float ar = this.aftRatio(partialTick);
      float gAlpha = this.masterAlpha(partialTick);
      if (this.aftermathTicks <= 0 || gAlpha <= 0.004F || ar >= 1.01F || !StellarisShaders.craterAbyssReady()) {
         return null;
      }

      // L3 三阶段陨坑纪念碑：0~60% (0~18s) 满口深渊星海 → 60~86% (18~26s) 优雅缓收 → 86~100% (26~30s) 维度缝合闭合
      float openScale = this.craterOpenScale(ar);
      if (openScale <= 0.004F) {
         return null;
      }

      float cooling = Mth.clamp(Mth.lerp(smoothstep(0.0F, 0.90F, ar), this.initialCooling, 1.0F), 0.0F, 1.0F);
      // 26~30s 缝合仪式亮起冰青×星白×星金维度缝合环
      float suture = smoothstep(0.83F, 0.93F, ar) * (1.0F - smoothstep(0.985F, 1.01F, ar)) * 1.45F;

      return new StellarisCraterAbyssRenderer.CraterDesc(
         this.groundCenter,
         this.craterMouthR * 1.75F,
         this.craterMouthR,
         28.0F,
         4.8F,
         10.0F,
         openScale,
         cooling,
         gAlpha,
         this.seed01,
         suture,
         0.0F,
         this.groundCenter.y - 2.0,
         this.groundCenter.y - 1.0,
         true,
         true
      );
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      StellarisCraterAbyssRenderer.CraterDesc crater = this.buildMonumentCrater(frame.partialTick);
      return crater != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, crater, true);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      StellarisCraterAbyssRenderer.CraterDesc crater = this.buildMonumentCrater(frame.partialTick);
      return crater != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, crater, false);
   }

   @Override
   public void renderGeometry(FxGeometry geo, FxFrame frame) {
      float ar = this.aftRatio(frame.partialTick);
      float gAlpha = this.masterAlpha(frame.partialTick);
      if (this.aftermathTicks <= 0 || gAlpha <= 0.004F) {
         return;
      }
      float ageTicks = this.age(frame.partialTick);

      // 1. L1 0~3.5s 无缝承接 A6 100m 旋涡星系盘的幽蓝渐散残雾（杜绝 168t 交接跳变）
      float discRemnant = (1.0F - smoothstep(0.0F, 0.12F, ar)) * gAlpha;
      if (discRemnant > 0.006F) {
         float discR = Math.max(44.0F, this.zoneRadius * 1.48F) * (1.0F + ar * 0.25F);
         Vector3f cRel = frame.rel(this.groundCenter.add(0.0, 4.2, 0.0));
         geo.begin(FxGeometry.Style.DISK, 1.15F * discRemnant, 1.5F, 0.14F, 0.35F, this.seed01, -0.85F);
         geo.quad(cRel, new Vector3f(discR, 0.0F, 0.0F), new Vector3f(0.0F, 0.0F, discR), 0.12F, 0.62F, 1.00F, discRemnant * 0.48F);
         geo.end();
      }

      // 2. L3 30.0s 陨坑闭合终瞬：单枚锐利 8 芒韦布衍射星光绽放并优雅熄灭（持续 16t = 0.8s）
      // （已按实机验收移除硬边分段圆柱烟柱，仅保留轻盈上升电离气丝与双向星尘，把天空留给星海与旋涡星系）
      if (this.sealGlintStartAge >= 0.0F) {
         float dt = ageTicks - this.sealGlintStartAge;
         if (dt >= 0.0F && dt <= 18.0F) {
            float inG = smoothstep(0.0F, 2.2F, dt);
            float outG = 1.0F - smoothstep(4.5F, 18.0F, dt);
            float glintA = inG * outG * outG * gAlpha;
            if (glintA > 0.005F) {
               Vector3f sealPos = frame.rel(this.groundCenter.add(0.0, 1.1, 0.0));
               float size = Mth.lerp(smoothstep(0.0F, 12.0F, dt), 3.6F, 11.5F) * this.visualScale;
               geo.begin(FxGeometry.Style.GLOW, 3.6F * glintA, 0.4F, 4.5F, 2.2F, 0.55F, 1.65F);
               geo.billboard(sealPos, size, dt * 0.035F, 0.72F, 0.96F, 1.00F, glintA);
               geo.end();
            }
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      float ar = this.aftRatio(frame.partialTick);
      float gAlpha = this.masterAlpha(frame.partialTick);
      if (this.aftermathTicks <= 0 || gAlpha <= 0.01F || ar >= 0.56F) {
         return;
      }
      if (this.enclosedSpace && this.ceilingClearance < 14.0F) {
         return;
      }
      // 2 道缠绕电离烟柱缓缓升腾并顺风弯折的极细冷青星流丝
      float env = (1.0F - smoothstep(0.24F, 0.55F, ar)) * gAlpha * 0.58F;
      float maxH = this.enclosedSpace
         ? Math.min(44.0F, this.ceilingClearance - 3.0F)
         : Mth.clamp(this.zoneRadius * 1.45F, 62.0F, 102.0F);
      float shear = 0.18F + 0.28F * smoothstep(0.0F, 0.55F, ar);
      float tSec = this.age(frame.partialTick) * 0.05F;
      for (int k = 0; k < 2; k++) {
         double ang = tSec * 0.45 + k * Math.PI + this.seed01 * 6.283;
         Vec3 start = this.groundCenter.add(Math.cos(ang) * (this.craterMouthR * 0.32), 1.0, Math.sin(ang) * (this.craterMouthR * 0.32));
         Vec3 end = this.groundCenter.add(this.windDirXZ.x * (maxH * shear), maxH, this.windDirXZ.z * (maxH * shear));
         Vec3 ctrl = new Vec3(-Math.sin(ang) * 7.5, maxH * 0.18, Math.cos(ang) * 7.5);
         ribbons.addCurvedRibbon(
            frame, start, end, ctrl, 10, 0.11F,
            k == 0 ? COL_CYAN : COL_SAPPHIRE,
            1.65F, env, StellarisRibbons.Style.CELESTIAL_SIPHON,
            (this.seed01 + k * 0.47F) % 1.0F
         );
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      if (this.isCancelling() || this.aftermathTicks <= 0) {
         return;
      }
      float ar = this.aftRatio(0.0F);
      float gAlpha = this.masterAlpha(0.0F);
      if (gAlpha <= 0.05F || ar >= 0.84F) {
         return;
      }

      float rate = SkyRenderBudget.current().particleRateScale();
      float fade = 1.0F - smoothstep(0.55F, 0.84F, ar);

      // 1. 高空缓落「星尘落灰」（y = +30..+102m 如蓝白星雪缓缓飘落，低配自动隔 tick 控量 <= 240 同屏）
      if ((!this.enclosedSpace || this.ceilingClearance >= 22.0F) && (this.age % 2 == 0)) {
         int fallCount = Math.max(1, Math.round(4 * fade * rate));
         double fallMaxH = this.enclosedSpace ? (this.ceilingClearance - 3.0) : 98.0;
         double fallMinH = this.enclosedSpace ? Math.max(8.0, fallMaxH * 0.45) : 32.0;
         for (int i = 0; i < fallCount; i++) {
            double ang = hash01(this.seed + this.age * 37L, i * 13) * Math.PI * 2.0;
            double rad = Math.sqrt(hash01(this.seed + this.age * 53L, i * 17 + 1)) * this.zoneRadius * 0.92;
            double py = this.groundCenter.y + Mth.lerp(hash01(this.seed + this.age * 71L, i * 23), (float)fallMinH, (float)fallMaxH);
            int rgb = (i % 4 == 0) ? COL_WHITE : ((i % 3 == 0) ? COL_CYAN : COL_SAPPHIRE);
            particles.spawn(
               this.groundCenter.x + Math.cos(ang) * rad, py, this.groundCenter.z + Math.sin(ang) * rad,
               (float)(this.windDirXZ.x * 0.045), -0.058F - hash01(this.seed + this.age, i) * 0.032F, (float)(this.windDirXZ.z * 0.045),
               this.groundCenter.x, this.groundCenter.y, this.groundCenter.z,
               0.0F, 1.0F, 0.0F, -0.15F,
               0.072F + (i % 3) * 0.028F, 0.25F,
               rgb, 2.25F * fade * gAlpha, 68 + (i % 30),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (i % 2 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.HEX_BOKEH
            );
         }
      }

      // 2. 地表焦痕与陨坑缓缓升腾的失重冷却光尘（与高空落灰构成宏伟双向垂直流）
      if ((this.age % 2) == 1) {
         int riseCount = Math.max(1, Math.round(3 * fade * rate));
         for (int i = 0; i < riseCount; i++) {
            double ang = hash01(this.seed + this.age * 29L, i * 19 + 5) * Math.PI * 2.0;
            double rad = hash01(this.seed + this.age * 61L, i * 29 + 3) * (this.craterMouthR * 2.4);
            double py = this.groundCenter.y + 0.35 + hash01(this.seed + this.age * 43L, i * 7) * 2.8;
            int rgb = (i % 5 == 0) ? COL_GOLD : ((i % 2 == 0) ? COL_CYAN : COL_INDIGO);
            particles.spawn(
               this.groundCenter.x + Math.cos(ang) * rad, py, this.groundCenter.z + Math.sin(ang) * rad,
               (float)(this.windDirXZ.x * 0.025), 0.055F + hash01(this.seed + this.age * 11L, i) * 0.048F, (float)(this.windDirXZ.z * 0.025),
               this.groundCenter.x, this.groundCenter.y + 28.0, this.groundCenter.z,
               0.0F, 1.0F, 0.0F, 0.16F,
               0.062F + (i % 2) * 0.024F, 0.22F,
               rgb, 2.05F * fade * gAlpha, 58 + (i % 28),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (i % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
            );
         }
      }
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      float ar = this.aftRatio(frame.partialTick);
      float gAlpha = this.masterAlpha(frame.partialTick);
      if (this.aftermathTicks <= 0 || gAlpha <= 0.005F || ar >= 0.62F) {
         return;
      }
      double dist = frame.camera.distanceTo(this.groundCenter);
      float prox = 1.0F - smoothstep(Math.max(40.0F, this.zoneRadius * 1.1F), Math.max(120.0F, this.zoneRadius * 2.6F), (float)dist);
      if (prox <= 0.01F) {
         return;
      }
      // L1~L2 极轻柔的冷蓝余辉暗角与天顶微弱体积光，随拂晓式天空退回完全归零
      float fade = (1.0F - smoothstep(0.10F, 0.56F, ar)) * gAlpha * prox;
      if (fade > 0.01F) {
         optics.addWorldDimming(0.10F * fade);
         optics.addVignette(0x03081A, 0.14F * fade);
      }
   }

   private static float positiveMod64(double value) {
      double m = value - Math.floor(value / 64.0) * 64.0;
      return (float)m;
   }

   private static float smoothstep(float e0, float e1, float x) {
      if (e1 <= e0) {
         return x >= e1 ? 1.0F : 0.0F;
      }
      float t = Mth.clamp((x - e0) / (e1 - e0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private static float hash01(long seed, int salt) {
      long z = seed + 0x9E3779B97F4A7C15L * (salt + 1L);
      z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
      z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
      z = z ^ (z >>> 31);
      return (float)(((z >>> 11) & 0x1FFFFFFFFFFFFFL) / (double)(1L << 53));
   }
}
