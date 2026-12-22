package qwq.qingyi.annihilationblade.client;

import fuzs.forgeconfigapiport.fabric.api.v5.ConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.v5.client.ConfigScreenFactoryRegistry;
import mods.flammpfeil.slashblade.client.ClientHandler;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleReloadListener;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.client.annihilation_blade.ClientBladeVision;
import qwq.qingyi.annihilationblade.client.annihilation_blade.DankongBlinkKeyHandler;
import qwq.qingyi.annihilationblade.client.annihilation_blade.TerminusTooltipEvents;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusRenderModule;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusBladeRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.debug.TerminusDebugCommand;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusCutsceneHudHandler;
import qwq.qingyi.annihilationblade.client.blood_prison.BloodPrisonClientEffects;
import qwq.qingyi.annihilationblade.client.blood_prison.BloodPrisonOverlay;
import qwq.qingyi.annihilationblade.client.blood_prison.fx.BloodBurstFx;
import qwq.qingyi.annihilationblade.client.blood_prison.fx.BloodDashFx;
import qwq.qingyi.annihilationblade.client.blood_prison.fx.BloodDomainFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.InfinityStellarisAiErasureKeyHandler;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.InfinityStellarisClientEvents;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.InfinityStellarisTooltipEvents;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.StellarisRenderModule;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisBladeRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.debug.StellarisDebugCommand;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.debug.StellarisDebugOverlay;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCastBanner;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCutsceneHudAndFogHandler;
import qwq.qingyi.annihilationblade.client.loli_blade.fx.LoliJudgementFx;
import qwq.qingyi.annihilationblade.client.network.ModClientNetwork;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.NightfallDragonClientEvents;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.NightfallDragonClientRuntimeEvents;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.NightfallDragonModeKeyHandler;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.NightfallDragonRenderEvents;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.fx.CosmicDescentFx;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.fx.JudgementCutFx;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.fx.JudgementDomainFx;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.fx.NightfallAuraTracker;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.fx.ScaleGuardFx;
import qwq.qingyi.annihilationblade.client.render.ScreenInputRouter;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.modern_ui.ModernUiCompat;
import qwq.qingyi.annihilationblade.modern_ui.ModernUiInscriptionAtlas;
import qwq.qingyi.annihilationblade.modern_ui.TerminusRedactionAtlas;
import qwq.qingyi.annihilationblade.network.ClientSyncBridge;
import qwq.qingyi.annihilationblade.registry.ModItems;
import qwq.qingyi.annihilationblade.render.FxTypes;
import qwq.qingyi.annihilationblade.render.client.FxClientDispatcher;
import qwq.qingyi.annihilationblade.render.client.core.FxCameraShake;
import qwq.qingyi.annihilationblade.render.client.core.FxManager;
import qwq.qingyi.annihilationblade.render.client.pipeline.FxShaders;
import qwq.qingyi.annihilationblade.render.network.FxClientBridge;
import qwq.qingyi.annihilationblade.render_engine.EngineFrameCoordinator;
import qwq.qingyi.annihilationblade.render_engine.EngineManager;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gui.CutsceneHudGuard;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;
import qwq.qingyi.annihilationblade.render_engine.target.ShadowProxyLayer;

/**
 * 模组 Fabric 客户端入口，负责配置与配置界面、网络收包、星穹渲染引擎与旧特效管线、音频与着色器热重载、
 * 玩家光影阴影层、按键映射、HUD、实体渲染与拔刀剑模型烘焙包装。
 */
public class AnnihilationBladeexClient implements ClientModInitializer, ModelLoadingPlugin {
    public static final KeyMapping.Category KEY_CATEGORY =
            KeyMapping.Category.register(AnnihilationBladeex.prefix("annihilationbladeex"));

    @Override
    public void onInitializeClient() {
        ConfigRegistry.INSTANCE.register(
                AnnihilationBladeex.MOD_ID,
                net.neoforged.fml.config.ModConfig.Type.CLIENT,
                ModConfig.CLIENT_SPEC
        );
        ConfigScreenFactoryRegistry.INSTANCE.register(
                AnnihilationBladeex.MOD_ID,
                ConfigurationScreen::new
        );
        ClientSyncBridge.registerHandlers(
                DankongBlinkKeyHandler::applyServerSync,
                InfinityStellarisAiErasureKeyHandler::applyServerSync
        );
        FxClientBridge.registerHandlers(
                FxClientDispatcher::handle,
                FxClientDispatcher::handleSustain
        );
        ModClientNetwork.register();
        DankongBlinkKeyHandler.register();
        InfinityStellarisAiErasureKeyHandler.register();
        NightfallDragonModeKeyHandler.register();
        BloodPrisonClientEffects.register();
        BloodPrisonOverlay.register();
        ClientBladeVision.register();
        InfinityStellarisClientEvents.register();
        NightfallDragonClientEvents.register();
        NightfallDragonRenderEvents.register();

        // 注册三把副刀全部 8 套 GPU 特效动态工厂与魔龙终焉态常驻光环追踪器
        FxClientDispatcher.registerFactory(FxTypes.COSMIC_DESCENT, CosmicDescentFx::new);
        FxClientDispatcher.registerFactory(FxTypes.BLOOD_DOMAIN, BloodDomainFx::new);
        FxClientDispatcher.registerFactory(FxTypes.BLOOD_DASH, BloodDashFx::new);
        FxClientDispatcher.registerFactory(FxTypes.BLOOD_BURST, BloodBurstFx::new);
        FxClientDispatcher.registerFactory(FxTypes.JUDGEMENT_DOMAIN, JudgementDomainFx::new);
        FxClientDispatcher.registerFactory(FxTypes.JUDGEMENT_CUT, JudgementCutFx::new);
        FxClientDispatcher.registerFactory(FxTypes.SCALE_GUARD, ScaleGuardFx::new);
        FxClientDispatcher.registerFactory(FxTypes.LOLI_JUDGEMENT, LoliJudgementFx::new);
        NightfallAuraTracker.register();

        // 统一相机震动入口：桥接魔龙夜陨震屏源至 FxCameraShake / EngineCameraShake
        FxCameraShake.addSource(NightfallDragonClientRuntimeEvents::contributeShake);

        // 渲染引擎帧协调器、旧特效参与者与配置快照初始化（由 EngineManager 统一接管音频 Tick/断连生命周期）
        EngineConfigSnapshot.refresh();
        EnginePipeline.registerInscriptionAtlasProvider(ModernUiInscriptionAtlas.INSTANCE);
        EngineManager.ensureShakeRegistered();
        FxManager.ensureRegistered();
        EngineFrameCoordinator.register();
        ScreenInputRouter.register();
        CutsceneHudGuard.register();

        // 注册无尽星空 3.0 渲染模块、原生刀身直绘、液态玻璃交互 Tooltip、过场 HUD/雾效与调试指令套件
        StellarisRenderModule.register();
        StellarisBladeRenderer.register();
        InfinityStellarisTooltipEvents.register();
        StellarisCastBanner.register();
        StellarisCutsceneHudAndFogHandler.register();
        StellarisDebugOverlay.register();
        StellarisDebugCommand.register();

        // 注册湮灭之刃 3.0 渲染模块、原生刀身直绘、6.0 黑洞碎镜交互 Tooltip、SA 过场 HUD 与调试指令套件
        TerminusRenderModule.register();
        TerminusBladeRenderer.register();
        TerminusTooltipEvents.register();
        TerminusCutsceneHudHandler.register();
        TerminusDebugCommand.register();

        // 光影 Shadow Pass 玩家外挂阴影层（仅对 AvatarRenderer 注册）
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatarRenderer) {
                helper.register(new ShadowProxyLayer(avatarRenderer));
            }
        });

        // 客户端资源包重载（含启动首次加载与 F3+T 热重载）：加载 18 组旧特效 + 106 组星穹 Core + 2 组 TBO + OpenAL 音频库 + GUI/铭文离屏缓存
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                AnnihilationBladeex.prefix("render_engine_reload"),
                new SimpleReloadListener<Void>() {
                    @Override
                    protected Void prepare(PreparableReloadListener.SharedState state) {
                        return null;
                    }

                    @Override
                    protected void apply(Void data, PreparableReloadListener.SharedState state) {
                        FxShaders.onResourceReload(state.resourceManager());
                        EngineShaders.onResourceReload(state.resourceManager());
                        TerminusShaders.onResourceReload(state.resourceManager());
                        EngineGuiBridge.onResourceReload();
                        ModernUiInscriptionAtlas.INSTANCE.onResourceReload();
                        TerminusRedactionAtlas.INSTANCE.onResourceReload();
                    }
                }
        );

        AnnihilationBladeex.LOGGER.info(
                "[AnnihilationBladeEX Client] GUI/HUD/ModernUI/FX bridges initialized: {}, {}, {}, subBladeFxFactories=8.",
                ModernUiCompat.statusSummary(),
                CutsceneHudGuard.statusSummary(),
                EngineGuiBridge.statusSummary()
        );

        ModelLoadingPlugin.register(this);
    }

    @Override
    public void initialize(Context pluginContext) {
        Identifier annihilationId = BuiltInRegistries.ITEM.getKey(ModItems.ANNIHILATION_BLADE);
        Identifier nightfallId = BuiltInRegistries.ITEM.getKey(ModItems.NIGHTFALL_DRAGON);
        pluginContext.modifyItemModelAfterBake().register((model, context) -> {
            Identifier itemId = context.itemId();
            if (annihilationId.equals(itemId) || nightfallId.equals(itemId)) {
                return ClientHandler.bakeBlade(model, context.bakingContext());
            }
            return model;
        });
    }
}
