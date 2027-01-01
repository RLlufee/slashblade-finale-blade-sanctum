package QWQ.QingYi.annihilationblade.nightfall_dragon.render;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeAnchors;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeRenderTypes;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeTextures;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonHeadMesh;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallFractureBlocks;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallTboShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/**
 * 永夜引擎（Nightfall Engine）着色器与特效纹理注册中心。
 * <p>
 * 统一管理 {@code shaders/core/nightfall/} 下的 {@code nf_*} 着色器、
 * {@code shaders/nightfall/} 下的 TBO 实例化着色器与 {@code textures/effect/nightfall/} 多通道特效图集。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, bus = Bus.MOD, value = Dist.CLIENT)
public final class NightfallShaders {
   // D1 活体龙躯与三段龙翼（Body D24 + 线性 HDR）
   @Nullable public static ShaderInstance dragonBody;
   @Nullable public static ShaderInstance dragonHdr;
   @Nullable public static ShaderInstance dragonWing;
   @Nullable public static ShaderInstance dragonWingHdr;

   // D3 Stage 4 深度重建 3D 视差熔岩坑底（双输出 outColor + outEmit）
   @Nullable public static ShaderInstance craterParallax;

   // Stage 2b 热浪与径向气浪空气折射遮罩
   @Nullable public static ShaderInstance heatWarp;

   // Stage 2a Body 层水墨翻卷魔气烟雾
   @Nullable public static ShaderInstance darkSmoke;

   // Stage 2a Body + HDR 国风水墨龙气丝带、古龙气环与 3D 紫金雷电弧
   @Nullable public static ShaderInstance inkVfxBody;
   @Nullable public static ShaderInstance inkVfxHdr;

   // 刀体 3.0 三态 PBR、线性 HDR 高能泛光、重构耐久外框、GUI 离屏 FBO 流焰/Bloom、双龙圣环与 3D 轮廓流焰/环绕特效
   @Nullable public static ShaderInstance bladePbr;
   @Nullable public static ShaderInstance bladeHdr;
   @Nullable public static ShaderInstance itemAura;
   @Nullable public static ShaderInstance durabilityFrame;
   @Nullable public static ShaderInstance guiHalo;
   @Nullable public static ShaderInstance guiHaloOverlay;
   @Nullable public static ShaderInstance guiItemFx;
   @Nullable public static ShaderInstance guiItemBlit;
   @Nullable public static ShaderInstance handRimSdf;
   @Nullable public static ShaderInstance bladeWorldVfx;

   // Tooltip 3.0 异步 R8 SDF 文本与立体封诏着色器
   @Nullable public static ShaderInstance sdfText;
   @Nullable public static ShaderInstance tooltipStele;
   @Nullable public static ShaderInstance tooltipDragonHead;
   @Nullable public static ShaderInstance tooltipHalo;
   @Nullable public static ShaderInstance tooltipDragon;
   @Nullable public static ShaderInstance tooltipWing;
   @Nullable public static ShaderInstance tooltipFrameFx;

   // 三态常驻奇观、神性半透明层、吞光黑蚀日核与脚下双龙法阵着色器
   @Nullable public static ShaderInstance presenceSolid;
   @Nullable public static ShaderInstance presenceHdr;
   @Nullable public static ShaderInstance presenceFloor;
   @Nullable public static ShaderInstance presenceSacred;
   @Nullable public static ShaderInstance eclipseCore;

   public static final ResourceLocation TEX_VFX_INK_SMOKE = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/effect/nightfall/nf_vfx_ink_smoke.png"
   );
   public static final ResourceLocation TEX_VFX_INK_FLAME = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/effect/nightfall/nf_vfx_ink_flame.png"
   );
   public static final ResourceLocation TEX_VFX_RUNE_RING = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/effect/nightfall/nf_vfx_dragon_rune_ring.png"
   );
   public static final ResourceLocation TEX_VFX_LIGHTNING = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/effect/nightfall/nf_vfx_lightning_arc.png"
   );
   public static final ResourceLocation TEX_VFX_WING_GUST = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/effect/nightfall/nf_vfx_wing_gust.png"
   );
   public static final ResourceLocation TEX_VFX_VOID_CLAW_RIFT = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/effect/nightfall/nf_vfx_void_claw_rift.png"
   );
   public static final ResourceLocation TEX_VFX_WING_SHARDS = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/effect/nightfall/nf_vfx_wing_shards.png"
   );
   public static final ResourceLocation TEX_DRAGON_SCALE = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/effect/nightfall/nf_dragon_scale.png"
   );
   public static final ResourceLocation TEX_DRAGON_HALO = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "model/nightfall_dragon_halo.png"
   );
   public static final ResourceLocation TEX_FORM3_ECLIPSE_FLOOR = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/nightfall/presence/nf_form3_eclipse_floor.png"
   );
   public static final ResourceLocation TEX_FORM3_ECLIPSE_CORONA = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/nightfall/presence/nf_form3_eclipse_corona.png"
   );
   public static final ResourceLocation TEX_FORM3_WING_MEMBRANE = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/nightfall/presence/nf_form3_wing_membrane.png"
   );

   private static int configuredSmokeTexId = -1;
   private static int configuredFlameTexId = -1;
   private static int configuredRingTexId = -1;
   private static int configuredLightningTexId = -1;
   private static int configuredWingGustTexId = -1;
   private static int configuredVoidClawRiftTexId = -1;
   private static int configuredWingShardsTexId = -1;
   private static int configuredDragonScaleTexId = -1;
   private static int configuredDragonHaloTexId = -1;
   private static int configuredForm3FloorTexId = -1;
   private static int configuredForm3CoronaTexId = -1;
   private static int configuredForm3WingMembraneTexId = -1;

   private static volatile boolean initialized;
   private static volatile int loadedShaderCount;
   private static volatile int failureCount;

   private NightfallShaders() {
   }

   @SubscribeEvent
   public static void onRegisterShaders(RegisterShadersEvent event) {
      loadedShaderCount = 0;
      failureCount = 0;
      configuredSmokeTexId = -1;
      configuredFlameTexId = -1;
      configuredRingTexId = -1;
      configuredLightningTexId = -1;
      configuredWingGustTexId = -1;
      configuredVoidClawRiftTexId = -1;
      configuredWingShardsTexId = -1;
      configuredDragonScaleTexId = -1;
      configuredDragonHaloTexId = -1;
      configuredForm3FloorTexId = -1;
      configuredForm3CoronaTexId = -1;
      configuredForm3WingMembraneTexId = -1;

      registerNoise3d(event, "nightfall/engine/nf_dragon_body", DefaultVertexFormat.NEW_ENTITY, s -> dragonBody = s);
      registerNoise3d(event, "nightfall/engine/nf_dragon_hdr", DefaultVertexFormat.NEW_ENTITY, s -> dragonHdr = s);
      registerNoise3d(event, "nightfall/engine/nf_dragon_wing", DefaultVertexFormat.NEW_ENTITY, s -> dragonWing = s);
      registerNoise3d(event, "nightfall/engine/nf_dragon_wing_hdr", DefaultVertexFormat.NEW_ENTITY, s -> dragonWingHdr = s);
      registerSceneDualNoise3d(event, "nightfall/engine/nf_crater_parallax", s -> craterParallax = s);
      registerNoise3d(event, "nightfall/engine/nf_heat_warp", DefaultVertexFormat.NEW_ENTITY, s -> heatWarp = s);
      registerNoise3d(event, "nightfall/engine/nf_dark_smoke", DefaultVertexFormat.POSITION_COLOR_TEX, s -> darkSmoke = s);
      registerNoise3d(event, "nightfall/engine/nf_ink_vfx", DefaultVertexFormat.POSITION_COLOR_TEX, s -> inkVfxBody = s);
      registerNoise3d(event, "nightfall/engine/nf_ink_vfx_hdr", DefaultVertexFormat.POSITION_COLOR_TEX, s -> inkVfxHdr = s);
      registerNoise3d(event, "nightfall/blade/nf_blade_pbr", DefaultVertexFormat.NEW_ENTITY, s -> bladePbr = s);
      registerNoise3d(event, "nightfall/blade/nf_blade_hdr", DefaultVertexFormat.NEW_ENTITY, s -> bladeHdr = s);
      registerNoise3d(event, "nightfall/blade/nf_item_aura", DefaultVertexFormat.POSITION_COLOR_TEX, s -> itemAura = s);
      register(event, "nightfall/blade/nf_durability_frame", DefaultVertexFormat.NEW_ENTITY, s -> durabilityFrame = s);
      register(event, "nightfall/gui/nf_gui_halo", DefaultVertexFormat.POSITION_TEX, s -> guiHalo = s);
      register(event, "nightfall/gui/nf_gui_halo_overlay", DefaultVertexFormat.POSITION_TEX, s -> guiHaloOverlay = s);
      register(event, "nightfall/gui/nf_gui_item_fx", DefaultVertexFormat.POSITION, s -> guiItemFx = s);
      register(event, "nightfall/gui/nf_gui_item_blit", DefaultVertexFormat.POSITION_TEX, s -> guiItemBlit = s);
      register(event, "nightfall/blade/nf_hand_rim_sdf", DefaultVertexFormat.POSITION, s -> handRimSdf = s);
      register(event, "nightfall/blade/nf_blade_world_vfx", DefaultVertexFormat.POSITION_COLOR_TEX, s -> bladeWorldVfx = s);
      register(event, "nightfall/tooltip/nf_sdf_text", DefaultVertexFormat.POSITION_COLOR_TEX, s -> sdfText = s);
      register(event, "nightfall/tooltip/nf_tooltip_stele", DefaultVertexFormat.POSITION_TEX, s -> tooltipStele = s);
      register(event, "nightfall/tooltip/nf_tooltip_dragon_head", DefaultVertexFormat.POSITION_TEX, s -> tooltipDragonHead = s);
      register(event, "nightfall/tooltip/nf_tooltip_halo", DefaultVertexFormat.POSITION_TEX, s -> tooltipHalo = s);
      register(event, "nightfall/tooltip/nf_tooltip_dragon", DefaultVertexFormat.POSITION_COLOR_TEX, s -> tooltipDragon = s);
      register(event, "nightfall/tooltip/nf_tooltip_wing", DefaultVertexFormat.POSITION_COLOR_TEX, s -> tooltipWing = s);
      register(event, "nightfall/tooltip/nf_tooltip_frame_fx", DefaultVertexFormat.POSITION_COLOR_TEX, s -> tooltipFrameFx = s);
      registerNoise3d(event, "nightfall/presence/nf_presence_solid", DefaultVertexFormat.NEW_ENTITY, s -> presenceSolid = s);
      registerNoise3d(event, "nightfall/presence/nf_presence_hdr", DefaultVertexFormat.NEW_ENTITY, s -> presenceHdr = s);
      registerNoise3d(event, "nightfall/presence/nf_presence_floor", DefaultVertexFormat.POSITION_COLOR_TEX, s -> presenceFloor = s);
      registerNoise3d(event, "nightfall/presence/nf_presence_sacred", DefaultVertexFormat.POSITION_COLOR_TEX, s -> presenceSacred = s);
      registerNoise3d(event, "nightfall/presence/nf_eclipse_core", DefaultVertexFormat.NEW_ENTITY, s -> eclipseCore = s);

      NightfallTboShaders.INSTANCE.onResourceReload(event.getResourceProvider());
      NightfallFractureBlocks.INSTANCE.onResourceReload();
      NightfallDragonHeadMesh.INSTANCE.onResourceReload(event.getResourceProvider());
      NightfallBladeAnchors.INSTANCE.onResourceReload(event.getResourceProvider());
      NightfallBladeTextures.INSTANCE.destroyGpu();
      NightfallBladeTextures.INSTANCE.startBackgroundPreload();
      NightfallBladeRenderTypes.clearCaches();

      initialized = true;
      NightfallRenderModule.INSTANCE.onNightfallShadersReloaded();
   }

   private static void register(RegisterShadersEvent event, String name, VertexFormat format, Consumer<ShaderInstance> sink) {
      try {
         event.registerShader(
            new ShaderInstance(event.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, name), format),
            shader -> {
               if (shader != null) {
                  loadedShaderCount++;
               }
               sink.accept(shader);
            }
         );
      } catch (IOException | RuntimeException exception) {
         failureCount++;
         sink.accept(null);
         Annihilationblade.LOGGER.error("[Nightfall Engine] Failed to load shader {}: {}", name, exception.toString());
      }
   }

   private static void registerNoise3d(RegisterShadersEvent event, String name, VertexFormat format, Consumer<ShaderInstance> sink) {
      register(event, name, format, shader -> {
         sink.accept(shader);
         EngineShaders.bindStaticSamplerUnit(shader, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
   }

   private static void registerSceneDualNoise3d(RegisterShadersEvent event, String name, Consumer<ShaderInstance> sink) {
      register(event, name, DefaultVertexFormat.POSITION, shader -> {
         sink.accept(shader);
         if (shader != null) {
            EngineShaders.registerSceneDualEmitIfPresent(shader);
            EngineShaders.bindStaticSamplerUnit(shader, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
   }

   public static boolean isInitialized() {
      return initialized;
   }

   public static int loadedShaderCount() {
      return loadedShaderCount;
   }

   public static int failureCount() {
      return failureCount;
   }

   public static boolean dragonSpineReady() {
      return dragonBody != null && dragonHdr != null;
   }

   public static boolean dragonWingReady() {
      return dragonWing != null && dragonWingHdr != null;
   }

   public static boolean craterParallaxReady() {
      return craterParallax != null && EngineShaders.hasSceneDualEmit(craterParallax);
   }

   public static boolean heatWarpReady() {
      return heatWarp != null;
   }

   public static boolean darkSmokeReady() {
      return darkSmoke != null;
   }

   public static boolean inkVfxReady() {
      return inkVfxBody != null && inkVfxHdr != null;
   }

   public static boolean bladeReady() {
      return bladePbr != null && bladeHdr != null;
   }

   public static boolean itemAuraReady() {
      return itemAura != null;
   }

   public static boolean guiHaloReady() {
      return guiHalo != null;
   }

   public static boolean guiHaloOverlayReady() {
      return guiHaloOverlay != null;
   }

   public static boolean durabilityFrameReady() {
      return durabilityFrame != null;
   }

   public static boolean guiItemFxReady() {
      return guiItemFx != null && guiItemBlit != null;
   }

   public static boolean handRimSdfReady() {
      return handRimSdf != null;
   }

   public static boolean bladeWorldVfxReady() {
      return bladeWorldVfx != null;
   }

   public static boolean sdfTextReady() {
      return sdfText != null;
   }

   public static boolean tooltipSteleReady() {
      return tooltipStele != null;
   }

   public static boolean tooltipDragonHeadReady() {
      return tooltipDragonHead != null;
   }

   public static boolean tooltipHaloReady() {
      return tooltipHalo != null;
   }

   public static boolean tooltipDragonReady() {
      return tooltipDragon != null;
   }

   public static boolean tooltipWingReady() {
      return tooltipWing != null;
   }

   public static boolean tooltipFrameFxReady() {
      return tooltipFrameFx != null;
   }

   public static boolean presenceReady() {
      return presenceSolid != null
         && presenceHdr != null
         && presenceFloor != null
         && presenceSacred != null
         && eclipseCore != null;
   }

   public static boolean presenceSacredReady() {
      return presenceSacred != null;
   }

   public static boolean eclipseCoreReady() {
      return eclipseCore != null;
   }

   public static int presenceDragonHaloTexId() {
      int id = resolveVfxTexId(TEX_DRAGON_HALO, configuredDragonHaloTexId, GL12.GL_CLAMP_TO_EDGE, GL12.GL_CLAMP_TO_EDGE, true);
      if (id > 0) {
         configuredDragonHaloTexId = id;
      }
      return id;
   }

   public static int presenceForm3FloorTexId() {
      int id = resolveVfxTexId(TEX_FORM3_ECLIPSE_FLOOR, configuredForm3FloorTexId, GL12.GL_CLAMP_TO_EDGE, GL12.GL_CLAMP_TO_EDGE, true);
      if (id > 0) {
         configuredForm3FloorTexId = id;
      }
      return id;
   }

   public static int presenceForm3CoronaTexId() {
      int id = resolveVfxTexId(TEX_FORM3_ECLIPSE_CORONA, configuredForm3CoronaTexId, GL12.GL_CLAMP_TO_EDGE, GL12.GL_CLAMP_TO_EDGE, true);
      if (id > 0) {
         configuredForm3CoronaTexId = id;
      }
      return id;
   }

   public static int presenceForm3WingMembraneTexId() {
      int id = resolveVfxTexId(TEX_FORM3_WING_MEMBRANE, configuredForm3WingMembraneTexId, GL12.GL_CLAMP_TO_EDGE, GL12.GL_CLAMP_TO_EDGE, true);
      if (id > 0) {
         configuredForm3WingMembraneTexId = id;
      }
      return id;
   }

   public static int vfxInkSmokeTexId() {
      int id = resolveVfxTexId(TEX_VFX_INK_SMOKE, configuredSmokeTexId, GL12.GL_CLAMP_TO_EDGE);
      if (id > 0) {
         configuredSmokeTexId = id;
      }
      return id;
   }

   public static int vfxInkFlameTexId() {
      int id = resolveVfxTexId(TEX_VFX_INK_FLAME, configuredFlameTexId, GL11.GL_REPEAT);
      if (id > 0) {
         configuredFlameTexId = id;
      }
      return id;
   }

   public static int vfxRuneRingTexId() {
      int id = resolveVfxTexId(TEX_VFX_RUNE_RING, configuredRingTexId, GL12.GL_CLAMP_TO_EDGE);
      if (id > 0) {
         configuredRingTexId = id;
      }
      return id;
   }

   public static int vfxLightningTexId() {
      int id = resolveVfxTexId(TEX_VFX_LIGHTNING, configuredLightningTexId, GL12.GL_CLAMP_TO_EDGE);
      if (id > 0) {
         configuredLightningTexId = id;
      }
      return id;
   }

   public static int vfxWingGustTexId() {
      int id = resolveVfxTexId(TEX_VFX_WING_GUST, configuredWingGustTexId, GL12.GL_CLAMP_TO_EDGE);
      if (id > 0) {
         configuredWingGustTexId = id;
      }
      return id;
   }

   public static int vfxVoidClawRiftTexId() {
      int id = resolveVfxTexId(TEX_VFX_VOID_CLAW_RIFT, configuredVoidClawRiftTexId, GL12.GL_CLAMP_TO_EDGE);
      if (id > 0) {
         configuredVoidClawRiftTexId = id;
      }
      return id;
   }

   public static int vfxWingShardsTexId() {
      int id = resolveVfxTexId(TEX_VFX_WING_SHARDS, configuredWingShardsTexId, GL12.GL_CLAMP_TO_EDGE, GL12.GL_CLAMP_TO_EDGE);
      if (id > 0) {
         configuredWingShardsTexId = id;
      }
      return id;
   }

   public static int vfxDragonScaleTexId() {
      int id = resolveVfxTexId(TEX_DRAGON_SCALE, configuredDragonScaleTexId, GL11.GL_REPEAT, GL11.GL_REPEAT, true);
      if (id > 0) {
         configuredDragonScaleTexId = id;
      }
      return id;
   }

   private static int resolveVfxTexId(ResourceLocation loc, int lastConfiguredId, int wrapS) {
      return resolveVfxTexId(loc, lastConfiguredId, wrapS, GL12.GL_CLAMP_TO_EDGE, false);
   }

   private static int resolveVfxTexId(ResourceLocation loc, int lastConfiguredId, int wrapS, int wrapT) {
      return resolveVfxTexId(loc, lastConfiguredId, wrapS, wrapT, false);
   }

   private static int resolveVfxTexId(ResourceLocation loc, int lastConfiguredId, int wrapS, int wrapT, boolean mipmap) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getTextureManager() == null) {
         return 0;
      }
      AbstractTexture tex = mc.getTextureManager().getTexture(loc);
      boolean guardMissing = (loc == TEX_DRAGON_HALO
         || loc == TEX_FORM3_ECLIPSE_FLOOR
         || loc == TEX_FORM3_ECLIPSE_CORONA
         || loc == TEX_FORM3_WING_MEMBRANE);
      if (tex == null || (guardMissing && tex == mc.getTextureManager().getTexture(MissingTextureAtlasSprite.getLocation(), null))) {
         return 0;
      }
      int id = tex.getId();
      if (id > 0 && id != lastConfiguredId) {
         tex.setFilter(true, false);
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         RenderSystem.bindTexture(id);
         if (mipmap) {
            // 解除 Mojang SimpleTexture 默认锁定的 MAX_LEVEL=0，使 glGenerateMipmap 生效
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 8);
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         }
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, wrapS);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, wrapT);
      }
      return id;
   }
}
