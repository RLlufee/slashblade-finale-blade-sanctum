package QWQ.QingYi.annihilationblade.annihilation_blade.render;

import QWQ.QingYi.annihilationblade.annihilation_blade.client.TerminusTooltipEvents;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusBlueprintInspector;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusPoemDirector;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusResonanceVfxRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusShardField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusStickyTooltipController;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipBladeRenderer;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.RenderModule;
import QWQ.QingYi.annihilationblade.render_engine.capture.CinemaTextures;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃（Annihilation Blade 3.0）向通用渲染引擎 {@code render_engine} 注册的主业务模块入口（Step T0.4）。
 * <p>
 * 负责统一协调：
 * <ul>
 *   <li>帧级配置快照 {@link TerminusConfigSnapshot} 刷新；</li>
 *   <li>专属着色器 {@link TerminusShaders} 热重载与 GPU 资源回收；</li>
 *   <li>旧版 7 个超千行 {@code *Fx.java} 巨石类向新管线的逐技能平滑迁移开关（T0.7）；</li>
 *   <li>后续 Step T1 ~ Step T5.5 接入的 Tooltip 2.0、刀体美学与破碎镜界常驻奇观、6 SE 破界重铸、
 *       SA 五幕电影过场及「镜面蓝图夹层」隐藏奇观的生命周期托管。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusRenderModule implements RenderModule {
   public static final String MODULE_ID = "annihilation_blade";
   public static final String HAND_RENDERER_KEY = "terminus";
   public static final String DIRECTOR_ID = "terminus";

   public static final TerminusRenderModule INSTANCE = new TerminusRenderModule();

   /**
    * 逐技能新管线就绪标志（T0.7 渐进退役开关）：
    * 在对应阶段完成高规格重铸与真机审片前保持 {@code false}，确保旧版 7 个巨石类 100% 稳定运行零回归；
    * 每完成一个技能的重铸验收后打开对应开关并彻底删除对应旧巨石类。
    */
   public static final boolean USE_NEW_DANKONG = false;
   public static final boolean USE_NEW_WORLD_RIFT = false;
   public static final boolean USE_NEW_CAUSALITY_COLLAPSE = false;
   public static final boolean USE_NEW_ECHO = false;
   public static final boolean USE_NEW_PHANTOM_JUDGEMENT = false;
   public static final boolean USE_NEW_VOID_DOMINION = false;
   public static final boolean USE_NEW_SPATIAL_FRACTURE = false;

   private float bladePhase;

   private TerminusRenderModule() {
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
      TerminusConfigSnapshot.refresh();
      // 后台静默预解码银河全景图与 MHD 磁流体细节图，确保首次悬停湮灭之刃即刻呈现电影级黑洞零卡顿
      CinemaTextures.INSTANCE.startBackgroundPreload();
      // Step T2 ~ T5 将在此向 EngineClientDispatcher / EngineHookRegistry / HandPostPass / EngineCutsceneBridge 注册湮灭之刃专属处理器。
   }

   @Override
   public void onClientTick(ClientLevel level, boolean paused) {
      TerminusConfigSnapshot.refresh();
      if (level == null) {
         this.bladePhase = 0.0F;
      }
   }

   @Override
   public void onLoggingOut() {
      this.bladePhase = 0.0F;
      TerminusStickyTooltipController.INSTANCE.reset();
      TerminusLiquidGlassPass.INSTANCE.setDebugPreviewMode(TerminusLiquidGlassPass.DebugPreviewMode.OFF);
      TerminusShardField.INSTANCE.setDebugPoemLineOverride(-1);
      TerminusPoemDirector.INSTANCE.setDebugOverride(-1.0F, false);
      TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
      TerminusTooltipEvents.clearDebugPreviewState();
   }

   @Override
   public void onResetDiagnostics() {
      this.bladePhase = 0.0F;
      TerminusStickyTooltipController.INSTANCE.reset();
   }

   @Override
   public void onShadersReloaded() {
      this.onTerminusShadersReloaded();
   }

   /** 响应 {@link TerminusShaders} 自身着色器重载回调。 */
   public void onTerminusShadersReloaded() {
      TerminusLiquidGlassPass.INSTANCE.clearDegraded();
      TerminusTooltipBladeRenderer.invalidate();
      TerminusStickyTooltipController.INSTANCE.reset();
   }

   @Override
   public void onDestroyGpuResources() {
      TerminusTooltipBladeRenderer.release();
      TerminusResonanceVfxRenderer.INSTANCE.release();
      TerminusLiquidGlassPass.INSTANCE.release();
   }

   @Override
   public boolean hasWorkToRender(Vec3 cameraPos) {
      return false;
   }

   @Override
   public float onBeginRenderFrame(FxFrame frame, int frameSeq, OpticsState optics) {
      return 0.0F;
   }

   @Override
   public float activeBladePhase() {
      return this.bladePhase;
   }

   public void setBladePhase(float phase) {
      this.bladePhase = Math.max(0.0F, Math.min(1.0F, phase));
   }

   public String statusSummary() {
      TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
      return "Terminus[T0-Ready, " + TerminusShaders.statusSummary()
         + ", saMode=" + cfg.saCinematicMode().name()
         + ", tooltip=" + cfg.tooltipStyle().name() + "]";
   }
}
