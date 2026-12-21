package qwq.qingyi.annihilationblade.render_engine.gl;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.capture.ProceduralAssets;
import qwq.qingyi.annihilationblade.render_engine.particles.TboShaders;

/**
 * 星穹引擎（Stellaris Engine）着色器注册与 MRT 校验中心（26.1.2 {@link EngineShaderProgram} 零反射版）。
 * <p>
 * <ul>
 *   <li>管理全部 106 组 Stellaris Core 着色器与 2 组 OpenGL 3.2 TBO 实例化着色器；</li>
 *   <li>支持 2 附件 MRT（{@code st_relief}、{@code st_star_sea_veil_vol}、双输出 {@code SCENE} Pass）与
 *       3 附件重型 MRT（{@code st_blackhole}、{@code st_debug_heavy_mrt}）自动校验与重链；</li>
 *   <li>重链后直接调用 {@link EngineShaderProgram#refreshLocations()} 零反射刷新全部 Uniform 与 Sampler 位置；</li>
 *   <li>重载前自动释放旧 GL 程序句柄杜绝显存泄漏。</li>
 * </ul>
 */
public final class EngineShaders {
    @Nullable public static EngineShaderProgram sceneIngest;
    @Nullable public static EngineShaderProgram geometry;
    @Nullable public static EngineShaderProgram runeCache;
    @Nullable public static EngineShaderProgram relief;
    @Nullable public static EngineShaderProgram bloomDown;
    @Nullable public static EngineShaderProgram bloomUp;
    @Nullable public static EngineShaderProgram anamorphic;
    @Nullable public static EngineShaderProgram godRays;
    @Nullable public static EngineShaderProgram exposure;
    @Nullable public static EngineShaderProgram composite;
    @Nullable public static EngineShaderProgram particle;
    @Nullable public static EngineShaderProgram blackHole;
    @Nullable public static EngineShaderProgram capture;
    @Nullable public static EngineShaderProgram bladeCosmic;
    @Nullable public static EngineShaderProgram bladeLuminous;
    @Nullable public static EngineShaderProgram bladeHdr;
    @Nullable public static EngineShaderProgram bladeShell;
    @Nullable public static EngineShaderProgram bladeShellHdr;
    @Nullable public static EngineShaderProgram warpArc;
    @Nullable public static EngineShaderProgram warpArcBody;
    @Nullable public static EngineShaderProgram warpApply;
    @Nullable public static EngineShaderProgram armillaryBody;
    @Nullable public static EngineShaderProgram armillaryWing;
    @Nullable public static EngineShaderProgram handComposite;
    @Nullable public static EngineShaderProgram guiHalo;
    @Nullable public static EngineShaderProgram guiHaloOverlay;
    @Nullable public static EngineShaderProgram starSeaVeilVol;
    @Nullable public static EngineShaderProgram starSeaVeilResolveBody;
    @Nullable public static EngineShaderProgram starSeaVeilResolveHdr;
    @Nullable public static EngineShaderProgram starSeaVeilWarp;
    @Nullable public static EngineShaderProgram starSeaVeilRelight;
    @Nullable public static EngineShaderProgram starSeaSkeleton;
    @Nullable public static EngineShaderProgram starSeaSwordBody;
    @Nullable public static EngineShaderProgram starSeaSwordHdr;
    @Nullable public static EngineShaderProgram entityShatterBody;
    @Nullable public static EngineShaderProgram entityShatterHdr;
    @Nullable public static EngineShaderProgram entropyHudBody;
    @Nullable public static EngineShaderProgram entropyHudHdr;
    @Nullable public static EngineShaderProgram heatDeathBubble;
    @Nullable public static EngineShaderProgram heatDeathCoreBody;
    @Nullable public static EngineShaderProgram heatDeathCoreHdr;
    @Nullable public static EngineShaderProgram stringCut;
    @Nullable public static EngineShaderProgram stringRiftBody;
    @Nullable public static EngineShaderProgram stringRiftHdr;
    @Nullable public static EngineShaderProgram stringRiftWarp;
    @Nullable public static EngineShaderProgram stringScarBody;
    @Nullable public static EngineShaderProgram stringScarHdr;
    @Nullable public static EngineShaderProgram stringModulate;
    @Nullable public static EngineShaderProgram celestialDome;
    @Nullable public static EngineShaderProgram gammaTelemetry;
    @Nullable public static EngineShaderProgram gammaPrecursorBody;
    @Nullable public static EngineShaderProgram gammaPrecursorHdr;
    @Nullable public static EngineShaderProgram gammaBeamWarp;
    @Nullable public static EngineShaderProgram gammaBeamCoreBody;
    @Nullable public static EngineShaderProgram gammaBeamCoreHdr;
    @Nullable public static EngineShaderProgram gammaBeamFxBody;
    @Nullable public static EngineShaderProgram gammaBeamFxHdr;
    @Nullable public static EngineShaderProgram lightning;
    @Nullable public static EngineShaderProgram gammaDustBody;
    @Nullable public static EngineShaderProgram gammaDustHdr;
    @Nullable public static EngineShaderProgram craterAbyssBody;
    @Nullable public static EngineShaderProgram craterAbyssHdr;
    @Nullable public static EngineShaderProgram curvatureCaustic;
    @Nullable public static EngineShaderProgram curvatureDomain;
    @Nullable public static EngineShaderProgram curvatureRingBody;
    @Nullable public static EngineShaderProgram curvatureRingHdr;
    @Nullable public static EngineShaderProgram curvatureFunnelBody;
    @Nullable public static EngineShaderProgram curvatureFunnelHdr;
    @Nullable public static EngineShaderProgram curvatureCageBody;
    @Nullable public static EngineShaderProgram curvatureCageHdr;
    @Nullable public static EngineShaderProgram curvatureGhost;
    @Nullable public static EngineShaderProgram temporalGhost;
    @Nullable public static EngineShaderProgram curvatureWormhole;
    @Nullable public static EngineShaderProgram curvatureShockwaveBody;
    @Nullable public static EngineShaderProgram curvatureShockwaveHdr;
    @Nullable public static EngineShaderProgram verletStep;
    @Nullable public static EngineShaderProgram verletApply;
    @Nullable public static EngineShaderProgram cloudsHoleTrace;
    @Nullable public static EngineShaderProgram cloudsHoleComposite;
    @Nullable public static EngineShaderProgram vacuumDomain;
    @Nullable public static EngineShaderProgram vacuumBubbleBody;
    @Nullable public static EngineShaderProgram vacuumBubbleHdr;
    @Nullable public static EngineShaderProgram vacuumAurora;
    @Nullable public static EngineShaderProgram starSpearWarp;
    @Nullable public static EngineShaderProgram starSpearBody;
    @Nullable public static EngineShaderProgram starSpearHdr;
    @Nullable public static EngineShaderProgram skyLut;
    @Nullable public static EngineShaderProgram cinematicS1;
    @Nullable public static EngineShaderProgram cinematicS2;
    @Nullable public static EngineShaderProgram cinematicSanctum;
    @Nullable public static EngineShaderProgram cinematicS3;
    @Nullable public static EngineShaderProgram cinematicGodRays;
    @Nullable public static EngineShaderProgram cinematicComposite;
    @Nullable public static EngineShaderProgram liquidGlassBlur;
    @Nullable public static EngineShaderProgram tooltipBlackHole;
    @Nullable public static EngineShaderProgram tooltipArmillary;
    @Nullable public static EngineShaderProgram tooltipTheater;
    @Nullable public static EngineShaderProgram tooltipSlice;
    @Nullable public static EngineShaderProgram tooltipCurvature;
    @Nullable public static EngineShaderProgram tooltipEntropy;
    @Nullable public static EngineShaderProgram tooltipGamma;
    @Nullable public static EngineShaderProgram tooltipVacuum;
    @Nullable public static EngineShaderProgram tooltipOverlay;
    @Nullable public static EngineShaderProgram liquidGlass;
    @Nullable public static EngineShaderProgram debugHeavyMrt;
    @Nullable public static EngineShaderProgram debugScene;

    private static final List<EngineShaderProgram> OWNED_PROGRAMS = new ArrayList<>(112);
    private static final Set<EngineShaderProgram> SCENE_DUAL_EMIT = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final List<Consumer<ResourceProvider>> RELOAD_LISTENERS = new CopyOnWriteArrayList<>();

    private static int failures;
    private static boolean mrtVerified;
    private static boolean blackHoleMrtVerified;
    private static boolean reliefMrtVerified;
    private static boolean veilMrtVerified;
    private static String mrtDiagnostic = "unverified";
    private static String blackHoleDiagnostic = "unverified";
    private static String reliefDiagnostic = "unverified";
    private static String veilDiagnostic = "unverified";

    private EngineShaders() {
    }

    /** 在客户端资源重载完成且处于渲染线程时加载全部 106 组 Stellaris Core 着色器与 2 组 TBO 着色器。 */
    public static void onResourceReload(ResourceProvider provider) {
        releaseAll();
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

        if (!EngineGlBackend.isOpenGlActive()) {
            AnnihilationBladeex.LOGGER.warn("[Stellaris Engine] OpenGL backend inactive; skipping core shader compilation.");
            EnginePipeline.INSTANCE.onShadersReloaded();
            return;
        }

        register(provider, "stellaris/core/st_scene_ingest", DefaultVertexFormat.POSITION, s -> sceneIngest = s);
        register(provider, "stellaris/core/st_geometry", EngineVertexFormats.POSITION_COLOR_TEX, s -> geometry = s);
        register(provider, "stellaris/core/st_rune_cache", DefaultVertexFormat.POSITION, s -> runeCache = s);
        register(provider, "stellaris/core/st_relief", DefaultVertexFormat.POSITION, s -> {
            relief = s;
            if (s != null) {
                String[] diag = new String[1];
                reliefMrtVerified = verifyTwoAttachmentMrt(s, "outColor", "outAux", diag);
                reliefDiagnostic = diag[0];
            } else {
                reliefDiagnostic = "compile_failed";
            }
        });
        register(provider, "stellaris/core/st_bloom_down", DefaultVertexFormat.POSITION, s -> bloomDown = s);
        register(provider, "stellaris/core/st_bloom_up", DefaultVertexFormat.POSITION, s -> bloomUp = s);
        register(provider, "stellaris/core/st_anamorphic", DefaultVertexFormat.POSITION, s -> anamorphic = s);
        register(provider, "stellaris/core/st_godrays", DefaultVertexFormat.POSITION, s -> godRays = s);
        register(provider, "stellaris/core/st_exposure", DefaultVertexFormat.POSITION, s -> exposure = s);
        register(provider, "stellaris/core/st_composite", DefaultVertexFormat.POSITION, s -> composite = s);
        register(provider, "stellaris/core/st_particle", EngineVertexFormats.POSITION_COLOR_TEX, s -> particle = s);
        register(provider, "stellaris/core/st_capture", EngineVertexFormats.CAPTURE_BLOCK, s -> capture = s);
        register(provider, "stellaris/blade/st_blade_cosmic", EngineVertexFormats.ENTITY, s -> {
            bladeCosmic = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/blade/st_blade_luminous", EngineVertexFormats.ENTITY, s -> {
            bladeLuminous = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/blade/st_blade_hdr", EngineVertexFormats.ENTITY, s -> {
            bladeHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/blade/st_blade_shell", EngineVertexFormats.ENTITY, s -> bladeShell = s);
        register(provider, "stellaris/blade/st_blade_shell_hdr", EngineVertexFormats.ENTITY, s -> bladeShellHdr = s);
        register(provider, "stellaris/blade/st_warp_arc", EngineVertexFormats.POSITION_COLOR_TEX, s -> warpArc = s);
        register(provider, "stellaris/blade/st_warp_arc_body", EngineVertexFormats.POSITION_COLOR_TEX, s -> warpArcBody = s);
        register(provider, "stellaris/core/st_warp_apply", DefaultVertexFormat.POSITION, s -> warpApply = s);
        register(provider, "stellaris/blade/st_armillary_body", EngineVertexFormats.ENTITY, s -> armillaryBody = s);
        register(provider, "stellaris/blade/st_armillary_wing", EngineVertexFormats.ENTITY, s -> armillaryWing = s);
        register(provider, "stellaris/core/st_hand_composite", DefaultVertexFormat.POSITION, s -> handComposite = s);
        register(provider, "stellaris/blade/st_gui_halo", DefaultVertexFormat.POSITION_TEX, s -> guiHalo = s);
        register(provider, "stellaris/blade/st_gui_halo_overlay", DefaultVertexFormat.POSITION_TEX, s -> guiHaloOverlay = s);
        register(provider, "stellaris/fx/star_sea/st_star_sea_veil_vol", EngineVertexFormats.ENTITY, s -> {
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
        register(provider, "stellaris/fx/star_sea/st_star_sea_veil_resolve_body", DefaultVertexFormat.POSITION, s -> starSeaVeilResolveBody = s);
        register(provider, "stellaris/fx/star_sea/st_star_sea_veil_resolve_hdr", DefaultVertexFormat.POSITION, s -> starSeaVeilResolveHdr = s);
        register(provider, "stellaris/fx/star_sea/st_star_sea_veil_warp", EngineVertexFormats.ENTITY, s -> {
            starSeaVeilWarp = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/star_sea/st_star_sea_veil_relight", DefaultVertexFormat.POSITION, s -> {
            starSeaVeilRelight = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
            }
        });
        register(provider, "stellaris/fx/star_sea/st_star_sea_skeleton", EngineVertexFormats.POSITION_COLOR_TEX, s -> starSeaSkeleton = s);
        register(provider, "stellaris/fx/star_sea/st_star_sea_sword_body", EngineVertexFormats.ENTITY, s -> {
            starSeaSwordBody = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/star_sea/st_star_sea_sword_hdr", EngineVertexFormats.ENTITY, s -> {
            starSeaSwordHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/star_sea/st_entity_shatter_body", EngineVertexFormats.ENTITY, s -> {
            entityShatterBody = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/star_sea/st_entity_shatter_hdr", EngineVertexFormats.ENTITY, s -> {
            entityShatterHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/entropy/st_entropy_hud_body", EngineVertexFormats.ENTITY, s -> entropyHudBody = s);
        register(provider, "stellaris/fx/entropy/st_entropy_hud_hdr", EngineVertexFormats.ENTITY, s -> entropyHudHdr = s);
        register(provider, "stellaris/fx/entropy/st_heat_death_bubble", DefaultVertexFormat.POSITION, s -> {
            heatDeathBubble = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
                bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
            }
        });
        register(provider, "stellaris/fx/entropy/st_heat_death_core_body", EngineVertexFormats.ENTITY, s -> heatDeathCoreBody = s);
        register(provider, "stellaris/fx/entropy/st_heat_death_core_hdr", EngineVertexFormats.ENTITY, s -> heatDeathCoreHdr = s);
        register(provider, "stellaris/fx/string/st_string_cut", DefaultVertexFormat.POSITION, s -> {
            stringCut = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
                bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
            }
        });
        registerNoise3d(provider, "stellaris/fx/string/st_string_rift_body", EngineVertexFormats.ENTITY, s -> stringRiftBody = s);
        registerNoise3d(provider, "stellaris/fx/string/st_string_rift_hdr", EngineVertexFormats.ENTITY, s -> stringRiftHdr = s);
        registerNoise3d(provider, "stellaris/fx/string/st_string_rift_warp", EngineVertexFormats.ENTITY, s -> stringRiftWarp = s);
        registerNoise3d(provider, "stellaris/fx/string/st_string_scar_body", DefaultVertexFormat.POSITION, s -> stringScarBody = s);
        registerNoise3d(provider, "stellaris/fx/string/st_string_scar_hdr", DefaultVertexFormat.POSITION, s -> stringScarHdr = s);
        registerNoise3d(provider, "stellaris/fx/string/st_string_modulate", DefaultVertexFormat.POSITION, s -> stringModulate = s);
        register(provider, "stellaris/fx/string/st_celestial_dome", DefaultVertexFormat.POSITION, s -> {
            celestialDome = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
                bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
            }
        });
        register(provider, "stellaris/fx/gamma/st_gamma_telemetry", DefaultVertexFormat.POSITION, s -> {
            gammaTelemetry = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
            }
        });
        register(provider, "stellaris/fx/gamma/st_gamma_precursor_body", EngineVertexFormats.ENTITY, s -> gammaPrecursorBody = s);
        register(provider, "stellaris/fx/gamma/st_gamma_precursor_hdr", EngineVertexFormats.ENTITY, s -> gammaPrecursorHdr = s);
        register(provider, "stellaris/fx/gamma/st_gamma_beam_warp", EngineVertexFormats.ENTITY, s -> {
            gammaBeamWarp = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/gamma/st_gamma_beam_core_body", EngineVertexFormats.ENTITY, s -> {
            gammaBeamCoreBody = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/gamma/st_gamma_beam_core_hdr", EngineVertexFormats.ENTITY, s -> {
            gammaBeamCoreHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/gamma/st_gamma_beam_fx_body", EngineVertexFormats.ENTITY, s -> {
            gammaBeamFxBody = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/gamma/st_gamma_beam_fx_hdr", EngineVertexFormats.ENTITY, s -> {
            gammaBeamFxHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/gamma/st_lightning", DefaultVertexFormat.POSITION, s -> lightning = s);
        register(provider, "stellaris/fx/gamma/st_gamma_dust_body", DefaultVertexFormat.POSITION, s -> {
            gammaDustBody = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/gamma/st_gamma_dust_hdr", DefaultVertexFormat.POSITION, s -> {
            gammaDustHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/gamma/st_crater_abyss_body", DefaultVertexFormat.POSITION, s -> {
            craterAbyssBody = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/gamma/st_crater_abyss_hdr", DefaultVertexFormat.POSITION, s -> {
            craterAbyssHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/curvature/st_curvature_caustic", DefaultVertexFormat.POSITION, s -> {
            curvatureCaustic = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/curvature/st_curvature_domain", DefaultVertexFormat.POSITION, s -> {
            curvatureDomain = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
                bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
            }
        });
        register(provider, "stellaris/fx/curvature/st_curvature_ring_body", EngineVertexFormats.ENTITY, s -> curvatureRingBody = s);
        register(provider, "stellaris/fx/curvature/st_curvature_ring_hdr", EngineVertexFormats.ENTITY, s -> curvatureRingHdr = s);
        register(provider, "stellaris/fx/curvature/st_curvature_funnel_body", DefaultVertexFormat.POSITION, s -> {
            curvatureFunnelBody = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/curvature/st_curvature_funnel_hdr", DefaultVertexFormat.POSITION, s -> {
            curvatureFunnelHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/curvature/st_curvature_cage_body", EngineVertexFormats.ENTITY, s -> curvatureCageBody = s);
        register(provider, "stellaris/fx/curvature/st_curvature_cage_hdr", EngineVertexFormats.ENTITY, s -> curvatureCageHdr = s);
        register(provider, "stellaris/fx/curvature/st_curvature_ghost", EngineVertexFormats.ENTITY, s -> {
            curvatureGhost = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/core/st_temporal_ghost", DefaultVertexFormat.POSITION, s -> temporalGhost = s);
        register(provider, "stellaris/fx/curvature/st_curvature_wormhole", DefaultVertexFormat.POSITION, s -> {
            curvatureWormhole = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
                bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
            }
        });
        register(provider, "stellaris/fx/curvature/st_curvature_shockwave_body", EngineVertexFormats.ENTITY, s -> {
            curvatureShockwaveBody = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/curvature/st_curvature_shockwave_hdr", EngineVertexFormats.ENTITY, s -> {
            curvatureShockwaveHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/core/st_verlet_step", DefaultVertexFormat.POSITION, s -> verletStep = s);
        register(provider, "stellaris/core/st_verlet_apply", DefaultVertexFormat.POSITION, s -> {
            verletApply = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
            }
        });
        register(provider, "stellaris/fx/vacuum/st_clouds_hole_trace", DefaultVertexFormat.POSITION, s -> {
            cloudsHoleTrace = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/vacuum/st_clouds_hole_composite", DefaultVertexFormat.POSITION, s -> {
            cloudsHoleComposite = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
            }
        });
        register(provider, "stellaris/fx/vacuum/st_vacuum_domain", DefaultVertexFormat.POSITION, s -> {
            vacuumDomain = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
                bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
            }
        });
        register(provider, "stellaris/fx/vacuum/st_vacuum_bubble_body", EngineVertexFormats.ENTITY, s -> {
            vacuumBubbleBody = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/vacuum/st_vacuum_bubble_hdr", EngineVertexFormats.ENTITY, s -> {
            vacuumBubbleHdr = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/fx/vacuum/st_vacuum_aurora", DefaultVertexFormat.POSITION, s -> {
            vacuumAurora = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
                bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
            }
        });
        registerNoise3d(provider, "stellaris/fx/star_sea/st_star_spear_warp", EngineVertexFormats.ENTITY, s -> starSpearWarp = s);
        registerNoise3d(provider, "stellaris/fx/star_sea/st_star_spear_body", EngineVertexFormats.ENTITY, s -> starSpearBody = s);
        registerNoise3d(provider, "stellaris/fx/star_sea/st_star_spear_hdr", EngineVertexFormats.ENTITY, s -> starSpearHdr = s);
        register(provider, "stellaris/cinematic/st_sky_lut", DefaultVertexFormat.POSITION, s -> skyLut = s);
        registerSceneDualNoise3d(provider, "stellaris/cinematic/st_cinematic_s1", s -> cinematicS1 = s);
        registerSceneDualNoise3d(provider, "stellaris/cinematic/st_cinematic_s2", s -> cinematicS2 = s);
        registerSceneDualNoise3d(provider, "stellaris/cinematic/st_cinematic_sanctum", s -> cinematicSanctum = s);
        registerSceneDualNoise3d(provider, "stellaris/cinematic/st_cinematic_s3", s -> cinematicS3 = s);
        register(provider, "stellaris/cinematic/st_cinematic_godrays", DefaultVertexFormat.POSITION, s -> cinematicGodRays = s);
        register(provider, "stellaris/cinematic/st_cinematic_composite", DefaultVertexFormat.POSITION, s -> cinematicComposite = s);
        register(provider, "stellaris/tooltip/st_liquid_glass_blur", DefaultVertexFormat.POSITION, s -> liquidGlassBlur = s);
        register(provider, "stellaris/tooltip/st_tooltip_blackhole", DefaultVertexFormat.POSITION, s -> {
            tooltipBlackHole = s;
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
        register(provider, "stellaris/tooltip/st_tooltip_armillary", DefaultVertexFormat.POSITION, s -> tooltipArmillary = s);
        register(provider, "stellaris/tooltip/st_tooltip_theater", DefaultVertexFormat.POSITION, s -> tooltipTheater = s);
        register(provider, "stellaris/tooltip/st_tooltip_slice", DefaultVertexFormat.POSITION, s -> tooltipSlice = s);
        registerNoise3d(provider, "stellaris/tooltip/st_tooltip_curvature", DefaultVertexFormat.POSITION, s -> tooltipCurvature = s);
        registerNoise3d(provider, "stellaris/tooltip/st_tooltip_entropy", DefaultVertexFormat.POSITION, s -> tooltipEntropy = s);
        registerNoise3d(provider, "stellaris/tooltip/st_tooltip_gamma", DefaultVertexFormat.POSITION, s -> tooltipGamma = s);
        registerNoise3d(provider, "stellaris/tooltip/st_tooltip_vacuum", DefaultVertexFormat.POSITION, s -> tooltipVacuum = s);
        registerNoise3d(provider, "stellaris/tooltip/st_tooltip_overlay", DefaultVertexFormat.POSITION, s -> tooltipOverlay = s);
        register(provider, "stellaris/tooltip/st_liquid_glass", DefaultVertexFormat.POSITION, s -> liquidGlass = s);
        register(provider, "stellaris/fx/vacuum/st_blackhole", DefaultVertexFormat.POSITION, s -> {
            blackHole = s;
            if (s != null) {
                String[] diag = new String[1];
                blackHoleMrtVerified = verifyThreeAttachmentMrt(s, diag);
                blackHoleDiagnostic = diag[0];
            } else {
                blackHoleDiagnostic = "compile_failed";
            }
        });
        register(provider, "stellaris/debug/st_debug_heavy_mrt", DefaultVertexFormat.POSITION, s -> {
            debugHeavyMrt = s;
            if (s != null) {
                verifyMrtBindings(s);
            } else {
                mrtDiagnostic = "compile_failed";
            }
        });
        register(provider, "stellaris/debug/st_debug_scene", DefaultVertexFormat.POSITION, s -> {
            debugScene = s;
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
            }
        });

        TboShaders.INSTANCE.onResourceReload(provider);
        for (Consumer<ResourceProvider> listener : RELOAD_LISTENERS) {
            listener.accept(provider);
        }
        ProceduralAssets.INSTANCE.startBackgroundBake();
        EnginePipeline.INSTANCE.onShadersReloaded();

        boolean allMrtOk = mrtVerified && blackHoleMrtVerified && reliefMrtVerified && veilMrtVerified;
        if (failures == 0 && allMrtOk) {
            AnnihilationBladeex.LOGGER.info(
                    "[Stellaris Engine] All {} core shaders + 2 TBO instanced shaders loaded (0 fail, MRT verified, dualEmit={}).",
                    OWNED_PROGRAMS.size(), SCENE_DUAL_EMIT.size()
            );
        } else {
            AnnihilationBladeex.LOGGER.error(
                    "[Stellaris Engine] Core shader reload finished: loaded={}, fail={}, mrt={}/{}/{}/{}.",
                    OWNED_PROGRAMS.size(), failures, mrtDiagnostic, blackHoleDiagnostic, reliefDiagnostic, veilDiagnostic
            );
        }
    }

    public static void registerReloadListener(Consumer<ResourceProvider> listener) {
        if (listener != null && !RELOAD_LISTENERS.contains(listener)) {
            RELOAD_LISTENERS.add(listener);
        }
    }

    /** 链接期静态写入自定义高槽位采样器单元号（例如 {@code Noise3D = 12}）。 */
    public static void bindStaticSamplerUnit(@Nullable EngineShaderProgram shader, String uniformName, int textureUnit) {
        if (shader == null || shader.isClosed()) {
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

    private static void registerNoise3d(
            ResourceProvider provider, String name, VertexFormat format, Consumer<EngineShaderProgram> sink
    ) {
        register(provider, name, format, s -> {
            sink.accept(s);
            bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
    }

    private static void registerSceneDualNoise3d(
            ResourceProvider provider, String name, Consumer<EngineShaderProgram> sink
    ) {
        register(provider, name, DefaultVertexFormat.POSITION, s -> {
            sink.accept(s);
            if (s != null) {
                registerSceneDualEmitIfPresent(s);
                bindStaticSamplerUnit(s, "Noise3D", GlGuard.NOISE3D_UNIT);
            }
        });
    }

    private static void register(
            ResourceProvider provider, String name, VertexFormat format, Consumer<EngineShaderProgram> sink
    ) {
        try {
            EngineShaderProgram program = new EngineShaderProgram(
                    provider,
                    Identifier.fromNamespaceAndPath(AnnihilationBladeex.MOD_ID, name),
                    format
            );
            OWNED_PROGRAMS.add(program);
            sink.accept(program);
        } catch (IOException | RuntimeException exception) {
            failures++;
            sink.accept(null);
            AnnihilationBladeex.LOGGER.error("[Stellaris Engine] Failed to load shader {}: {}", name, exception.toString());
        }
    }

    private static void releaseAll() {
        for (EngineShaderProgram program : OWNED_PROGRAMS) {
            if (program != null) {
                program.close();
            }
        }
        OWNED_PROGRAMS.clear();
        sceneIngest = null;
        geometry = null;
        runeCache = null;
        relief = null;
        bloomDown = null;
        bloomUp = null;
        anamorphic = null;
        godRays = null;
        exposure = null;
        composite = null;
        particle = null;
        blackHole = null;
        capture = null;
        bladeCosmic = null;
        bladeLuminous = null;
        bladeHdr = null;
        bladeShell = null;
        bladeShellHdr = null;
        warpArc = null;
        warpArcBody = null;
        warpApply = null;
        armillaryBody = null;
        armillaryWing = null;
        handComposite = null;
        guiHalo = null;
        guiHaloOverlay = null;
        starSeaVeilVol = null;
        starSeaVeilResolveBody = null;
        starSeaVeilResolveHdr = null;
        starSeaVeilWarp = null;
        starSeaVeilRelight = null;
        starSeaSkeleton = null;
        starSeaSwordBody = null;
        starSeaSwordHdr = null;
        entityShatterBody = null;
        entityShatterHdr = null;
        entropyHudBody = null;
        entropyHudHdr = null;
        heatDeathBubble = null;
        heatDeathCoreBody = null;
        heatDeathCoreHdr = null;
        stringCut = null;
        stringRiftBody = null;
        stringRiftHdr = null;
        stringRiftWarp = null;
        stringScarBody = null;
        stringScarHdr = null;
        stringModulate = null;
        celestialDome = null;
        gammaTelemetry = null;
        gammaPrecursorBody = null;
        gammaPrecursorHdr = null;
        gammaBeamWarp = null;
        gammaBeamCoreBody = null;
        gammaBeamCoreHdr = null;
        gammaBeamFxBody = null;
        gammaBeamFxHdr = null;
        lightning = null;
        gammaDustBody = null;
        gammaDustHdr = null;
        craterAbyssBody = null;
        craterAbyssHdr = null;
        curvatureCaustic = null;
        curvatureDomain = null;
        curvatureRingBody = null;
        curvatureRingHdr = null;
        curvatureFunnelBody = null;
        curvatureFunnelHdr = null;
        curvatureCageBody = null;
        curvatureCageHdr = null;
        curvatureGhost = null;
        temporalGhost = null;
        curvatureWormhole = null;
        curvatureShockwaveBody = null;
        curvatureShockwaveHdr = null;
        verletStep = null;
        verletApply = null;
        cloudsHoleTrace = null;
        cloudsHoleComposite = null;
        vacuumDomain = null;
        vacuumBubbleBody = null;
        vacuumBubbleHdr = null;
        vacuumAurora = null;
        starSpearWarp = null;
        starSpearBody = null;
        starSpearHdr = null;
        skyLut = null;
        cinematicS1 = null;
        cinematicS2 = null;
        cinematicSanctum = null;
        cinematicS3 = null;
        cinematicGodRays = null;
        cinematicComposite = null;
        liquidGlassBlur = null;
        tooltipBlackHole = null;
        tooltipArmillary = null;
        tooltipTheater = null;
        tooltipSlice = null;
        tooltipCurvature = null;
        tooltipEntropy = null;
        tooltipGamma = null;
        tooltipVacuum = null;
        tooltipOverlay = null;
        liquidGlass = null;
        debugHeavyMrt = null;
        debugScene = null;
    }

    /** 检测并验证 SCENE Pass 着色器是否声明了双输出（outColor=0, outEmit=1）。 */
    public static boolean registerSceneDualEmitIfPresent(@Nullable EngineShaderProgram shader) {
        if (shader == null || shader.isClosed()) {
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
    public static boolean hasSceneDualEmit(@Nullable EngineShaderProgram shader) {
        return shader != null && SCENE_DUAL_EMIT.contains(shader);
    }

    /** 校验 3 附件重型 MRT 着色器（0=outColor, 1=outAux, 2=outEmissive）。 */
    public static boolean verifyMrtBindings(EngineShaderProgram shader) {
        String[] diag = new String[1];
        boolean ok = verifyThreeAttachmentMrt(shader, diag);
        mrtVerified = ok;
        mrtDiagnostic = diag[0];
        return ok;
    }

    public static boolean verifyThreeAttachmentMrt(@Nullable EngineShaderProgram shader, String[] diagOut) {
        if (shader == null || shader.isClosed()) {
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
        if (linkOk != 0 && loc0 == 0 && loc1 == 1 && loc2 == 2) {
            shader.refreshLocations();
            diagOut[0] = "OK(0/1/2 rebound+synced)";
            AnnihilationBladeex.LOGGER.warn("[Stellaris Engine] MRT bindings rebound & uniform locations synced on {}.", shader.getName());
            return true;
        }

        diagOut[0] = "FAIL(" + loc0 + "/" + loc1 + "/" + loc2 + ",link=" + linkOk + ")";
        AnnihilationBladeex.LOGGER.error("[Stellaris Engine] MRT binding verification failed on {}: {}", shader.getName(), diagOut[0]);
        return false;
    }

    /** 校验 2 附件 MRT 着色器（用于 st_relief、st_star_sea_veil_vol 与双输出 SCENE Pass）。 */
    public static boolean verifyTwoAttachmentMrt(
            EngineShaderProgram shader, String name0, String name1, @Nullable String[] diagOut
    ) {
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
        if (linkOk != 0 && loc0 == 0 && loc1 == 1) {
            shader.refreshLocations();
            if (diagOut != null && diagOut.length > 0) {
                diagOut[0] = "OK(0/1 rebound+synced)";
            }
            return true;
        }
        if (diagOut != null && diagOut.length > 0) {
            diagOut[0] = "FAIL(" + loc0 + "/" + loc1 + ",link=" + linkOk + ")";
        }
        AnnihilationBladeex.LOGGER.error(
                "[Stellaris Engine] 2-attachment MRT verification failed on {} ({}/{}): loc={}/{}",
                shader.getName(), name0, name1, loc0, loc1
        );
        return false;
    }

    /** 返回适合 1×1 离屏预热的着色器列表。 */
    public static List<EngineShaderProgram> warmupCandidates() {
        List<EngineShaderProgram> list = new ArrayList<>(48);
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

    private static void addIfPresent(List<EngineShaderProgram> list, @Nullable EngineShaderProgram s) {
        if (s != null) {
            list.add(s);
        }
    }

    public static boolean coreReady() { return sceneIngest != null && composite != null && geometry != null; }
    public static boolean fullOpticsReady() { return coreReady() && bloomDown != null && bloomUp != null && anamorphic != null && godRays != null && exposure != null; }
    public static boolean mrtReady() { return (mrtVerified && debugHeavyMrt != null) || (blackHoleMrtVerified && blackHole != null); }
    public static boolean debugMrtReady() { return mrtVerified && debugHeavyMrt != null; }
    public static boolean blackHoleReady() { return blackHoleMrtVerified && blackHole != null; }
    public static boolean captureReady() { return capture != null; }
    public static boolean bladeCosmicReady() { return bladeCosmic != null && bladeLuminous != null && bladeHdr != null; }
    public static boolean bladeShellReady() { return bladeShell != null && bladeShellHdr != null; }
    public static boolean warpReady() { return warpArc != null && warpArcBody != null && warpApply != null; }
    public static boolean armillaryWingReady() { return armillaryBody != null && armillaryWing != null; }
    public static boolean reliefReady() { return reliefMrtVerified && relief != null && runeCache != null; }
    public static boolean handPostReady() { return sceneIngest != null && bloomDown != null && bloomUp != null && handComposite != null; }
    public static boolean guiHaloReady() { return guiHalo != null && guiHaloOverlay != null; }
    public static boolean veilReady() { return veilMrtVerified && starSeaVeilVol != null && starSeaVeilResolveBody != null && starSeaVeilResolveHdr != null && starSeaSkeleton != null; }
    public static boolean veilSwordReady() { return starSeaSwordBody != null && starSeaSwordHdr != null; }
    public static boolean veilInteractReady() { return starSeaVeilWarp != null && starSeaVeilRelight != null; }
    public static boolean shatterReady() { return entityShatterBody != null && entityShatterHdr != null; }
    public static boolean entropyHudReady() { return entropyHudBody != null && entropyHudHdr != null; }
    public static boolean heatDeathReady() { return heatDeathBubble != null && hasSceneDualEmit(heatDeathBubble) && heatDeathCoreBody != null && heatDeathCoreHdr != null; }
    public static boolean cosmicStringReady() { return stringCut != null && hasSceneDualEmit(stringCut); }
    public static boolean stringRiftReady() { return stringRiftBody != null && stringRiftHdr != null; }
    public static boolean stringRiftWarpReady() { return stringRiftWarp != null && warpApply != null; }
    public static boolean stringScarReady() { return stringScarBody != null && stringScarHdr != null; }
    public static boolean stringModulateReady() { return stringModulate != null; }
    public static boolean celestialDomeReady() { return celestialDome != null && hasSceneDualEmit(celestialDome); }
    public static boolean gammaTelemetryReady() { return gammaTelemetry != null && hasSceneDualEmit(gammaTelemetry); }
    public static boolean gammaPrecursorReady() { return gammaPrecursorBody != null && gammaPrecursorHdr != null; }
    public static boolean gammaBeamWarpReady() { return gammaBeamWarp != null && warpApply != null; }
    public static boolean gammaBeamReady() { return gammaBeamCoreBody != null && gammaBeamCoreHdr != null && gammaBeamFxBody != null && gammaBeamFxHdr != null; }
    public static boolean lightningReady() { return lightning != null; }
    public static boolean gammaDustReady() { return gammaDustBody != null && gammaDustHdr != null; }
    public static boolean craterAbyssReady() { return craterAbyssBody != null && craterAbyssHdr != null; }
    public static boolean curvatureCausticReady() { return curvatureCaustic != null; }
    public static boolean curvatureDomainReady() { return curvatureDomain != null && hasSceneDualEmit(curvatureDomain); }
    public static boolean curvatureRingReady() { return curvatureRingBody != null && curvatureRingHdr != null; }
    public static boolean curvatureFunnelReady() { return curvatureFunnelBody != null && curvatureFunnelHdr != null; }
    public static boolean curvatureCageReady() { return curvatureCageBody != null && curvatureCageHdr != null; }
    public static boolean curvatureGhostReady() { return curvatureGhost != null; }
    public static boolean temporalGhostReady() { return temporalGhost != null; }
    public static boolean curvatureWormholeReady() { return curvatureWormhole != null && hasSceneDualEmit(curvatureWormhole); }
    public static boolean curvatureShockwaveReady() { return curvatureShockwaveBody != null && curvatureShockwaveHdr != null; }
    public static boolean verletStepReady() { return verletStep != null; }
    public static boolean verletApplyReady() { return verletApply != null && hasSceneDualEmit(verletApply); }
    public static boolean cloudHoleReady() { return cloudsHoleTrace != null && cloudsHoleComposite != null && hasSceneDualEmit(cloudsHoleComposite); }
    public static boolean vacuumDomainReady() { return vacuumDomain != null && hasSceneDualEmit(vacuumDomain); }
    public static boolean vacuumBubbleReady() { return vacuumBubbleBody != null && vacuumBubbleHdr != null; }
    public static boolean vacuumAuroraReady() { return vacuumAurora != null && hasSceneDualEmit(vacuumAurora); }
    public static boolean starSpearReady() { return starSpearBody != null && starSpearHdr != null; }
    public static boolean starSpearWarpReady() { return starSpearWarp != null && warpApply != null; }
    public static boolean cutsceneS1Ready() { return skyLut != null && cinematicS1 != null && hasSceneDualEmit(cinematicS1); }
    public static boolean cutsceneS2Ready() { return cinematicS2 != null && hasSceneDualEmit(cinematicS2); }
    public static boolean cutsceneSanctumReady() { return cinematicSanctum != null && hasSceneDualEmit(cinematicSanctum); }
    public static boolean cutsceneS3Ready() { return cinematicS3 != null && hasSceneDualEmit(cinematicS3); }
    public static boolean cutsceneAnyReady() { return cutsceneS1Ready() || cutsceneS2Ready() || cutsceneSanctumReady() || cutsceneS3Ready(); }
    public static boolean cutsceneFullReady() { return cutsceneS1Ready() && cutsceneS2Ready() && cutsceneSanctumReady() && cutsceneS3Ready(); }
    public static boolean cutscenePostReady() { return cinematicComposite != null; }
    public static boolean liquidGlassReady() { return liquidGlassBlur != null && liquidGlass != null; }
    public static boolean tooltipBlackHoleReady() { return tooltipBlackHole != null; }
    public static boolean tooltipArmillaryReady() { return tooltipArmillary != null; }
    public static boolean tooltipTheaterReady() { return tooltipTheater != null; }
    public static boolean tooltipSliceReady() { return tooltipSlice != null; }
    public static boolean tooltipLawPostReady() {
        return tooltipSlice != null && tooltipCurvature != null && tooltipEntropy != null
                && tooltipGamma != null && tooltipVacuum != null && tooltipOverlay != null;
    }
    public static int failureCount() { return failures; }
    public static String mrtDiagnostic() { return mrtDiagnostic; }
    public static String blackHoleDiagnostic() { return blackHoleDiagnostic; }
    public static String reliefDiagnostic() { return reliefDiagnostic; }
    public static String veilDiagnostic() { return veilDiagnostic; }
}
