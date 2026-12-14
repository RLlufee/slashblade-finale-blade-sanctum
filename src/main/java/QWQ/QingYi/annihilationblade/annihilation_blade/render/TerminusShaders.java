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
 * 湮灭之刃 3.0 专属着色器注册与热重载中心。
 * <p>
 * 独立管理全部 {@code ab_*} 着色器：
 * <ul>
 *   <li>{@code ab_tooltip_blackhole}：MRT 双输出（{@code outColor}=Z1 背层, {@code outEmit}=Z3 前层）3D RK4 零测地线史瓦西黑洞 × 360° 进度/操控外环；</li>
 *   <li>{@code ab_tooltip_hdr_post}：RGBA16F 高阈值可分离多级 Bloom + 水平变形电影星芒 + 零频闪原生 sRGB/AgX 电影合成；</li>
 *   <li>{@code ab_tooltip_law_post} & {@code ab_tooltip_overlay}：1 SA + 6 SE 全屏微缩空间法则后处理与顶层星芒。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, bus = Bus.MOD, value = Dist.CLIENT)
public final class TerminusShaders {
   private static final List<Consumer<ResourceProvider>> RELOAD_LISTENERS = new CopyOnWriteArrayList<>();

   @Nullable public static ShaderInstance tooltipBlackHole;
   @Nullable public static ShaderInstance tooltipHdrPost;
   @Nullable public static ShaderInstance tooltipShards;
   @Nullable public static ShaderInstance tooltipBlade;
   @Nullable public static ShaderInstance tooltipBladeWire;
   @Nullable public static ShaderInstance tooltipCausalField;
   @Nullable public static ShaderInstance tooltipResonance;
   @Nullable public static ShaderInstance tooltipResonanceGeo;
   @Nullable public static ShaderInstance tooltipLawPost;
   @Nullable public static ShaderInstance tooltipOverlay;

   private static int loadedCount;
   private static int failures;

   private TerminusShaders() {
   }

   /** 注册资源重载监听器（供离屏目标与纹理资产重置使用）。 */
   public static void registerReloadListener(@Nullable Consumer<ResourceProvider> listener) {
      if (listener != null && !RELOAD_LISTENERS.contains(listener)) {
         RELOAD_LISTENERS.add(listener);
      }
   }

   @SubscribeEvent
   public static void onRegisterShaders(RegisterShadersEvent event) {
      loadedCount = 0;
      failures = 0;

      // 湮灭之刃零测地线电影级 HDR Tooltip 专属着色器（主黑洞着色器启用 MRT 双附件 outColor + outEmit）
      register(event, "terminus/tooltip/ab_tooltip_blackhole", DefaultVertexFormat.POSITION, s -> {
         tooltipBlackHole = s;
         if (s != null) {
            EngineShaders.registerSceneDualEmitIfPresent(s);
         }
      });
      register(event, "terminus/tooltip/ab_tooltip_hdr_post", DefaultVertexFormat.POSITION, s -> tooltipHdrPost = s);
      register(event, "terminus/tooltip/ab_tooltip_shards", DefaultVertexFormat.NEW_ENTITY, s -> tooltipShards = s);
      register(event, "terminus/tooltip/ab_tooltip_blade", DefaultVertexFormat.NEW_ENTITY, s -> tooltipBlade = s);
      register(event, "terminus/tooltip/ab_tooltip_blade_wire", DefaultVertexFormat.NEW_ENTITY, s -> tooltipBladeWire = s);
      register(event, "terminus/tooltip/ab_tooltip_causal_field", DefaultVertexFormat.POSITION, s -> tooltipCausalField = s);
      register(event, "terminus/tooltip/ab_tooltip_resonance", DefaultVertexFormat.POSITION, s -> tooltipResonance = s);
      register(event, "terminus/tooltip/ab_tooltip_resonance_geo", DefaultVertexFormat.NEW_ENTITY, s -> tooltipResonanceGeo = s);
      register(event, "terminus/tooltip/ab_tooltip_law_post", DefaultVertexFormat.POSITION, s -> tooltipLawPost = s);
      register(event, "terminus/tooltip/ab_tooltip_overlay", DefaultVertexFormat.POSITION, s -> tooltipOverlay = s);

      ResourceProvider provider = event.getResourceProvider();
      for (int i = 0; i < RELOAD_LISTENERS.size(); i++) {
         RELOAD_LISTENERS.get(i).accept(provider);
      }
      TerminusRenderModule.INSTANCE.onTerminusShadersReloaded();
   }

   public static boolean tooltipBlackHoleReady() {
      return tooltipBlackHole != null && tooltipHdrPost != null && EngineShaders.hasSceneDualEmit(tooltipBlackHole);
   }

   public static boolean tooltipShardsReady() {
      return tooltipShards != null;
   }

   public static boolean tooltipBladeReady() {
      return tooltipBlade != null;
   }

   public static boolean tooltipBladeWireReady() {
      return tooltipBladeWire != null;
   }

   public static boolean tooltipCausalFieldReady() {
      return tooltipCausalField != null;
   }

   public static boolean tooltipResonanceReady() {
      return tooltipResonance != null;
   }

   public static boolean tooltipResonanceGeoReady() {
      return tooltipResonanceGeo != null;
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

   /** 注册使用 64³ {@code Noise3D}（GL_TEXTURE12）的几何/空间着色器（供后续 T2~T5 复用）。 */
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
