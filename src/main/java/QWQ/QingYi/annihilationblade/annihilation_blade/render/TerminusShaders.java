package QWQ.QingYi.annihilationblade.annihilation_blade.render;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController;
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

   // Step T2.1：刀体美学 3.0 × 4 子件护手精雕 × 锐锋退让刃壳
   @Nullable public static ShaderInstance bladeVoid;
   @Nullable public static ShaderInstance bladeHdr;
   @Nullable public static ShaderInstance bladeLuminous;
   @Nullable public static ShaderInstance bladeLuminousHdr;
   @Nullable public static ShaderInstance bladeShell;
   @Nullable public static ShaderInstance bladeShellHdr;

   // Step T2.2：破碎镜界光轮 × 逆向空间因果日晷 × 拔/纳刀震荡
   @Nullable public static ShaderInstance mirrorHaloBody;
   @Nullable public static ShaderInstance mirrorHaloHdr;

   // Step T2.4：三阶段空间玻璃撕裂刀光 × 3D 黑曜紫晶反曲幻影刃 × 45° 菱形圣物 GUI 光环
   @Nullable public static ShaderInstance slashArcBody;
   @Nullable public static ShaderInstance slashArc;
   @Nullable public static ShaderInstance phantomBladeBody;
   @Nullable public static ShaderInstance phantomBladeHdr;
   @Nullable public static ShaderInstance guiHalo;
   @Nullable public static ShaderInstance guiHaloOverlay;

   // Step T3.1：B2 真 3D 区块世界切片 × B1 空间断面门 × B3 因果骨骼残影 × A3 实体单平面刚体剖分（SE 1 断空）
   @Nullable public static ShaderInstance worldSliceChunk;
   @Nullable public static ShaderInstance dankongWorldSlice;
   @Nullable public static ShaderInstance dankongPortalBody;
   @Nullable public static ShaderInstance dankongPortalHdr;
   @Nullable public static ShaderInstance dankongGeoBody;
   @Nullable public static ShaderInstance dankongGeoHdr;
   @Nullable public static ShaderInstance dankongEntityBody;
   @Nullable public static ShaderInstance dankongEntityHdr;

   // Step T3.2：SE 2 裂界·因果伤痕（神威）真 3D 非欧奇点 × 共享 D24 立体雕塑 × 活体 3D 螺旋 Voronoi 实体
   @Nullable public static ShaderInstance worldRiftVortex;
   @Nullable public static ShaderInstance worldRiftGeoBody;
   @Nullable public static ShaderInstance worldRiftGeoHdr;
   @Nullable public static ShaderInstance worldRiftEntityBody;
   @Nullable public static ShaderInstance worldRiftEntityHdr;

   // Step T3.3：SE 3 因果坍缩·时空裂痕真 3D 视差异界镜廊 × 冷靛纵瞳 × 碎镜折射 × 真皮肤潮汐拉丝吞噬
   @Nullable public static ShaderInstance causalityRiftBody;
   @Nullable public static ShaderInstance causalityRiftHdr;
   @Nullable public static ShaderInstance causalityRiftWarp;
   @Nullable public static ShaderInstance causalityDevourBody;
   @Nullable public static ShaderInstance causalityDevourHdr;

   // Step T4.1：SE 4 归墟回响·因果反噬破界着色器（薄膜干涉六芒偏折镜 + 因果锁链光网 + B3 过去/玩家虚影 + 暗芯曲面刀弧）
   @Nullable public static ShaderInstance echoMirrorBody;
   @Nullable public static ShaderInstance echoMirrorHdr;
   @Nullable public static ShaderInstance echoMirrorWarp;
   @Nullable public static ShaderInstance echoChainBody;
   @Nullable public static ShaderInstance echoChainHdr;
   @Nullable public static ShaderInstance echoGhostBody;
   @Nullable public static ShaderInstance echoGhostHdr;
   @Nullable public static ShaderInstance echoSlashBody;
   @Nullable public static ShaderInstance echoSlashHdr;
   @Nullable public static ShaderInstance echoSlashWarp;

   // Step T4.2：SE 5 幻影审判·千刃星流破界着色器（三阶 3D 刃体 + 零折角丝带/浮雕/刀弧/星芒 + 双层 3D 折射碎镜 + Stage 4 锯齿晶裂切缝）
   @Nullable public static ShaderInstance judgementBladeBody;
   @Nullable public static ShaderInstance judgementBladeHdr;
   @Nullable public static ShaderInstance judgementGeoBody;
   @Nullable public static ShaderInstance judgementGeoHdr;
   @Nullable public static ShaderInstance judgementGeoWarp;
   @Nullable public static ShaderInstance judgementGlassBody;
   @Nullable public static ShaderInstance judgementGlassHdr;
   @Nullable public static ShaderInstance judgementShatter;

   // Step T4.3：SE 6 虚无权域·万象湮灭破界着色器（双轨 B4 蓝图覆写 + ∅ 3D 巨构 + 14 层实体切片 + [REDACTED] 封条铭文）
   @Nullable public static ShaderInstance voidWorldChunk;
   @Nullable public static ShaderInstance voidDominionScene;
   @Nullable public static ShaderInstance voidMonolithBody;
   @Nullable public static ShaderInstance voidMonolithHdr;
   @Nullable public static ShaderInstance voidEntityBody;
   @Nullable public static ShaderInstance voidEntityHdr;
   @Nullable public static ShaderInstance voidRedactionBody;
   @Nullable public static ShaderInstance voidRedactionHdr;

   // Step T5：终极 SA「空间破碎·万象裂隙」全管线破界着色器（3D 机械双环炮/碎镜 + 天空碎裂镜穹 + 多块地形/非共点碎屏 + 五幕异空间过场 + 专属电影合成）
   @Nullable public static ShaderInstance saGeoBody;
   @Nullable public static ShaderInstance saGeoHdr;
   @Nullable public static ShaderInstance saGeoWarp;
   @Nullable public static ShaderInstance saSkyFracture;
   @Nullable public static ShaderInstance saWorldShatter;
   @Nullable public static ShaderInstance saAct1Mirrors;
   @Nullable public static ShaderInstance saAct2StarCore;
   @Nullable public static ShaderInstance saAct3Blueprint;
   @Nullable public static ShaderInstance saAct4Zero;
   @Nullable public static ShaderInstance saAct5Supernova;
   @Nullable public static ShaderInstance saCinematicComposite;

   // Step T5.5：四维超立方体独立真维度（annihilationblade:tesseract_4d）精确 3D DDA 空间与真实世界时间切片着色器
   @Nullable public static ShaderInstance tesseract4d;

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

      // Step T2.1：刀体美学 3.0（静态绑定 GL_TEXTURE12 64³ Noise3D）
      registerNoise3d(event, "terminus/blade/ab_blade_void", DefaultVertexFormat.NEW_ENTITY, s -> bladeVoid = s);
      registerNoise3d(event, "terminus/blade/ab_blade_hdr", DefaultVertexFormat.NEW_ENTITY, s -> bladeHdr = s);
      registerNoise3d(event, "terminus/blade/ab_blade_luminous", DefaultVertexFormat.NEW_ENTITY, s -> bladeLuminous = s);
      registerNoise3d(event, "terminus/blade/ab_blade_luminous_hdr", DefaultVertexFormat.NEW_ENTITY, s -> bladeLuminousHdr = s);
      register(event, "terminus/blade/ab_blade_shell", DefaultVertexFormat.NEW_ENTITY, s -> bladeShell = s);
      register(event, "terminus/blade/ab_blade_shell_hdr", DefaultVertexFormat.NEW_ENTITY, s -> bladeShellHdr = s);

      // Step T2.2：破碎镜界常驻奇观（静态绑定 GL_TEXTURE12 64³ Noise3D）
      registerNoise3d(event, "terminus/presence/ab_mirror_halo_body", DefaultVertexFormat.NEW_ENTITY, s -> mirrorHaloBody = s);
      registerNoise3d(event, "terminus/presence/ab_mirror_halo_hdr", DefaultVertexFormat.NEW_ENTITY, s -> mirrorHaloHdr = s);

      // Step T2.4：空间玻璃撕裂刀光 × 3D 反曲幻影刃 × 45° 菱形圣物 GUI 光环
      registerNoise3d(event, "terminus/slash/ab_slash_arc_body", DefaultVertexFormat.NEW_ENTITY, s -> slashArcBody = s);
      registerNoise3d(event, "terminus/slash/ab_slash_arc", DefaultVertexFormat.NEW_ENTITY, s -> slashArc = s);
      registerNoise3d(event, "terminus/phantom/ab_phantom_blade_body", DefaultVertexFormat.NEW_ENTITY, s -> phantomBladeBody = s);
      registerNoise3d(event, "terminus/phantom/ab_phantom_blade_hdr", DefaultVertexFormat.NEW_ENTITY, s -> phantomBladeHdr = s);
      register(event, "terminus/gui/ab_gui_halo", DefaultVertexFormat.POSITION_TEX, s -> guiHalo = s);
      register(event, "terminus/gui/ab_gui_halo_overlay", DefaultVertexFormat.POSITION_TEX, s -> guiHaloOverlay = s);

      // Step T3.1：SE 1 断空全套破界着色器（B2 区块切片 + 双输出世界切片 + B1 断面门 + B3 残影斩线 + 3D 实体剖分）
      register(event, "terminus/world/ab_world_slice_chunk", DefaultVertexFormat.BLOCK, s -> {
         worldSliceChunk = s;
         WorldSliceController.bindChunkShader(s);
      });
      registerSceneDualNoise3d(event, "terminus/dankong/ab_dankong_world_slice", s -> dankongWorldSlice = s);
      registerNoise3d(event, "terminus/dankong/ab_dankong_portal_body", DefaultVertexFormat.NEW_ENTITY, s -> dankongPortalBody = s);
      registerNoise3d(event, "terminus/dankong/ab_dankong_portal_hdr", DefaultVertexFormat.NEW_ENTITY, s -> dankongPortalHdr = s);
      registerNoise3d(event, "terminus/dankong/ab_dankong_geo_body", DefaultVertexFormat.NEW_ENTITY, s -> dankongGeoBody = s);
      registerNoise3d(event, "terminus/dankong/ab_dankong_geo_hdr", DefaultVertexFormat.NEW_ENTITY, s -> dankongGeoHdr = s);
      registerNoise3d(event, "terminus/dankong/ab_dankong_entity_body", DefaultVertexFormat.NEW_ENTITY, s -> dankongEntityBody = s);
      registerNoise3d(event, "terminus/dankong/ab_dankong_entity_hdr", DefaultVertexFormat.NEW_ENTITY, s -> dankongEntityHdr = s);

      // Step T3.2：SE 2 裂界·神威破界着色器（Stage 4 双输出真 3D 非欧奇点 + 共享 D24 奇点雕塑 + 3D 螺旋 Voronoi 实体）
      registerSceneDualNoise3d(event, "terminus/world_rift/ab_world_rift_vortex", s -> worldRiftVortex = s);
      registerNoise3d(event, "terminus/world_rift/ab_world_rift_geo_body", DefaultVertexFormat.NEW_ENTITY, s -> worldRiftGeoBody = s);
      registerNoise3d(event, "terminus/world_rift/ab_world_rift_geo_hdr", DefaultVertexFormat.NEW_ENTITY, s -> worldRiftGeoHdr = s);
      registerNoise3d(event, "terminus/world_rift/ab_world_rift_entity_body", DefaultVertexFormat.NEW_ENTITY, s -> worldRiftEntityBody = s);
      registerNoise3d(event, "terminus/world_rift/ab_world_rift_entity_hdr", DefaultVertexFormat.NEW_ENTITY, s -> worldRiftEntityHdr = s);

      // Step T3.3：SE 3 因果坍缩·时空裂痕破界着色器（真 3D 视差镜廊 + 冷靛纵瞳 + 碎镜折射 + 真皮肤潮汐吞噬）
      registerNoise3d(event, "terminus/causality/ab_causality_rift_body", DefaultVertexFormat.NEW_ENTITY, s -> causalityRiftBody = s);
      registerNoise3d(event, "terminus/causality/ab_causality_rift_hdr", DefaultVertexFormat.NEW_ENTITY, s -> causalityRiftHdr = s);
      registerNoise3d(event, "terminus/causality/ab_causality_rift_warp", DefaultVertexFormat.NEW_ENTITY, s -> causalityRiftWarp = s);
      registerNoise3d(event, "terminus/causality/ab_causality_devour_body", DefaultVertexFormat.NEW_ENTITY, s -> causalityDevourBody = s);
      registerNoise3d(event, "terminus/causality/ab_causality_devour_hdr", DefaultVertexFormat.NEW_ENTITY, s -> causalityDevourHdr = s);

      // Step T4.1：SE 4 归墟回响·因果反噬着色器
      registerNoise3d(event, "terminus/echo/ab_echo_mirror_body", DefaultVertexFormat.NEW_ENTITY, s -> echoMirrorBody = s);
      registerNoise3d(event, "terminus/echo/ab_echo_mirror_hdr", DefaultVertexFormat.NEW_ENTITY, s -> echoMirrorHdr = s);
      register(event, "terminus/echo/ab_echo_mirror_warp", DefaultVertexFormat.NEW_ENTITY, s -> echoMirrorWarp = s);
      registerNoise3d(event, "terminus/echo/ab_echo_chain_body", DefaultVertexFormat.NEW_ENTITY, s -> echoChainBody = s);
      registerNoise3d(event, "terminus/echo/ab_echo_chain_hdr", DefaultVertexFormat.NEW_ENTITY, s -> echoChainHdr = s);
      registerNoise3d(event, "terminus/echo/ab_echo_ghost_body", DefaultVertexFormat.NEW_ENTITY, s -> echoGhostBody = s);
      registerNoise3d(event, "terminus/echo/ab_echo_ghost_hdr", DefaultVertexFormat.NEW_ENTITY, s -> echoGhostHdr = s);
      registerNoise3d(event, "terminus/echo/ab_echo_slash_body", DefaultVertexFormat.NEW_ENTITY, s -> echoSlashBody = s);
      registerNoise3d(event, "terminus/echo/ab_echo_slash_hdr", DefaultVertexFormat.NEW_ENTITY, s -> echoSlashHdr = s);
      register(event, "terminus/echo/ab_echo_slash_warp", DefaultVertexFormat.NEW_ENTITY, s -> echoSlashWarp = s);

      // Step T4.2：SE 5 幻影审判·千刃星流着色器
      registerNoise3d(event, "terminus/judgement/ab_judgement_blade_body", DefaultVertexFormat.NEW_ENTITY, s -> judgementBladeBody = s);
      registerNoise3d(event, "terminus/judgement/ab_judgement_blade_hdr", DefaultVertexFormat.NEW_ENTITY, s -> judgementBladeHdr = s);
      registerNoise3d(event, "terminus/judgement/ab_judgement_geo_body", DefaultVertexFormat.NEW_ENTITY, s -> judgementGeoBody = s);
      registerNoise3d(event, "terminus/judgement/ab_judgement_geo_hdr", DefaultVertexFormat.NEW_ENTITY, s -> judgementGeoHdr = s);
      register(event, "terminus/judgement/ab_judgement_geo_warp", DefaultVertexFormat.NEW_ENTITY, s -> judgementGeoWarp = s);
      registerNoise3d(event, "terminus/judgement/ab_judgement_glass_body", DefaultVertexFormat.NEW_ENTITY, s -> judgementGlassBody = s);
      registerNoise3d(event, "terminus/judgement/ab_judgement_glass_hdr", DefaultVertexFormat.NEW_ENTITY, s -> judgementGlassHdr = s);
      registerSceneDualNoise3d(event, "terminus/judgement/ab_judgement_shatter", s -> judgementShatter = s);

      // Step T4.3：SE 6 虚无权域·万象湮灭着色器
      register(event, "terminus/void_dominion/ab_void_world_chunk", DefaultVertexFormat.BLOCK, s -> {
         voidWorldChunk = s;
         WorldSliceController.bindBlueprintChunkShader(s);
      });
      registerSceneDualNoise3d(event, "terminus/void_dominion/ab_void_dominion_scene", s -> voidDominionScene = s);
      registerNoise3d(event, "terminus/void_dominion/ab_void_monolith_body", DefaultVertexFormat.NEW_ENTITY, s -> voidMonolithBody = s);
      registerNoise3d(event, "terminus/void_dominion/ab_void_monolith_hdr", DefaultVertexFormat.NEW_ENTITY, s -> voidMonolithHdr = s);
      register(event, "terminus/void_dominion/ab_void_entity_body", DefaultVertexFormat.NEW_ENTITY, s -> voidEntityBody = s);
      register(event, "terminus/void_dominion/ab_void_entity_hdr", DefaultVertexFormat.NEW_ENTITY, s -> voidEntityHdr = s);
      register(event, "terminus/void_dominion/ab_void_redaction_body", DefaultVertexFormat.NEW_ENTITY, s -> {
         voidRedactionBody = s;
         EngineShaders.bindStaticSamplerUnit(s, "AtlasTex", GlGuard.WING_ATLAS_UNIT);
      });
      register(event, "terminus/void_dominion/ab_void_redaction_hdr", DefaultVertexFormat.NEW_ENTITY, s -> {
         voidRedactionHdr = s;
         EngineShaders.bindStaticSamplerUnit(s, "AtlasTex", GlGuard.WING_ATLAS_UNIT);
      });

      // Step T5：SA「空间破碎·万象裂隙」全套着色器（11 套 OpenGL 3.2 Core 程序）
      registerNoise3d(event, "terminus/spatial_fracture/ab_sa_geo_body", DefaultVertexFormat.NEW_ENTITY, s -> saGeoBody = s);
      registerNoise3d(event, "terminus/spatial_fracture/ab_sa_geo_hdr", DefaultVertexFormat.NEW_ENTITY, s -> saGeoHdr = s);
      register(event, "terminus/spatial_fracture/ab_sa_geo_warp", DefaultVertexFormat.NEW_ENTITY, s -> saGeoWarp = s);
      registerSceneDualNoise3d(event, "terminus/spatial_fracture/ab_sa_sky_fracture", s -> saSkyFracture = s);
      registerSceneDualNoise3d(event, "terminus/spatial_fracture/ab_sa_world_shatter", s -> saWorldShatter = s);
      registerSceneDualNoise3d(event, "terminus/spatial_fracture/ab_sa_act1_mirrors", s -> saAct1Mirrors = s);
      registerSceneDualNoise3d(event, "terminus/spatial_fracture/ab_sa_act2_starcore", s -> saAct2StarCore = s);
      registerSceneDualNoise3d(event, "terminus/spatial_fracture/ab_sa_act3_blueprint", s -> saAct3Blueprint = s);
      registerSceneDualNoise3d(event, "terminus/spatial_fracture/ab_sa_act4_zero", s -> saAct4Zero = s);
      registerSceneDualNoise3d(event, "terminus/spatial_fracture/ab_sa_act5_supernova", s -> saAct5Supernova = s);
      register(event, "terminus/spatial_fracture/ab_sa_cinematic_composite", DefaultVertexFormat.POSITION, s -> saCinematicComposite = s);

      // Step T5.5：四维超立方体真维度（双输出 MRT + Noise3D + GL_TEXTURE15 冻结世界切片快照）
      registerSceneDualNoise3d(event, "terminus/tesseract/ab_tesseract_4d", s -> {
         tesseract4d = s;
         EngineShaders.bindStaticSamplerUnit(s, "WorldSnapshotTex", GlGuard.WORLD_CAPTURE_UNIT);
      });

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

   public static boolean bladeReady() {
      return bladeVoid != null && bladeHdr != null && bladeLuminous != null && bladeLuminousHdr != null;
   }

   public static boolean bladeShellReady() {
      return bladeShell != null && bladeShellHdr != null;
   }

   public static boolean presenceReady() {
      return mirrorHaloBody != null && mirrorHaloHdr != null;
   }

   public static boolean slashReady() {
      return slashArcBody != null && slashArc != null;
   }

   public static boolean phantomBladeReady() {
      return phantomBladeBody != null && phantomBladeHdr != null;
   }

   public static boolean guiHaloReady() {
      return guiHalo != null && guiHaloOverlay != null;
   }

   public static boolean dankongPortalReady() {
      return dankongPortalBody != null && dankongPortalHdr != null;
   }

   public static boolean dankongWorldSliceReady() {
      return dankongWorldSlice != null && EngineShaders.hasSceneDualEmit(dankongWorldSlice);
   }

   public static boolean dankongReady() {
      return dankongPortalBody != null
         && dankongPortalHdr != null
         && dankongGeoBody != null
         && dankongGeoHdr != null
         && dankongEntityBody != null
         && dankongEntityHdr != null;
   }

   public static boolean worldRiftVortexReady() {
      return worldRiftVortex != null && EngineShaders.hasSceneDualEmit(worldRiftVortex);
   }

   public static boolean worldRiftReady() {
      return worldRiftGeoBody != null
         && worldRiftGeoHdr != null
         && worldRiftEntityBody != null
         && worldRiftEntityHdr != null;
   }

   public static boolean causalityReady() {
      return causalityRiftBody != null
         && causalityRiftHdr != null
         && causalityDevourBody != null
         && causalityDevourHdr != null;
   }

   public static boolean causalityWarpReady() {
      return causalityRiftWarp != null;
   }

   public static boolean echoReady() {
      return echoMirrorBody != null
         && echoMirrorHdr != null
         && echoChainBody != null
         && echoChainHdr != null
         && echoGhostBody != null
         && echoGhostHdr != null
         && echoSlashBody != null
         && echoSlashHdr != null;
   }

   public static boolean echoWarpReady() {
      return echoMirrorWarp != null && echoSlashWarp != null;
   }

   public static boolean judgementReady() {
      return judgementBladeBody != null
         && judgementBladeHdr != null
         && judgementGeoBody != null
         && judgementGeoHdr != null
         && judgementGlassBody != null
         && judgementGlassHdr != null;
   }

   public static boolean judgementWarpReady() {
      return judgementGeoWarp != null;
   }

   public static boolean judgementShatterReady() {
      return judgementShatter != null && EngineShaders.hasSceneDualEmit(judgementShatter);
   }

   public static boolean voidDominionSceneReady() {
      return voidDominionScene != null && EngineShaders.hasSceneDualEmit(voidDominionScene);
   }

   public static boolean voidDominionReady() {
      return voidDominionSceneReady()
         && voidMonolithBody != null
         && voidMonolithHdr != null
         && voidEntityBody != null
         && voidEntityHdr != null
         && voidRedactionBody != null
         && voidRedactionHdr != null;
   }

   public static boolean spatialGeoReady() {
      return saGeoBody != null && saGeoHdr != null;
   }

   public static boolean spatialWarpReady() {
      return saGeoWarp != null;
   }

   public static boolean spatialSkyReady() {
      return saSkyFracture != null && EngineShaders.hasSceneDualEmit(saSkyFracture);
   }

   public static boolean spatialWorldShatterReady() {
      return saWorldShatter != null && EngineShaders.hasSceneDualEmit(saWorldShatter);
   }

   public static boolean spatialCutsceneReady() {
      return saAct1Mirrors != null && EngineShaders.hasSceneDualEmit(saAct1Mirrors)
         && saAct2StarCore != null && EngineShaders.hasSceneDualEmit(saAct2StarCore)
         && saAct3Blueprint != null && EngineShaders.hasSceneDualEmit(saAct3Blueprint)
         && saAct4Zero != null && EngineShaders.hasSceneDualEmit(saAct4Zero)
         && saAct5Supernova != null && EngineShaders.hasSceneDualEmit(saAct5Supernova);
   }

   public static boolean spatialCompositeReady() {
      return saCinematicComposite != null;
   }

   public static boolean tesseract4dReady() {
      return tesseract4d != null && EngineShaders.hasSceneDualEmit(tesseract4d);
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
