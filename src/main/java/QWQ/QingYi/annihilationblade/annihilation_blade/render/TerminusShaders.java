package QWQ.QingYi.annihilationblade.annihilation_blade.render;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

/**
 * 湮灭之刃 3.0 专属着色器注册与 MRT 校验中心（Step T0.4）。
 * <p>
 * 独立于 {@link EngineShaders} 管理全部 {@code ab_*} 着色器，避免通用引擎类持续膨胀；
 * 直接复用 {@link EngineShaders} 经真机 RTX 4060 与混淆 SRG（{@code m_173366_}）验证通过的双输出 MRT 与
 * 静态采样器槽位绑定设施。
 * <p>
 * Step T0 建立完整骨架与热重载监听总线，后续 Step T1 ~ Step T5.5 按阶段逐步挂载
 * Tooltip 液态玻璃/空间棱镜、刀体/破碎镜界常驻奇观、6 SE 空间/蓝图覆写、以及 SA 五幕过场着色器。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, bus = Bus.MOD, value = Dist.CLIENT)
public final class TerminusShaders {
   private static final List<Consumer<ResourceProvider>> RELOAD_LISTENERS = new CopyOnWriteArrayList<>();

   // Step T1：掌中终焉档案终端（物理液态玻璃 + 破碎空间棱镜 + 因果六芒阵 + 1 SA / 6 SE 全屏微缩法则演示）
   @Nullable public static ShaderInstance tooltipTheater;
   @Nullable public static ShaderInstance tooltipSeal;
   @Nullable public static ShaderInstance tooltipPrism;
   @Nullable public static ShaderInstance liquidGlass;
   @Nullable public static ShaderInstance tooltipLawPost;
   @Nullable public static ShaderInstance tooltipOverlay;

   private static int loadedCount;
   private static int failures;

   private TerminusShaders() {
   }

   /** 注册资源重载监听器（供 Tooltip 原画纹理、蓝图 3D 铭文图集与自定义离屏目标重置使用）。 */
   public static void registerReloadListener(@Nullable Consumer<ResourceProvider> listener) {
      if (listener != null && !RELOAD_LISTENERS.contains(listener)) {
         RELOAD_LISTENERS.add(listener);
      }
   }

   @SubscribeEvent
   public static void onRegisterShaders(RegisterShadersEvent event) {
      loadedCount = 0;
      failures = 0;

      // Step T1 掌中终焉档案终端 6 组专属着色器
      register(event, "ab_tooltip_theater", DefaultVertexFormat.POSITION, s -> tooltipTheater = s);
      register(event, "ab_tooltip_seal", DefaultVertexFormat.POSITION, s -> tooltipSeal = s);
      registerNoise3d(event, "ab_tooltip_prism", DefaultVertexFormat.POSITION, s -> tooltipPrism = s);
      register(event, "ab_liquid_glass", DefaultVertexFormat.POSITION, s -> liquidGlass = s);
      register(event, "ab_tooltip_law_post", DefaultVertexFormat.POSITION, s -> tooltipLawPost = s);
      register(event, "ab_tooltip_overlay", DefaultVertexFormat.POSITION, s -> tooltipOverlay = s);

      ResourceProvider provider = event.getResourceProvider();
      for (int i = 0; i < RELOAD_LISTENERS.size(); i++) {
         RELOAD_LISTENERS.get(i).accept(provider);
      }
      TerminusRenderModule.INSTANCE.onTerminusShadersReloaded();
   }

   public static boolean tooltipGlassReady() {
      return liquidGlass != null && EngineShaders.liquidGlassBlur != null;
   }

   public static boolean tooltipPrismReady() {
      return tooltipPrism != null;
   }

   public static boolean tooltipTheaterReady() {
      return tooltipTheater != null && tooltipSeal != null;
   }

   public static boolean tooltipLawPostReady() {
      return tooltipLawPost != null && tooltipOverlay != null;
   }

   /** 标准着色器注册辅助（带失败计数与清晰日志定位）。 */
   static void register(RegisterShadersEvent event, String name, VertexFormat format, Consumer<ShaderInstance> sink) {
      try {
         event.registerShader(
            new ShaderInstance(event.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, name), format),
            shader -> {
               if (shader != null) {
                  loadedCount++;
               }
               sink.accept(shader);
            }
         );
      } catch (IOException | RuntimeException exception) {
         failures++;
         sink.accept(null);
         Annihilationblade.LOGGER.error("[Terminus Engine] Failed to load shader {}: {}", name, exception.toString());
      }
   }

   /** 注册使用 64³ {@code Noise3D}（GL_TEXTURE12）的几何/空间着色器。 */
   static void registerNoise3d(RegisterShadersEvent event, String name, VertexFormat format, Consumer<ShaderInstance> sink) {
      register(event, name, format, shader -> {
         sink.accept(shader);
         EngineShaders.bindStaticSamplerUnit(shader, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
   }

   /** 注册全屏双输出（outColor + outEmit）且绑定 {@code Noise3D} 的 SCENE / CUTSCENE 着色器。 */
   static void registerSceneDualNoise3d(RegisterShadersEvent event, String name, Consumer<ShaderInstance> sink) {
      register(event, name, DefaultVertexFormat.POSITION, shader -> {
         sink.accept(shader);
         if (shader != null) {
            EngineShaders.registerSceneDualEmitIfPresent(shader);
            EngineShaders.bindStaticSamplerUnit(shader, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
   }

   public static int loadedCount() {
      return loadedCount;
   }

   public static int failureCount() {
      return failures;
   }

   public static String statusSummary() {
      return "ab_shaders=" + loadedCount + " (fail=" + failures + ")";
   }
}
