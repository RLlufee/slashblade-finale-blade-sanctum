package QWQ.QingYi.annihilationbladeex;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.client.DankongBlinkKeyHandler;
import QWQ.QingYi.annihilationbladeex.blood_prison.client.fx.BloodBurstFx;
import QWQ.QingYi.annihilationbladeex.blood_prison.client.fx.BloodDashFx;
import QWQ.QingYi.annihilationbladeex.blood_prison.client.fx.BloodDomainFx;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.client.InfinityStellarisAiErasureKeyHandler;
import QWQ.QingYi.annihilationbladeex.loli_blade.client.fx.LoliJudgementFx;
import QWQ.QingYi.annihilationbladeex.modern_ui.ModernUiInscriptionAtlas;
import QWQ.QingYi.annihilationbladeex.modern_ui.TerminusRedactionAtlas;
import QWQ.QingYi.annihilationbladeex.network.ClientSyncBridge;
import QWQ.QingYi.annihilationbladeex.nightfall_dragon.client.NightfallDragonClientRuntimeEvents;
import QWQ.QingYi.annihilationbladeex.nightfall_dragon.client.fx.CosmicDescentFx;
import QWQ.QingYi.annihilationbladeex.nightfall_dragon.client.fx.JudgementCutFx;
import QWQ.QingYi.annihilationbladeex.nightfall_dragon.client.fx.JudgementDomainFx;
import QWQ.QingYi.annihilationbladeex.nightfall_dragon.client.fx.ScaleGuardFx;
import QWQ.QingYi.annihilationbladeex.registry.ModItems;
import QWQ.QingYi.annihilationbladeex.render.FxTypes;
import QWQ.QingYi.annihilationbladeex.render.client.FxClientDispatcher;
import QWQ.QingYi.annihilationbladeex.render.client.core.FxCameraShake;
import QWQ.QingYi.annihilationbladeex.render.client.core.FxManager;
import QWQ.QingYi.annihilationbladeex.render.network.FxClientBridge;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.AudioEngine;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.TerminusAudioBank;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.render_engine.target.ShadowProxyLayer;
import com.iafenvoy.jupiter.ConfigManager;
import com.iafenvoy.jupiter.render.screen.ConfigSelectScreen;
import mods.flammpfeil.slashblade.client.renderer.SlashBladeTEISR;
import mods.flammpfeil.slashblade.client.renderer.model.BladeModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.EventBusSubscriber.Bus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import org.jetbrains.annotations.NotNull;

@EventBusSubscriber(modid = AnnihilationBladeEX.MODID, bus = Bus.MOD, value = Dist.CLIENT)
public final class AnnihilationBladeEXClient {
    private AnnihilationBladeEXClient() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        ConfigManager.getInstance().registerConfigHandler(ModConfig.CLIENT);
        ClientSyncBridge.registerHandlers(
                DankongBlinkKeyHandler::applyServerSync,
                InfinityStellarisAiErasureKeyHandler::applyServerSync
        );
        FxClientBridge.registerHandlers(
                FxClientDispatcher::handle,
                FxClientDispatcher::handleSustain
        );
        FxClientDispatcher.registerFactory(FxTypes.COSMIC_DESCENT, CosmicDescentFx::new);
        FxClientDispatcher.registerFactory(FxTypes.BLOOD_DOMAIN, BloodDomainFx::new);
        FxClientDispatcher.registerFactory(FxTypes.BLOOD_DASH, BloodDashFx::new);
        FxClientDispatcher.registerFactory(FxTypes.BLOOD_BURST, BloodBurstFx::new);
        FxClientDispatcher.registerFactory(FxTypes.JUDGEMENT_DOMAIN, JudgementDomainFx::new);
        FxClientDispatcher.registerFactory(FxTypes.JUDGEMENT_CUT, JudgementCutFx::new);
        FxClientDispatcher.registerFactory(FxTypes.SCALE_GUARD, ScaleGuardFx::new);
        FxClientDispatcher.registerFactory(FxTypes.LOLI_JUDGEMENT, LoliJudgementFx::new);
        FxCameraShake.addSource(NightfallDragonClientRuntimeEvents::contributeShake);
        FxManager.ensureRegistered();
        EngineManager.ensureShakeRegistered();
        AudioEngine.registerReloadListener(TerminusAudioBank::onResourceReload);
        ModLoadingContext.get().registerExtensionPoint(IConfigScreenFactory.class,
                () -> (container, parent) -> ConfigSelectScreen
                        .builder(Component.translatable("config.annihilationbladeex.title"), parent)
                        .common(ModConfig.COMMON)
                        .client(ModConfig.CLIENT)
                        .build());
        event.enqueueWork(() -> {
            EngineConfigSnapshot.refresh();
            registerBladeUserProperty(ModItems.ANNIHILATION_BLADE.get());
            registerBladeUserProperty(ModItems.NIGHTFALL_DRAGON.get());
        });
    }

    @SubscribeEvent
    public static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            AudioEngine.onResourceReload();
            DimensionAcousticDirector.onResourceReload();
            ModernUiInscriptionAtlas.INSTANCE.onResourceReload();
            TerminusRedactionAtlas.INSTANCE.onResourceReload();
        });
    }

    @SubscribeEvent
    public static void onAddPlayerLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new ShadowProxyLayer(playerRenderer));
            }
        }
    }

    private static void registerBladeUserProperty(Item item) {
        ItemProperties.register(item,
                ResourceLocation.parse("slashblade:user"),
                (ClampedItemPropertyFunction) (stack, level, entity, seed) -> {
                    BladeModel.user = entity;
                    return 0;
                });
    }

    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        var extensions = new IClientItemExtensions() {
            final BlockEntityWithoutLevelRenderer renderer = new SlashBladeTEISR(
                    Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                    Minecraft.getInstance().getEntityModels());

            @Override
            public @NotNull BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return renderer;
            }
        };
        event.registerItem(extensions, ModItems.ANNIHILATION_BLADE.get(), ModItems.NIGHTFALL_DRAGON.get());
    }

    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        bakeBladeModel(ModItems.ANNIHILATION_BLADE.get(), event);
        bakeBladeModel(ModItems.NIGHTFALL_DRAGON.get(), event);
    }

    private static void bakeBladeModel(Item item, ModelEvent.ModifyBakingResult event) {
        ModelResourceLocation loc = ModelResourceLocation.inventory(BuiltInRegistries.ITEM.getKey(item));
        var bakedModel = event.getModels().get(loc);
        if (bakedModel != null) {
            event.getModels().put(loc, new BladeModel(bakedModel, event.getModelBakery()));
        }
    }
}
