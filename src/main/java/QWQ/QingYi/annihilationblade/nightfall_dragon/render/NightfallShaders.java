package QWQ.QingYi.annihilationblade.nightfall_dragon.render;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallFractureBlocks;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallTboShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

/**
 * 永夜引擎（Nightfall Engine）着色器注册与热重载中心。
 * <p>
 * 统一管理 {@code shaders/core/nightfall/} 下的 {@code nf_*} 着色器以及
 * {@code shaders/nightfall/} 下的 TBO 实例化着色器生命周期。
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

   private static volatile boolean initialized;
   private static volatile int loadedShaderCount;
   private static volatile int failureCount;

   private NightfallShaders() {
   }

   @SubscribeEvent
   public static void onRegisterShaders(RegisterShadersEvent event) {
      loadedShaderCount = 0;
      failureCount = 0;

      registerNoise3d(event, "nightfall/engine/nf_dragon_body", DefaultVertexFormat.NEW_ENTITY, s -> dragonBody = s);
      registerNoise3d(event, "nightfall/engine/nf_dragon_hdr", DefaultVertexFormat.NEW_ENTITY, s -> dragonHdr = s);
      registerNoise3d(event, "nightfall/engine/nf_dragon_wing", DefaultVertexFormat.NEW_ENTITY, s -> dragonWing = s);
      registerNoise3d(event, "nightfall/engine/nf_dragon_wing_hdr", DefaultVertexFormat.NEW_ENTITY, s -> dragonWingHdr = s);
      registerSceneDualNoise3d(event, "nightfall/engine/nf_crater_parallax", s -> craterParallax = s);

      NightfallTboShaders.INSTANCE.onResourceReload(event.getResourceProvider());
      NightfallFractureBlocks.INSTANCE.onResourceReload();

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
}
