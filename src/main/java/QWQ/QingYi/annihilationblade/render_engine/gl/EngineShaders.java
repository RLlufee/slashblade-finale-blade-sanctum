package QWQ.QingYi.annihilationblade.render_engine.gl;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.particles.TboShaders;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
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
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.capture.ProceduralAssets;
/**
 * 星穹引擎（Stellaris Engine）着色器注册与 MRT 校验中心（Step 1.6 升级版）。
 * <p>
 * <ul>
 *   <li>新增 GPU 距离场烘焙 {@code st_rune_cache} 与 3D 物理圆管浮雕 {@code st_relief}（2 附件 MRT）；</li>
 *   <li>支持双输出 {@code SCENE} 着色器（{@code outColor + outEmit}）自动识别与绑定，打通阶段 4 HDR 泛光与星芒链路；</li>
 *   <li>若老显卡触发 {@code glLinkProgram} 重绑 MRT 槽位，自动经反射调用 {@code ShaderInstance#updateLocations} 同步刷新全部 uniform 与 sampler 位置，彻底杜绝老驱动黑屏。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, bus = Bus.MOD, value = Dist.CLIENT)
public final class EngineShaders {
   @Nullable public static ShaderInstance sceneIngest;
   @Nullable public static ShaderInstance geometry;
   @Nullable public static ShaderInstance runeCache;
   @Nullable public static ShaderInstance relief;
   @Nullable public static ShaderInstance bloomDown;
   @Nullable public static ShaderInstance bloomUp;
   @Nullable public static ShaderInstance anamorphic;
   @Nullable public static ShaderInstance godRays;
   @Nullable public static ShaderInstance exposure;
   @Nullable public static ShaderInstance composite;
   @Nullable public static ShaderInstance particle;
   @Nullable public static ShaderInstance blackHole;
   @Nullable public static ShaderInstance capture;
   @Nullable public static ShaderInstance bladeCosmic;
   @Nullable public static ShaderInstance bladeLuminous;
   @Nullable public static ShaderInstance bladeHdr;
   @Nullable public static ShaderInstance bladeShell;
   @Nullable public static ShaderInstance bladeShellHdr;
   @Nullable public static ShaderInstance warpArc;
   @Nullable public static ShaderInstance warpArcBody;
   @Nullable public static ShaderInstance warpApply;
   @Nullable public static ShaderInstance armillaryBody;
   @Nullable public static ShaderInstance armillaryWing;
   @Nullable public static ShaderInstance handComposite;
   @Nullable public static ShaderInstance guiHalo;
   @Nullable public static ShaderInstance guiHaloOverlay;
   @Nullable public static ShaderInstance starSeaVeilVol;
   @Nullable public static ShaderInstance starSeaVeilResolveBody;
   @Nullable public static ShaderInstance starSeaVeilResolveHdr;
   @Nullable public static ShaderInstance starSeaVeilWarp;
   @Nullable public static ShaderInstance starSeaVeilRelight;
   @Nullable public static ShaderInstance starSeaSkeleton;
   @Nullable public static ShaderInstance starSeaSwordBody;
   @Nullable public static ShaderInstance starSeaSwordHdr;
   @Nullable public static ShaderInstance entityShatterBody;
   @Nullable public static ShaderInstance entityShatterHdr;
   @Nullable public static ShaderInstance entropyHudBody;
   @Nullable public static ShaderInstance entropyHudHdr;
   @Nullable public static ShaderInstance heatDeathBubble;
   @Nullable public static ShaderInstance heatDeathCoreBody;
   @Nullable public static ShaderInstance heatDeathCoreHdr;
   @Nullable public static ShaderInstance stringCut;
   @Nullable public static ShaderInstance stringRiftBody;
   @Nullable public static ShaderInstance stringRiftHdr;
   @Nullable public static ShaderInstance stringRiftWarp;
   @Nullable public static ShaderInstance stringScarBody;
   @Nullable public static ShaderInstance stringScarHdr;
   @Nullable public static ShaderInstance stringModulate;
   @Nullable public static ShaderInstance celestialDome;
   @Nullable public static ShaderInstance gammaTelemetry;
   @Nullable public static ShaderInstance gammaPrecursorBody;
   @Nullable public static ShaderInstance gammaPrecursorHdr;
   @Nullable public static ShaderInstance gammaBeamWarp;
   @Nullable public static ShaderInstance gammaBeamCoreBody;
   @Nullable public static ShaderInstance gammaBeamCoreHdr;
   @Nullable public static ShaderInstance gammaBeamFxBody;
   @Nullable public static ShaderInstance gammaBeamFxHdr;
   @Nullable public static ShaderInstance lightning;
   @Nullable public static ShaderInstance gammaDustBody;
   @Nullable public static ShaderInstance gammaDustHdr;
   @Nullable public static ShaderInstance craterAbyssBody;
   @Nullable public static ShaderInstance craterAbyssHdr;
   @Nullable public static ShaderInstance curvatureCaustic;
   @Nullable public static ShaderInstance curvatureDomain;
   @Nullable public static ShaderInstance curvatureRingBody;
   @Nullable public static ShaderInstance curvatureRingHdr;
   @Nullable public static ShaderInstance curvatureFunnelBody;
   @Nullable public static ShaderInstance curvatureFunnelHdr;
   @Nullable public static ShaderInstance curvatureCageBody;
   @Nullable public static ShaderInstance curvatureCageHdr;
   @Nullable public static ShaderInstance curvatureGhost;
   @Nullable public static ShaderInstance temporalGhost;
   @Nullable public static ShaderInstance curvatureWormhole;
   @Nullable public static ShaderInstance curvatureShockwaveBody;
   @Nullable public static ShaderInstance curvatureShockwaveHdr;
   @Nullable public static ShaderInstance verletStep;
   @Nullable public static ShaderInstance verletApply;
   @Nullable public static ShaderInstance cloudsHoleTrace;
   @Nullable public static ShaderInstance cloudsHoleComposite;
   @Nullable public static ShaderInstance vacuumDomain;
   @Nullable public static ShaderInstance vacuumBubbleBody;
   @Nullable public static ShaderInstance vacuumBubbleHdr;
   @Nullable public static ShaderInstance vacuumAurora;
   @Nullable public static ShaderInstance starSpearWarp;
   @Nullable public static ShaderInstance starSpearBody;
   @Nullable public static ShaderInstance starSpearHdr;
   @Nullable public static ShaderInstance skyLut;
   @Nullable public static ShaderInstance cinematicS1;
   @Nullable public static ShaderInstance cinematicS2;
   @Nullable public static ShaderInstance cinematicSanctum;
   @Nullable public static ShaderInstance cinematicS3;
   @Nullable public static ShaderInstance cinematicGodRays;
   @Nullable public static ShaderInstance cinematicComposite;
   @Nullable public static ShaderInstance liquidGlassBlur;
   @Nullable public static ShaderInstance tooltipBlackHole;
   @Nullable public static ShaderInstance tooltipArmillary;
   @Nullable public static ShaderInstance tooltipTheater;
   @Nullable public static ShaderInstance tooltipSlice;
   @Nullable public static ShaderInstance tooltipCurvature;
   @Nullable public static ShaderInstance tooltipEntropy;
   @Nullable public static ShaderInstance tooltipGamma;
   @Nullable public static ShaderInstance tooltipVacuum;
   @Nullable public static ShaderInstance tooltipOverlay;
   @Nullable public static ShaderInstance liquidGlass;
   @Nullable public static ShaderInstance debugHeavyMrt;
   @Nullable public static ShaderInstance debugScene;

   private static final Set<ShaderInstance> SCENE_DUAL_EMIT = Collections.newSetFromMap(new IdentityHashMap<>());

   private static int failures;
   private static boolean mrtVerified;
   private static boolean blackHoleMrtVerified;
   private static boolean reliefMrtVerified;
   private static boolean veilMrtVerified;
   private static String mrtDiagnostic = "unverified";
   private static String blackHoleDiagnostic = "unverified";
   private static String reliefDiagnostic = "unverified";
   private static String veilDiagnostic = "unverified";
   private static Method cachedUpdateLocations;
   private static boolean updateLocationsLookedUp;

   private EngineShaders() {
   }

   @SubscribeEvent
   public static void onRegisterShaders(RegisterShadersEvent event) {
      failures = 0;
      mrtVerified = false;
      blackHoleMrtVerified = false;
      reliefMrtVerified = false;
      veilMrtVerified = false;
      mrtDiagnostic = "pending";
      blackHoleDiagnostic = "pending";
      reliefDiagnostic = "pending";
      veilDiagnostic = "pending";
      SCENE_DUAL_EMIT.clear();

      register(event, "stellaris/core/st_scene_ingest", DefaultVertexFormat.POSITION, s -> sceneIngest = s);
      register(event, "stellaris/core/st_geometry", DefaultVertexFormat.POSITION_COLOR_TEX, s -> geometry = s);
      register(event, "stellaris/core/st_rune_cache", DefaultVertexFormat.POSITION, s -> runeCache = s);
      register(event, "stellaris/core/st_relief", DefaultVertexFormat.POSITION, s -> {
         relief = s;
         if (s != null) {
            String[] diag = new String[1];
            reliefMrtVerified = verifyTwoAttachmentMrt(s, "outColor", "outAux", diag);
            reliefDiagnostic = diag[0];
         } else {
            reliefDiagnostic = "compile_failed";
         }
      });
      register(event, "stellaris/core/st_bloom_down", DefaultVertexFormat.POSITION, s -> bloomDown = s);
      register(event, "stellaris/core/st_bloom_up", DefaultVertexFormat.POSITION, s -> bloomUp = s);
      register(event, "stellaris/core/st_anamorphic", DefaultVertexFormat.POSITION, s -> anamorphic = s);
      register(event, "stellaris/core/st_godrays", DefaultVertexFormat.POSITION, s -> godRays = s);
      register(event, "stellaris/core/st_exposure", DefaultVertexFormat.POSITION, s -> exposure = s);
      register(event, "stellaris/core/st_composite", DefaultVertexFormat.POSITION, s -> composite = s);
      register(event, "stellaris/core/st_particle", DefaultVertexFormat.POSITION_COLOR_TEX, s -> particle = s);
      register(event, "stellaris/core/st_capture", DefaultVertexFormat.BLOCK, s -> capture = s);
      register(event, "stellaris/blade/st_blade_cosmic", DefaultVertexFormat.NEW_ENTITY, s -> {
         bladeCosmic = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/blade/st_blade_luminous", DefaultVertexFormat.NEW_ENTITY, s -> {
         bladeLuminous = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/blade/st_blade_hdr", DefaultVertexFormat.NEW_ENTITY, s -> {
         bladeHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/blade/st_blade_shell", DefaultVertexFormat.NEW_ENTITY, s -> bladeShell = s);
      register(event, "stellaris/blade/st_blade_shell_hdr", DefaultVertexFormat.NEW_ENTITY, s -> bladeShellHdr = s);
      register(event, "stellaris/blade/st_warp_arc", DefaultVertexFormat.POSITION_COLOR_TEX, s -> warpArc = s);
      register(event, "stellaris/blade/st_warp_arc_body", DefaultVertexFormat.POSITION_COLOR_TEX, s -> warpArcBody = s);
      register(event, "stellaris/core/st_warp_apply", DefaultVertexFormat.POSITION, s -> warpApply = s);
      register(event, "stellaris/blade/st_armillary_body", DefaultVertexFormat.NEW_ENTITY, s -> armillaryBody = s);
      register(event, "stellaris/blade/st_armillary_wing", DefaultVertexFormat.NEW_ENTITY, s -> armillaryWing = s);
      register(event, "stellaris/core/st_hand_composite", DefaultVertexFormat.POSITION, s -> handComposite = s);
      register(event, "stellaris/blade/st_gui_halo", DefaultVertexFormat.POSITION_TEX, s -> guiHalo = s);
      register(event, "stellaris/blade/st_gui_halo_overlay", DefaultVertexFormat.POSITION_TEX, s -> guiHaloOverlay = s);
      register(event, "stellaris/fx/star_sea/st_star_sea_veil_vol", DefaultVertexFormat.NEW_ENTITY, s -> {
         starSeaVeilVol = s;
         if (s != null) {
            String[] diag = new String[1];
            veilMrtVerified = verifyTwoAttachmentMrt(s, "outEmit", "outMeta", diag);
            veilDiagnostic = diag[0];
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
         } else {
            veilDiagnostic = "compile_failed";
         }
      });
      register(event, "stellaris/fx/star_sea/st_star_sea_veil_resolve_body", DefaultVertexFormat.POSITION, s -> starSeaVeilResolveBody = s);
      register(event, "stellaris/fx/star_sea/st_star_sea_veil_resolve_hdr", DefaultVertexFormat.POSITION, s -> starSeaVeilResolveHdr = s);
      register(event, "stellaris/fx/star_sea/st_star_sea_veil_warp", DefaultVertexFormat.NEW_ENTITY, s -> {
         starSeaVeilWarp = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/star_sea/st_star_sea_veil_relight", DefaultVertexFormat.POSITION, s -> {
         starSeaVeilRelight = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
         }
      });
      register(event, "stellaris/fx/star_sea/st_star_sea_skeleton", DefaultVertexFormat.POSITION_COLOR_TEX, s -> starSeaSkeleton = s);
      register(event, "stellaris/fx/star_sea/st_star_sea_sword_body", DefaultVertexFormat.NEW_ENTITY, s -> {
         starSeaSwordBody = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/star_sea/st_star_sea_sword_hdr", DefaultVertexFormat.NEW_ENTITY, s -> {
         starSeaSwordHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/star_sea/st_entity_shatter_body", DefaultVertexFormat.NEW_ENTITY, s -> {
         entityShatterBody = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/star_sea/st_entity_shatter_hdr", DefaultVertexFormat.NEW_ENTITY, s -> {
         entityShatterHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/entropy/st_entropy_hud_body", DefaultVertexFormat.NEW_ENTITY, s -> entropyHudBody = s);
      register(event, "stellaris/fx/entropy/st_entropy_hud_hdr", DefaultVertexFormat.NEW_ENTITY, s -> entropyHudHdr = s);
      register(event, "stellaris/fx/entropy/st_heat_death_bubble", DefaultVertexFormat.POSITION, s -> {
         heatDeathBubble = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
      register(event, "stellaris/fx/entropy/st_heat_death_core_body", DefaultVertexFormat.NEW_ENTITY, s -> heatDeathCoreBody = s);
      register(event, "stellaris/fx/entropy/st_heat_death_core_hdr", DefaultVertexFormat.NEW_ENTITY, s -> heatDeathCoreHdr = s);
      register(event, "stellaris/fx/string/st_string_cut", DefaultVertexFormat.POSITION, s -> {
         stringCut = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
      registerNoise3d(event, "stellaris/fx/string/st_string_rift_body", DefaultVertexFormat.NEW_ENTITY, s -> stringRiftBody = s);
      registerNoise3d(event, "stellaris/fx/string/st_string_rift_hdr", DefaultVertexFormat.NEW_ENTITY, s -> stringRiftHdr = s);
      registerNoise3d(event, "stellaris/fx/string/st_string_rift_warp", DefaultVertexFormat.NEW_ENTITY, s -> stringRiftWarp = s);
      registerNoise3d(event, "stellaris/fx/string/st_string_scar_body", DefaultVertexFormat.POSITION, s -> stringScarBody = s);
      registerNoise3d(event, "stellaris/fx/string/st_string_scar_hdr", DefaultVertexFormat.POSITION, s -> stringScarHdr = s);
      registerNoise3d(event, "stellaris/fx/string/st_string_modulate", DefaultVertexFormat.POSITION, s -> stringModulate = s);
      register(event, "stellaris/fx/string/st_celestial_dome", DefaultVertexFormat.POSITION, s -> {
         celestialDome = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
      register(event, "stellaris/fx/gamma/st_gamma_telemetry", DefaultVertexFormat.POSITION, s -> {
         gammaTelemetry = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
         }
      });
      register(event, "stellaris/fx/gamma/st_gamma_precursor_body", DefaultVertexFormat.NEW_ENTITY, s -> gammaPrecursorBody = s);
      register(event, "stellaris/fx/gamma/st_gamma_precursor_hdr", DefaultVertexFormat.NEW_ENTITY, s -> gammaPrecursorHdr = s);
      register(event, "stellaris/fx/gamma/st_gamma_beam_warp", DefaultVertexFormat.NEW_ENTITY, s -> {
         gammaBeamWarp = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/gamma/st_gamma_beam_core_body", DefaultVertexFormat.NEW_ENTITY, s -> {
         gammaBeamCoreBody = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/gamma/st_gamma_beam_core_hdr", DefaultVertexFormat.NEW_ENTITY, s -> {
         gammaBeamCoreHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/gamma/st_gamma_beam_fx_body", DefaultVertexFormat.NEW_ENTITY, s -> {
         gammaBeamFxBody = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/gamma/st_gamma_beam_fx_hdr", DefaultVertexFormat.NEW_ENTITY, s -> {
         gammaBeamFxHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/gamma/st_lightning", DefaultVertexFormat.POSITION, s -> lightning = s);
      register(event, "stellaris/fx/gamma/st_gamma_dust_body", DefaultVertexFormat.POSITION, s -> {
         gammaDustBody = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/gamma/st_gamma_dust_hdr", DefaultVertexFormat.POSITION, s -> {
         gammaDustHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/gamma/st_crater_abyss_body", DefaultVertexFormat.POSITION, s -> {
         craterAbyssBody = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/gamma/st_crater_abyss_hdr", DefaultVertexFormat.POSITION, s -> {
         craterAbyssHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/curvature/st_curvature_caustic", DefaultVertexFormat.POSITION, s -> {
         curvatureCaustic = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/curvature/st_curvature_domain", DefaultVertexFormat.POSITION, s -> {
         curvatureDomain = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
      register(event, "stellaris/fx/curvature/st_curvature_ring_body", DefaultVertexFormat.NEW_ENTITY, s -> curvatureRingBody = s);
      register(event, "stellaris/fx/curvature/st_curvature_ring_hdr", DefaultVertexFormat.NEW_ENTITY, s -> curvatureRingHdr = s);
      register(event, "stellaris/fx/curvature/st_curvature_funnel_body", DefaultVertexFormat.POSITION, s -> {
         curvatureFunnelBody = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/curvature/st_curvature_funnel_hdr", DefaultVertexFormat.POSITION, s -> {
         curvatureFunnelHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/curvature/st_curvature_cage_body", DefaultVertexFormat.NEW_ENTITY, s -> curvatureCageBody = s);
      register(event, "stellaris/fx/curvature/st_curvature_cage_hdr", DefaultVertexFormat.NEW_ENTITY, s -> curvatureCageHdr = s);
      register(event, "stellaris/fx/curvature/st_curvature_ghost", DefaultVertexFormat.NEW_ENTITY, s -> {
         curvatureGhost = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/core/st_temporal_ghost", DefaultVertexFormat.POSITION, s -> temporalGhost = s);
      register(event, "stellaris/fx/curvature/st_curvature_wormhole", DefaultVertexFormat.POSITION, s -> {
         curvatureWormhole = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
      register(event, "stellaris/fx/curvature/st_curvature_shockwave_body", DefaultVertexFormat.NEW_ENTITY, s -> {
         curvatureShockwaveBody = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/curvature/st_curvature_shockwave_hdr", DefaultVertexFormat.NEW_ENTITY, s -> {
         curvatureShockwaveHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/core/st_verlet_step", DefaultVertexFormat.POSITION, s -> verletStep = s);
      register(event, "stellaris/core/st_verlet_apply", DefaultVertexFormat.POSITION, s -> {
         verletApply = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
         }
      });
      register(event, "stellaris/fx/vacuum/st_clouds_hole_trace", DefaultVertexFormat.POSITION, s -> {
         cloudsHoleTrace = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/vacuum/st_clouds_hole_composite", DefaultVertexFormat.POSITION, s -> {
         cloudsHoleComposite = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
         }
      });
      register(event, "stellaris/fx/vacuum/st_vacuum_domain", DefaultVertexFormat.POSITION, s -> {
         vacuumDomain = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
      register(event, "stellaris/fx/vacuum/st_vacuum_bubble_body", DefaultVertexFormat.NEW_ENTITY, s -> {
         vacuumBubbleBody = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/vacuum/st_vacuum_bubble_hdr", DefaultVertexFormat.NEW_ENTITY, s -> {
         vacuumBubbleHdr = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/fx/vacuum/st_vacuum_aurora", DefaultVertexFormat.POSITION, s -> {
         vacuumAurora = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
      registerNoise3d(event, "stellaris/fx/star_sea/st_star_spear_warp", DefaultVertexFormat.NEW_ENTITY, s -> starSpearWarp = s);
      registerNoise3d(event, "stellaris/fx/star_sea/st_star_spear_body", DefaultVertexFormat.NEW_ENTITY, s -> starSpearBody = s);
      registerNoise3d(event, "stellaris/fx/star_sea/st_star_spear_hdr", DefaultVertexFormat.NEW_ENTITY, s -> starSpearHdr = s);
      register(event, "stellaris/cinematic/st_sky_lut", DefaultVertexFormat.POSITION, s -> skyLut = s);
      registerSceneDualNoise3d(event, "stellaris/cinematic/st_cinematic_s1", s -> cinematicS1 = s);
      registerSceneDualNoise3d(event, "stellaris/cinematic/st_cinematic_s2", s -> cinematicS2 = s);
      registerSceneDualNoise3d(event, "stellaris/cinematic/st_cinematic_sanctum", s -> cinematicSanctum = s);
      registerSceneDualNoise3d(event, "stellaris/cinematic/st_cinematic_s3", s -> cinematicS3 = s);
      register(event, "stellaris/cinematic/st_cinematic_godrays", DefaultVertexFormat.POSITION, s -> cinematicGodRays = s);
      register(event, "stellaris/cinematic/st_cinematic_composite", DefaultVertexFormat.POSITION, s -> cinematicComposite = s);
      register(event, "stellaris/tooltip/st_liquid_glass_blur", DefaultVertexFormat.POSITION, s -> liquidGlassBlur = s);
      register(event, "stellaris/tooltip/st_tooltip_blackhole", DefaultVertexFormat.POSITION, s -> {
         tooltipBlackHole = s;
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
      register(event, "stellaris/tooltip/st_tooltip_armillary", DefaultVertexFormat.POSITION, s -> tooltipArmillary = s);
      register(event, "stellaris/tooltip/st_tooltip_theater", DefaultVertexFormat.POSITION, s -> tooltipTheater = s);
      register(event, "stellaris/tooltip/st_tooltip_slice", DefaultVertexFormat.POSITION, s -> tooltipSlice = s);
      registerNoise3d(event, "stellaris/tooltip/st_tooltip_curvature", DefaultVertexFormat.POSITION, s -> tooltipCurvature = s);
      registerNoise3d(event, "stellaris/tooltip/st_tooltip_entropy", DefaultVertexFormat.POSITION, s -> tooltipEntropy = s);
      registerNoise3d(event, "stellaris/tooltip/st_tooltip_gamma", DefaultVertexFormat.POSITION, s -> tooltipGamma = s);
      registerNoise3d(event, "stellaris/tooltip/st_tooltip_vacuum", DefaultVertexFormat.POSITION, s -> tooltipVacuum = s);
      register(event, "stellaris/tooltip/st_tooltip_overlay", DefaultVertexFormat.POSITION, s -> tooltipOverlay = s);
      register(event, "stellaris/tooltip/st_liquid_glass", DefaultVertexFormat.POSITION, s -> liquidGlass = s);
      register(event, "stellaris/fx/vacuum/st_blackhole", DefaultVertexFormat.POSITION, s -> {
         blackHole = s;
         if (s != null) {
            String[] diag = new String[1];
            blackHoleMrtVerified = verifyThreeAttachmentMrt(s, diag);
            blackHoleDiagnostic = diag[0];
         } else {
            blackHoleDiagnostic = "compile_failed";
         }
      });
      register(event, "stellaris/debug/st_debug_heavy_mrt", DefaultVertexFormat.POSITION, s -> {
         debugHeavyMrt = s;
         if (s != null) {
            verifyMrtBindings(s);
         } else {
            mrtDiagnostic = "compile_failed";
         }
      });
      register(event, "stellaris/debug/st_debug_scene", DefaultVertexFormat.POSITION, s -> {
         debugScene = s;
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
         }
      });

      TboShaders.INSTANCE.onResourceReload(event.getResourceProvider());
      for (java.util.function.Consumer<net.minecraft.server.packs.resources.ResourceProvider> listener : RELOAD_LISTENERS) {
         listener.accept(event.getResourceProvider());
      }
      ProceduralAssets.INSTANCE.startBackgroundBake();
      EnginePipeline.INSTANCE.onShadersReloaded();
      if (failures == 0) {
         Annihilationblade.LOGGER.info("[Stellaris Engine] All core shaders + 2 TBO instanced shaders queued for registration.");
      }
   }

   private static final java.util.List<java.util.function.Consumer<net.minecraft.server.packs.resources.ResourceProvider>> RELOAD_LISTENERS =
      new java.util.concurrent.CopyOnWriteArrayList<>();

   public static void registerReloadListener(java.util.function.Consumer<net.minecraft.server.packs.resources.ResourceProvider> listener) {
      if (listener != null) {
         RELOAD_LISTENERS.add(listener);
      }
   }

   /**
    * 链接期静态写入自定义高槽位采样器单元号（例如 {@code Noise3D = 12}）。
    * <p>
    * 原版 {@code RenderType} 的 {@code TexturingStateShard#setupState} 先于 {@code ShaderInstance#apply()} 执行，
    * 静态固化后即可在 {@code setupState} 中只做纹理绑定而无需触发额外 {@code glUseProgram}。
    */
   public static void bindStaticSamplerUnit(@Nullable ShaderInstance shader, String uniformName, int textureUnit) {
      if (shader == null) {
         return;
      }
      int program = shader.getId();
      if (program <= 0) {
         return;
      }
      int loc = GL20.glGetUniformLocation(program, uniformName);
      if (loc < 0) {
         return;
      }
      int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
      try {
         GL20.glUseProgram(program);
         GL20.glUniform1i(loc, textureUnit);
      } finally {
         GL20.glUseProgram(prevProgram);
      }
   }

   private static void registerNoise3d(RegisterShadersEvent event, String name, VertexFormat format, Consumer<ShaderInstance> sink) {
      register(event, name, format, s -> {
         sink.accept(s);
         bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
      });
   }

   private static void registerSceneDualNoise3d(RegisterShadersEvent event, String name, Consumer<ShaderInstance> sink) {
      register(event, name, DefaultVertexFormat.POSITION, s -> {
         sink.accept(s);
         if (s != null) {
            registerSceneDualEmitIfPresent(s);
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
         }
      });
   }

   private static void register(RegisterShadersEvent event, String name, VertexFormat format, Consumer<ShaderInstance> sink) {
      try {
         event.registerShader(
            new ShaderInstance(event.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, name), format),
            sink
         );
      } catch (IOException | RuntimeException exception) {
         failures++;
         sink.accept(null);
         Annihilationblade.LOGGER.error("[Stellaris Engine] Failed to load shader {}: {}", name, exception.toString());
      }
   }

   /** 检测并验证 SCENE Pass 着色器是否声明了双输出（outColor=0, outEmit=1）。 */
   public static boolean registerSceneDualEmitIfPresent(@Nullable ShaderInstance shader) {
      if (shader == null) {
         return false;
      }
      int program = shader.getId();
      if (GL30.glGetFragDataLocation(program, "outEmit") < 0 && GL30.glGetFragDataLocation(program, "outColor") < 0) {
         return false;
      }
      if (verifyTwoAttachmentMrt(shader, "outColor", "outEmit", null)) {
         SCENE_DUAL_EMIT.add(shader);
         return true;
      }
      return false;
   }

   /** 返回该 SCENE 着色器是否启用了双附件输出（outColor + outEmit）。 */
   public static boolean hasSceneDualEmit(@Nullable ShaderInstance shader) {
      return shader != null && SCENE_DUAL_EMIT.contains(shader);
   }

   /** 校验 3 附件重型 MRT 着色器（0=outColor, 1=outAux, 2=outEmissive），老驱动重链时同步刷新 uniform location。 */
   public static boolean verifyMrtBindings(ShaderInstance shader) {
      String[] diag = new String[1];
      boolean ok = verifyThreeAttachmentMrt(shader, diag);
      mrtVerified = ok;
      mrtDiagnostic = diag[0];
      return ok;
   }

   public static boolean verifyThreeAttachmentMrt(@Nullable ShaderInstance shader, String[] diagOut) {
      if (shader == null) {
         diagOut[0] = "shader_null";
         return false;
      }
      int program = shader.getId();
      int loc0 = GL30.glGetFragDataLocation(program, "outColor");
      int loc1 = GL30.glGetFragDataLocation(program, "outAux");
      int loc2 = GL30.glGetFragDataLocation(program, "outEmissive");

      if (loc0 == 0 && loc1 == 1 && loc2 == 2) {
         diagOut[0] = "OK(0/1/2 explicit)";
         return true;
      }

      GL30.glBindFragDataLocation(program, 0, "outColor");
      GL30.glBindFragDataLocation(program, 1, "outAux");
      GL30.glBindFragDataLocation(program, 2, "outEmissive");
      GL20.glLinkProgram(program);
      int linkOk = GL20.glGetProgrami(program, GL20.GL_LINK_STATUS);
      loc0 = GL30.glGetFragDataLocation(program, "outColor");
      loc1 = GL30.glGetFragDataLocation(program, "outAux");
      loc2 = GL30.glGetFragDataLocation(program, "outEmissive");
      if (linkOk != 0 && loc0 == 0 && loc1 == 1 && loc2 == 2 && refreshShaderLocations(shader)) {
         diagOut[0] = "OK(0/1/2 rebound+synced)";
         Annihilationblade.LOGGER.warn("[Stellaris Engine] MRT bindings rebound & uniform locations synced on {}.", shader.getName());
         return true;
      }

      diagOut[0] = "FAIL(" + loc0 + "/" + loc1 + "/" + loc2 + ",link=" + linkOk + ")";
      Annihilationblade.LOGGER.error("[Stellaris Engine] MRT binding verification failed on {}: {}", shader.getName(), diagOut[0]);
      return false;
   }

   /** 校验 2 附件 MRT 着色器（用于 st_relief、st_star_sea_veil_vol 与双输出 SCENE Pass），重链时同步刷新 uniform location。 */
   public static boolean verifyTwoAttachmentMrt(ShaderInstance shader, String name0, String name1, @Nullable String[] diagOut) {
      int program = shader.getId();
      int loc0 = GL30.glGetFragDataLocation(program, name0);
      int loc1 = GL30.glGetFragDataLocation(program, name1);
      if (loc0 == 0 && loc1 == 1) {
         if (diagOut != null && diagOut.length > 0) {
            diagOut[0] = "OK(0/1 explicit)";
         }
         return true;
      }
      GL30.glBindFragDataLocation(program, 0, name0);
      GL30.glBindFragDataLocation(program, 1, name1);
      GL20.glLinkProgram(program);
      int linkOk = GL20.glGetProgrami(program, GL20.GL_LINK_STATUS);
      loc0 = GL30.glGetFragDataLocation(program, name0);
      loc1 = GL30.glGetFragDataLocation(program, name1);
      if (linkOk != 0 && loc0 == 0 && loc1 == 1 && refreshShaderLocations(shader)) {
         if (diagOut != null && diagOut.length > 0) {
            diagOut[0] = "OK(0/1 rebound+synced)";
         }
         return true;
      }
      if (diagOut != null && diagOut.length > 0) {
         diagOut[0] = "FAIL(" + loc0 + "/" + loc1 + ",link=" + linkOk + ")";
      }
      Annihilationblade.LOGGER.error("[Stellaris Engine] 2-attachment MRT verification failed on {} ({}/{}): loc={}/{}", shader.getName(), name0, name1, loc0, loc1);
      return false;
   }

   /** 反射触发 Mojang {@code ShaderInstance#updateLocations()}（兼容官方名与 1.20.1 SRG 名 {@code m_173366_}）。 */
   public static boolean refreshShaderLocations(ShaderInstance shader) {
      if (!updateLocationsLookedUp) {
         updateLocationsLookedUp = true;
         for (String name : new String[]{"updateLocations", "m_173366_"}) {
            try {
               Method m = ShaderInstance.class.getDeclaredMethod(name);
               m.setAccessible(true);
               cachedUpdateLocations = m;
               break;
            } catch (NoSuchMethodException ignored) {
            }
         }
      }
      if (cachedUpdateLocations == null) {
         return false;
      }
      try {
         cachedUpdateLocations.invoke(shader);
         return true;
      } catch (Throwable throwable) {
         Annihilationblade.LOGGER.error("[Stellaris Engine] Failed to refresh uniform locations after MRT relink on {}.", shader.getName(), throwable);
         return false;
      }
   }

   /** 返回适合 1×1 离屏预热的着色器列表。 */
   public static List<ShaderInstance> warmupCandidates() {
      List<ShaderInstance> list = new ArrayList<>(13);
      addIfPresent(list, sceneIngest);
      addIfPresent(list, runeCache);
      addIfPresent(list, relief);
      addIfPresent(list, bloomDown);
      addIfPresent(list, bloomUp);
      addIfPresent(list, anamorphic);
      addIfPresent(list, godRays);
      addIfPresent(list, exposure);
      addIfPresent(list, composite);
      addIfPresent(list, handComposite);
      addIfPresent(list, starSeaVeilResolveBody);
      addIfPresent(list, starSeaVeilResolveHdr);
      addIfPresent(list, starSeaVeilRelight);
      addIfPresent(list, heatDeathBubble);
      addIfPresent(list, stringCut);
      addIfPresent(list, celestialDome);
      addIfPresent(list, gammaTelemetry);
      addIfPresent(list, curvatureDomain);
      addIfPresent(list, temporalGhost);
      addIfPresent(list, curvatureWormhole);
      addIfPresent(list, verletStep);
      addIfPresent(list, verletApply);
      addIfPresent(list, cloudsHoleTrace);
      addIfPresent(list, cloudsHoleComposite);
      addIfPresent(list, vacuumDomain);
      addIfPresent(list, vacuumAurora);
      addIfPresent(list, skyLut);
      addIfPresent(list, cinematicS1);
      addIfPresent(list, cinematicS2);
      addIfPresent(list, cinematicSanctum);
      addIfPresent(list, cinematicS3);
      addIfPresent(list, cinematicGodRays);
      addIfPresent(list, cinematicComposite);
      addIfPresent(list, liquidGlassBlur);
      addIfPresent(list, tooltipBlackHole);
      addIfPresent(list, tooltipArmillary);
      addIfPresent(list, tooltipTheater);
      addIfPresent(list, tooltipSlice);
      addIfPresent(list, tooltipCurvature);
      addIfPresent(list, tooltipEntropy);
      addIfPresent(list, tooltipGamma);
      addIfPresent(list, tooltipVacuum);
      addIfPresent(list, tooltipOverlay);
      addIfPresent(list, liquidGlass);
      addIfPresent(list, warpApply);
      addIfPresent(list, blackHole);
      addIfPresent(list, debugHeavyMrt);
      addIfPresent(list, debugScene);
      return list;
   }

   private static void addIfPresent(List<ShaderInstance> list, @Nullable ShaderInstance s) {
      if (s != null) {
         list.add(s);
      }
   }

   public static boolean coreReady() {
      return sceneIngest != null && composite != null && geometry != null;
   }

   public static boolean fullOpticsReady() {
      return coreReady() && bloomDown != null && bloomUp != null && anamorphic != null && godRays != null && exposure != null;
   }

   public static boolean mrtReady() {
      return (mrtVerified && debugHeavyMrt != null) || (blackHoleMrtVerified && blackHole != null);
   }

   public static boolean debugMrtReady() {
      return mrtVerified && debugHeavyMrt != null;
   }

   public static boolean blackHoleReady() {
      return blackHoleMrtVerified && blackHole != null;
   }

   public static boolean captureReady() {
      return capture != null;
   }

   public static boolean bladeCosmicReady() {
      return bladeCosmic != null && bladeLuminous != null && bladeHdr != null;
   }

   public static boolean bladeShellReady() {
      return bladeShell != null && bladeShellHdr != null;
   }

   public static boolean warpReady() {
      return warpArc != null && warpArcBody != null && warpApply != null;
   }

   public static boolean armillaryWingReady() {
      return armillaryBody != null && armillaryWing != null;
   }

   public static boolean reliefReady() {
      return reliefMrtVerified && relief != null && runeCache != null;
   }

   public static boolean handPostReady() {
      return sceneIngest != null && bloomDown != null && bloomUp != null && handComposite != null;
   }

   public static boolean guiHaloReady() {
      return guiHalo != null && guiHaloOverlay != null;
   }

   public static boolean veilReady() {
      return veilMrtVerified
         && starSeaVeilVol != null
         && starSeaVeilResolveBody != null
         && starSeaVeilResolveHdr != null
         && starSeaSkeleton != null;
   }

   public static boolean veilSwordReady() {
      return starSeaSwordBody != null && starSeaSwordHdr != null;
   }

   public static boolean veilInteractReady() {
      return starSeaVeilWarp != null && starSeaVeilRelight != null;
   }

   public static boolean shatterReady() {
      return entityShatterBody != null && entityShatterHdr != null;
   }

   public static boolean entropyHudReady() {
      return entropyHudBody != null && entropyHudHdr != null;
   }

   public static boolean heatDeathReady() {
      return heatDeathBubble != null
         && hasSceneDualEmit(heatDeathBubble)
         && heatDeathCoreBody != null
         && heatDeathCoreHdr != null;
   }

   public static boolean cosmicStringReady() {
      return stringCut != null && hasSceneDualEmit(stringCut);
   }

   public static boolean stringRiftReady() {
      return stringRiftBody != null && stringRiftHdr != null;
   }

   public static boolean stringRiftWarpReady() {
      return stringRiftWarp != null && warpApply != null;
   }

   public static boolean stringScarReady() {
      return stringScarBody != null && stringScarHdr != null;
   }

   public static boolean stringModulateReady() {
      return stringModulate != null;
   }

   public static boolean celestialDomeReady() {
      return celestialDome != null && hasSceneDualEmit(celestialDome);
   }

   public static boolean gammaTelemetryReady() {
      return gammaTelemetry != null && hasSceneDualEmit(gammaTelemetry);
   }

   public static boolean gammaPrecursorReady() {
      return gammaPrecursorBody != null && gammaPrecursorHdr != null;
   }

   public static boolean gammaBeamWarpReady() {
      return gammaBeamWarp != null && warpApply != null;
   }

   public static boolean gammaBeamReady() {
      return gammaBeamCoreBody != null
         && gammaBeamCoreHdr != null
         && gammaBeamFxBody != null
         && gammaBeamFxHdr != null;
   }

   public static boolean lightningReady() {
      return lightning != null;
   }

   public static boolean gammaDustReady() {
      return gammaDustBody != null && gammaDustHdr != null;
   }

   public static boolean craterAbyssReady() {
      return craterAbyssBody != null && craterAbyssHdr != null;
   }

   public static boolean curvatureCausticReady() {
      return curvatureCaustic != null;
   }

   public static boolean curvatureDomainReady() {
      return curvatureDomain != null && hasSceneDualEmit(curvatureDomain);
   }

   public static boolean curvatureRingReady() {
      return curvatureRingBody != null && curvatureRingHdr != null;
   }

   public static boolean curvatureFunnelReady() {
      return curvatureFunnelBody != null && curvatureFunnelHdr != null;
   }

   public static boolean curvatureCageReady() {
      return curvatureCageBody != null && curvatureCageHdr != null;
   }

   public static boolean curvatureGhostReady() {
      return curvatureGhost != null;
   }

   public static boolean temporalGhostReady() {
      return temporalGhost != null;
   }

   public static boolean curvatureWormholeReady() {
      return curvatureWormhole != null && hasSceneDualEmit(curvatureWormhole);
   }

   public static boolean curvatureShockwaveReady() {
      return curvatureShockwaveBody != null && curvatureShockwaveHdr != null;
   }

   public static boolean verletStepReady() {
      return verletStep != null;
   }

   public static boolean verletApplyReady() {
      return verletApply != null && hasSceneDualEmit(verletApply);
   }

   public static boolean cloudHoleReady() {
      return cloudsHoleTrace != null && cloudsHoleComposite != null && hasSceneDualEmit(cloudsHoleComposite);
   }

   public static boolean vacuumDomainReady() {
      return vacuumDomain != null && hasSceneDualEmit(vacuumDomain);
   }

   public static boolean vacuumBubbleReady() {
      return vacuumBubbleBody != null && vacuumBubbleHdr != null;
   }

   public static boolean vacuumAuroraReady() {
      return vacuumAurora != null && hasSceneDualEmit(vacuumAurora);
   }

   public static boolean starSpearReady() {
      return starSpearBody != null && starSpearHdr != null;
   }

   public static boolean starSpearWarpReady() {
      return starSpearWarp != null && warpApply != null;
   }

   public static boolean cutsceneS1Ready() {
      return skyLut != null && cinematicS1 != null && hasSceneDualEmit(cinematicS1);
   }

   public static boolean cutsceneS2Ready() {
      return cinematicS2 != null && hasSceneDualEmit(cinematicS2);
   }

   public static boolean cutsceneSanctumReady() {
      return cinematicSanctum != null && hasSceneDualEmit(cinematicSanctum);
   }

   public static boolean cutsceneS3Ready() {
      return cinematicS3 != null && hasSceneDualEmit(cinematicS3);
   }

   public static boolean cutsceneAnyReady() {
      return cutsceneS1Ready() || cutsceneS2Ready() || cutsceneSanctumReady() || cutsceneS3Ready();
   }

   public static boolean cutsceneFullReady() {
      return cutsceneS1Ready() && cutsceneS2Ready() && cutsceneSanctumReady() && cutsceneS3Ready();
   }

   public static boolean cutscenePostReady() {
      return cinematicComposite != null;
   }

   public static boolean liquidGlassReady() {
      return liquidGlassBlur != null && liquidGlass != null;
   }

   public static boolean tooltipBlackHoleReady() {
      return tooltipBlackHole != null;
   }

   public static boolean tooltipArmillaryReady() {
      return tooltipArmillary != null;
   }

   public static boolean tooltipTheaterReady() {
      return tooltipTheater != null;
   }

   public static boolean tooltipSliceReady() {
      return tooltipSlice != null;
   }

   public static boolean tooltipLawPostReady() {
      return tooltipSlice != null
         && tooltipCurvature != null
         && tooltipEntropy != null
         && tooltipGamma != null
         && tooltipVacuum != null
         && tooltipOverlay != null;
   }

   public static int failureCount() {
      return failures;
   }

   public static String mrtDiagnostic() {
      return mrtDiagnostic;
   }

   public static String blackHoleDiagnostic() {
      return blackHoleDiagnostic;
   }

   public static String reliefDiagnostic() {
      return reliefDiagnostic;
   }

   public static String veilDiagnostic() {
      return veilDiagnostic;
   }
}
