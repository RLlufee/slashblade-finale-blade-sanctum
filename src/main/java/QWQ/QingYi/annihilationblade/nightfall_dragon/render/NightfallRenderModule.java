package QWQ.QingYi.annihilationblade.nightfall_dragon.render;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.nightfall_dragon.client.NightfallTooltipEvents;
import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeAnchors;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeRenderQueue;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeRenderTypes;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeRenderer;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeStateTracker;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeTextures;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeWorldVfx;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallDurabilityFrameRenderer;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallHandRimPass;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.gui.NightfallGuiHaloRenderer;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.gui.NightfallGuiItemFboPass;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence.NightfallPresenceController;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip.NightfallTooltipState;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip.NightfallTooltipTextures;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallAtmosphereEmitter;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallCraterParallaxPass;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonHeadMesh;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonVfxOverlay;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallEngineSandboxFx;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallFractureBlocks;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallImpactWaves;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallTboShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallWingStormVfx;
import QWQ.QingYi.annihilationblade.render_engine.EngineHookRegistry;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.HandPostPass;
import QWQ.QingYi.annihilationblade.render_engine.RenderModule;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
import QWQ.QingYi.annihilationblade.render_engine.ui.TooltipPinCoordinator;
import QWQ.QingYi.annihilationblade.render_engine.ui.sdf.AsyncSdfFontEngine;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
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

   private final RenderModule.HandHdrCapability handHdrCapability = new RenderModule.HandHdrCapability() {
      @Override
      public boolean hasPendingHandHdr() {
         return NightfallBladeRenderQueue.hasPending();
      }

      @Override
      public boolean hasPendingDeferredBody() {
         return NightfallBladeRenderQueue.hasPendingDeferredBody();
      }

      @Override
      public boolean flushDeferredBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
         return NightfallBladeRenderQueue.flushDeferredBody(frame, ctx);
      }

      @Override
      public boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
         return NightfallBladeRenderQueue.flushIntoHdrGeo(frame, ctx);
      }
   };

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
      NightfallBladeTextures.INSTANCE.startBackgroundPreload();
      NightfallTooltipTextures.INSTANCE.startBackgroundPreload();
      AsyncSdfFontEngine.terminusDuskKai().startBackgroundPrewarm();
      TooltipPinCoordinator.INSTANCE.registerOwner(new TooltipPinCoordinator.PinOwner() {
         @Override
         public String ownerId() {
            return TOOLTIP_PIN_OWNER_ID;
         }

         @Override
         public boolean isPinned() {
            return NightfallTooltipState.INSTANCE.isPinned();
         }

         @Override
         public void releasePin(boolean immediate) {
            NightfallTooltipState.INSTANCE.unpin();
         }
      });
      HandPostPass.INSTANCE.registerEntryRenderer(HAND_RENDERER_KEY, new HandPostPass.HandEntryRenderer() {
         @Override
         public boolean allowDepthSlice() {
            return NightfallBladeRenderTypes.allowFirstPersonDepthSlice();
         }

         @Override
         public boolean isShaderReady() {
            return NightfallShaders.bladeReady();
         }

         @Nullable
         @Override
         public ShaderInstance resolveBladeHdrShader() {
            return NightfallShaders.bladeHdr;
         }

         @Override
         public boolean resolveStreakTint(float[] outRgb) {
            if (outRgb == null || outRgb.length < 3) {
               return false;
            }
            float f = NightfallBladeRenderQueue.lastFirstPersonForm();
            float t12 = Mth.clamp((f - 0.14F) / 0.32F, 0.0F, 1.0F);
            float t23 = Mth.clamp((f - 0.54F) / 0.32F, 0.0F, 1.0F);
            // 一态深渊紫 -> 二态熔金 -> 三态深紫古金
            float r = Mth.lerp(t23, Mth.lerp(t12, 0.66F, 1.00F), 0.78F);
            float g = Mth.lerp(t23, Mth.lerp(t12, 0.18F, 0.68F), 0.34F);
            float b = Mth.lerp(t23, Mth.lerp(t12, 1.00F, 0.14F), 0.96F);
            outRgb[0] = r;
            outRgb[1] = g;
            outRgb[2] = b;
            return true;
         }

         @Override
         public boolean drawHandEntry(
            HandPostPass.HandEntry entry,
            ShaderInstance bladeHdr,
            int handDepthTex,
            int blackbodyTex,
            int blueNoiseTex,
            int noise3dTex
         ) {
            return NightfallBladeRenderQueue.drawHandEntry(entry, bladeHdr, handDepthTex, noise3dTex);
         }

         @Override
         public void onHandEmitComplete(FxTarget handEmit, int handDepthTex, int noise3dTex, int width, int height) {
            if (NightfallBladeRenderQueue.hasLastHandBladePose() && NightfallShaders.bladeWorldVfxReady()) {
               NightfallBladeWorldVfx.renderAroundBlade(
                  NightfallBladeRenderQueue.lastHandBladeModelView(),
                  NightfallBladeRenderQueue.lastHandBladeProjection(),
                  handDepthTex,
                  NightfallBladeRenderQueue.lastFirstPersonForm(),
                  NightfallBladeRenderQueue.lastFirstPersonMomentum(),
                  NightfallBladeRenderQueue.lastFirstPersonPulse(),
                  1,
                  NightfallBladeRenderTypes.allowFirstPersonDepthSlice()
               );
            }
            NightfallHandRimPass.INSTANCE.apply(handEmit, noise3dTex, width, height);
         }
      });

      // 注册快捷栏/背包不规则古龙棘冠圣物光环双层钩子（供非 FBO 回退路径使用）
      EngineHookRegistry.registerGuiItemHalo(new EngineHookRegistry.GuiItemHaloHook() {
         @Override
         public String hookId() {
            return HAND_RENDERER_KEY;
         }

         @Override
         public boolean matches(ItemStack stack) {
            return NightfallDragonItemSupport.isNightfallDragon(stack);
         }

         @Override
         public void renderUnderlay(GuiGraphics graphics, ItemStack stack, int x, int y, int guiOffset) {
            NightfallGuiHaloRenderer.renderUnderlay(graphics, stack, x, y, guiOffset);
         }

         @Override
         public void renderOverlay(GuiGraphics graphics, ItemStack stack, int x, int y, int guiOffset) {
            NightfallGuiHaloRenderer.renderOverlay(graphics, stack, x, y, guiOffset);
         }
      });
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
      NightfallPresenceController.INSTANCE.tick(level);
      NightfallEngineSandboxFx.ensureMountedIfActive();
   }

   @Override
   public void onLoggingOut() {
      this.lastAscensionGameTime = -1L;
      this.lastAscensionSummary = "none";
      NightfallEngineSandboxFx.HOST.clearAll();
      NightfallPresenceController.INSTANCE.clear();
      NightfallBladeStateTracker.INSTANCE.clear();
      NightfallBladeRenderer.clearRuntimeTrackers();
      NightfallBladeRenderQueue.beginWorldFrame();
      NightfallBladeRenderQueue.resetHandExtras();
      NightfallTooltipEvents.setDebugPreviewMode(NightfallTooltipEvents.DebugPreviewMode.OFF);
      NightfallTooltipState.INSTANCE.resetAll();
      TooltipPinCoordinator.INSTANCE.notifyReleased(TOOLTIP_PIN_OWNER_ID);
   }

   @Override
   public void onResetDiagnostics() {
      this.lastAscensionGameTime = -1L;
      this.lastAscensionSummary = "none";
      NightfallEngineSandboxFx.HOST.clearAll();
      NightfallPresenceController.INSTANCE.clearDebugOverrides();
      NightfallBladeStateTracker.INSTANCE.clear();
      NightfallBladeRenderer.clearRuntimeTrackers();
      NightfallTooltipEvents.setDebugPreviewMode(NightfallTooltipEvents.DebugPreviewMode.OFF);
      NightfallTooltipState.INSTANCE.resetAll();
   }

   @Override
   public void onDestroyGpuResources() {
      NightfallBladeAnchors.INSTANCE.clearVboCache();
      NightfallBladeTextures.INSTANCE.destroyGpu();
      NightfallBladeRenderTypes.clearCaches();
      NightfallDurabilityFrameRenderer.clearCache();
      NightfallGuiHaloRenderer.destroyGpu();
      NightfallGuiItemFboPass.INSTANCE.destroyGpu();
      NightfallHandRimPass.INSTANCE.destroyGpu();
      NightfallBladeWorldVfx.destroyGpu();
      NightfallPresenceController.INSTANCE.destroyGpu();
      NightfallTooltipTextures.INSTANCE.destroyGpu();
      AsyncSdfFontEngine.terminusDuskKai().destroyGpu();
   }

   @Override
   public void onBeginWorldFrame() {
      NightfallBladeRenderQueue.beginWorldFrame();
      NightfallBladeRenderQueue.resetHandExtras();
      NightfallBladeRenderer.beginWorldFrame();
   }

   @Override
   public void onShadersReloaded() {
      NightfallConfigSnapshot.refresh();
      NightfallGuiItemFboPass.INSTANCE.onShadersReloaded();
      NightfallDurabilityFrameRenderer.clearCache();
   }

   void onNightfallShadersReloaded() {
      NightfallConfigSnapshot.refresh();
      NightfallGuiItemFboPass.INSTANCE.onShadersReloaded();
      NightfallDurabilityFrameRenderer.clearCache();
      NightfallTooltipTextures.INSTANCE.destroyGpu();
      NightfallTooltipTextures.INSTANCE.startBackgroundPreload();
      AsyncSdfFontEngine.terminusDuskKai().destroyGpu();
      AsyncSdfFontEngine.terminusDuskKai().startBackgroundPrewarm();
   }

   @Override
   public boolean hasWorkToRender(Vec3 cameraPos) {
      return NightfallEngineSandboxFx.hasAnyActiveWork() || NightfallBladeRenderQueue.hasPending();
   }

   @Override
   public float onBeginRenderFrame(FxFrame frame, int frameSeq, OpticsState optics) {
      NightfallBladeRenderQueue.resetHandExtras();
      NightfallDragonVfxOverlay.INSTANCE.beginFrameSubmissions(frameSeq);
      NightfallPresenceController.INSTANCE.updateRenderFrame(frame, frameSeq);
      return 0.0F;
   }

   @Override
   public float activeBladePhase() {
      return NightfallBladeRenderQueue.lastFirstPersonForm();
   }

   @Override
   public boolean needsDeferredIrisHand(LocalPlayer player) {
      if (player == null || !EngineConfigSnapshot.current().rendererEnabled() || !NightfallShaders.bladeReady()) {
         return false;
      }
      return NightfallDragonItemSupport.isHoldingNightfallDragon(player);
   }

   @Override
   public RenderModule.HandHdrCapability handHdrCapability() {
      return this.handHdrCapability;
   }

   /** 接收服务端广播的 Z 键形态切换演出包，驱动刀体崩链与多米诺逆鳞变形并为后续形态切换场景演出预留入口。 */
   public void onAscensionPacket(int casterId, String fromForm, String toForm, boolean fastPace, double x, double y, double z) {
      this.lastAscensionGameTime = System.currentTimeMillis();
      this.lastAscensionSummary = fromForm + "->" + toForm + (fastPace ? "(fast)" : "(full)") + "@id=" + casterId;
      NightfallBladeStateTracker.INSTANCE.onAscensionPacket(casterId, fromForm, toForm, fastPace);
      NightfallPresenceController.INSTANCE.onAscensionPacket(casterId, fromForm, toForm, fastPace, x, y, z);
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
         + ", bladePbr=" + (NightfallShaders.bladeReady() ? "OK" : "WAIT")
         + "(" + NightfallBladeTextures.INSTANCE.statusText()
         + ",vbos=" + NightfallBladeAnchors.INSTANCE.cachedVboCount()
         + ",guiHalo=" + (NightfallShaders.guiHaloReady() ? "OK" : "WAIT")
         + ",guiFbo=" + (NightfallShaders.guiItemFxReady() ? "OK" : "WAIT")
         + ",durFrame=" + (NightfallShaders.durabilityFrameReady() ? "OK" : "WAIT")
         + ",handRim=" + (NightfallShaders.handRimSdfReady() ? "OK" : "WAIT")
         + ",worldVfx=" + (NightfallShaders.bladeWorldVfxReady() ? "OK" : "WAIT") + ")"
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
         + ", presence=(shd=" + (NightfallShaders.presenceReady() ? "OK" : "WAIT")
         + "," + NightfallPresenceController.INSTANCE.diagnosticSummary(player) + ")"
         + ", tooltip=(core=" + (NightfallShaders.tooltipSteleReady() && NightfallShaders.tooltipDragonHeadReady() ? "OK" : "WAIT")
         + ",wing=" + (NightfallShaders.tooltipWingReady() ? "OK" : "WAIT")
         + ",frameFx=" + (NightfallShaders.tooltipFrameFxReady() ? "OK" : "WAIT")
         + ",halo=" + (NightfallShaders.tooltipHaloReady() ? "OK" : "WAIT")
         + ",dragon=" + (NightfallShaders.tooltipDragonReady() ? "OK" : "WAIT")
         + ",sdf=" + (NightfallShaders.sdfTextReady() ? "OK" : "WAIT")
         + ",tex=" + NightfallTooltipTextures.INSTANCE.statusText() + ")"
         + ", sdfFont=(" + AsyncSdfFontEngine.terminusDuskKai().diagnosticSummary() + ")"
         + ", heldForm=" + heldForm
         + ", lastAscension=" + this.lastAscensionSummary;
   }
}
