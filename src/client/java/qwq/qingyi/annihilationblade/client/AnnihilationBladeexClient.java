package qwq.qingyi.annihilationblade.client;

import fuzs.forgeconfigapiport.fabric.api.v5.ConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.v5.client.ConfigScreenFactoryRegistry;
import mods.flammpfeil.slashblade.client.ClientHandler;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleReloadListener;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.client.annihilation_blade.ClientBladeVision;
import qwq.qingyi.annihilationblade.client.annihilation_blade.DankongBlinkKeyHandler;
import qwq.qingyi.annihilationblade.client.blood_prison.BloodPrisonClientEffects;
import qwq.qingyi.annihilationblade.client.blood_prison.BloodPrisonOverlay;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.InfinityStellarisAiErasureKeyHandler;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.InfinityStellarisClientEvents;
import qwq.qingyi.annihilationblade.client.network.ModClientNetwork;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.NightfallDragonClientEvents;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.NightfallDragonModeKeyHandler;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.NightfallDragonRenderEvents;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.network.ClientSyncBridge;
import qwq.qingyi.annihilationblade.registry.ModItems;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioEngine;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioSilencer;
import qwq.qingyi.annihilationblade.render_engine.audio.DimensionAcousticDirector;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBridgeSelfTest;

/**
 * 模组 Fabric 客户端入口，负责客户端配置与配置界面、网络收包、音频生命周期、按键映射、HUD、实体渲染与拔刀剑模型烘焙包装。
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

        // Phase 1 配置快照与音频引擎生命周期（后续 Phase 2 引入 EngineManager 后统一收口）
        EngineConfigSnapshot.refresh();
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            EngineConfigSnapshot.refresh();
            AudioSilencer.tick();
            DimensionAcousticDirector.tickClient(client.isPaused());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            AudioSilencer.restoreNow();
            DimensionAcousticDirector.resetState();
            AudioEngine.stopAllLoops();
        });
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                AnnihilationBladeex.prefix("audio_reload"),
                new SimpleReloadListener<Void>() {
                    @Override
                    protected Void prepare(PreparableReloadListener.SharedState state) {
                        return null;
                    }

                    @Override
                    protected void apply(Void data, PreparableReloadListener.SharedState state) {
                        AudioEngine.onResourceReload();
                        EngineGlBridgeSelfTest.runAfterReload(state.resourceManager());
                    }
                }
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
