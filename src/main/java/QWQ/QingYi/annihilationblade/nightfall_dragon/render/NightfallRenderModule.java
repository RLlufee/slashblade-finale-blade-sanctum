package QWQ.QingYi.annihilationblade.nightfall_dragon.render;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallAtmosphereEmitter;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallCraterParallaxPass;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonHeadMesh;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonVfxOverlay;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallEngineSandboxFx;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallFractureBlocks;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallImpactWaves;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallTboShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallWingStormVfx;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.RenderModule;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.ui.TooltipPinCoordinator;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 永夜引擎（Nightfall Engine）主模块入口。
 * <p>
 * 作为魔龙夜陨的专属渲染模块挂载至通用渲染底座 {@code render_engine}，
 * 统一协调 D1 活体骨架/龙翼、D3 翻块与视差熔岩坑底以及后续刀体、Tooltip、奇观、SE/SA 与永夜龙渊生命周期。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallRenderModule implements RenderModule {
   public static final String MODULE_ID = "nightfall_dragon";
   public static final String HAND_RENDERER_KEY = "nightfall";
   public static final String DIRECTOR_ID = "nightfall";
   public static final String TOOLTIP_PIN_OWNER_ID = "nightfall_tooltip";

   public static final NightfallRenderModule INSTANCE = new NightfallRenderModule();

   private volatile boolean registered;
   private volatile long lastAscensionGameTime = -1L;
   private volatile String lastAscensionSummary = "none";

   private NightfallRenderModule() {
   }

   public static void register() {
      EngineManager.registerModule(INSTANCE);
   }

   @Override
   public String moduleId() {
      return MODULE_ID;
   }

   @Override
   public void onRegister() {
      this.registered = true;
      NightfallConfigSnapshot.refresh();
      Annihilationblade.LOGGER.info("[Nightfall Engine] Module registered into render_engine.");
   }

   @Override
   public void onClientTick(ClientLevel level, boolean paused) {
      if (paused) {
         return;
      }
      NightfallConfigSnapshot.refresh();
      NightfallFractureBlocks.INSTANCE.tick();
      NightfallCraterParallaxPass.INSTANCE.tick();
      NightfallImpactWaves.INSTANCE.tick();
      NightfallAtmosphereEmitter.INSTANCE.tick();
      NightfallDragonVfxOverlay.INSTANCE.tick();
      NightfallWingStormVfx.INSTANCE.tick();
      NightfallEngineSandboxFx.ensureMountedIfActive();
   }

   @Override
   public void onLoggingOut() {
      this.lastAscensionGameTime = -1L;
      this.lastAscensionSummary = "none";
      NightfallEngineSandboxFx.HOST.clearAll();
      TooltipPinCoordinator.INSTANCE.notifyReleased(TOOLTIP_PIN_OWNER_ID);
   }

   @Override
   public void onResetDiagnostics() {
      this.lastAscensionGameTime = -1L;
      this.lastAscensionSummary = "none";
      NightfallEngineSandboxFx.HOST.clearAll();
   }

   @Override
   public void onShadersReloaded() {
      NightfallConfigSnapshot.refresh();
   }

   void onNightfallShadersReloaded() {
      NightfallConfigSnapshot.refresh();
   }

   @Override
   public boolean hasWorkToRender(Vec3 cameraPos) {
      return NightfallEngineSandboxFx.hasAnyActiveWork();
   }

   @Override
   public float onBeginRenderFrame(FxFrame frame, int frameSeq, OpticsState optics) {
      return 0.0F;
   }

   @Override
   public float activeBladePhase() {
      return 0.0F;
   }

   @Override
   public boolean needsDeferredIrisHand(LocalPlayer player) {
      return false;
   }

   /** 接收服务端广播的 Z 键形态切换演出包，供 Step N1d 接入实景龙蜕与 16 格日蚀/伏草演出。 */
   public void onAscensionPacket(int casterId, String fromForm, String toForm, boolean fastPace, double x, double y, double z) {
      this.lastAscensionGameTime = System.currentTimeMillis();
      this.lastAscensionSummary = fromForm + "->" + toForm + (fastPace ? "(fast)" : "(full)") + "@id=" + casterId;
   }

   /** 返回当前永夜引擎状态摘要（供 {@code /nightfall debug status} 输出）。 */
   public String statusSummary(@javax.annotation.Nullable LocalPlayer player) {
      String heldForm = "none";
      if (player != null && NightfallDragonItemSupport.isHoldingNightfallDragon(player)) {
         ItemStack held = NightfallDragonItemSupport.heldNightfallDragon(player);
         heldForm = NightfallDragonDefinitions.getForm(held);
      }
      return "registered=" + this.registered
         + ", shadersInit=" + NightfallShaders.isInitialized()
         + ", loadedShaders=" + NightfallShaders.loadedShaderCount()
         + "(fail=" + NightfallShaders.failureCount() + ")"
         + ", tbo=" + NightfallTboShaders.INSTANCE.diagnostic()
         + ", blocks=" + NightfallFractureBlocks.INSTANCE.activeCount() + "/" + NightfallFractureBlocks.INSTANCE.currentCapacityLimit()
         + ", craters=" + NightfallCraterParallaxPass.INSTANCE.activeCount()
         + ", waves=" + NightfallImpactWaves.INSTANCE.activeWaveCount()
         + ", smoke=" + NightfallAtmosphereEmitter.INSTANCE.activeDarkSmokeCount()
         + ", rings=" + NightfallDragonVfxOverlay.INSTANCE.activeRingCount()
         + ", bolts=" + NightfallDragonVfxOverlay.INSTANCE.activeBoltCount()
         + ", wingStorm=" + NightfallWingStormVfx.INSTANCE.activeGustCount()
         + "/" + NightfallWingStormVfx.INSTANCE.activeRiftCount()
         + "/" + NightfallWingStormVfx.INSTANCE.activeShardCount()
         + ", heatWarp=" + NightfallShaders.heatWarpReady()
         + ", headV4=" + NightfallDragonHeadMesh.INSTANCE.statusText()
         + ", sandbox=" + NightfallEngineSandboxFx.HOST.sandboxSummary()
         + ", heldForm=" + heldForm
         + ", lastAscension=" + this.lastAscensionSummary;
   }
}
