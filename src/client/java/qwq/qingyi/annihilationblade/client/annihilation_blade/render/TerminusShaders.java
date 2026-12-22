package qwq.qingyi.annihilationblade.client.annihilation_blade.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.world.WorldSliceController;

/**
 * 湮灭之刃专属着色器注册与热重载中心（MC 26.1.2 {@link EngineShaderProgram} 零反射版）。
 * <p>
 * 独立管理全部 80 组 {@code ab_*} OpenGL 3.2 Core 着色器，支持 F3+T 重载前安全释放旧 GL 句柄、
 * 双附件 MRT（{@code outColor + outEmit}）校验与高槽位静态采样器单元绑定。
 */
public final class TerminusShaders {
    private static final List<Consumer<ResourceProvider>> RELOAD_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<EngineShaderProgram> OWNED_PROGRAMS = new ArrayList<>(84);

    @Nullable public static EngineShaderProgram tooltipBlackHole;
    @Nullable public static EngineShaderProgram tooltipHdrPost;
    @Nullable public static EngineShaderProgram tooltipShards;
    @Nullable public static EngineShaderProgram tooltipBlade;
    @Nullable public static EngineShaderProgram tooltipBladeWire;
    @Nullable public static EngineShaderProgram tooltipCausalField;
    @Nullable public static EngineShaderProgram tooltipResonance;
    @Nullable public static EngineShaderProgram tooltipResonanceGeo;
    @Nullable public static EngineShaderProgram tooltipLawPost;
    @Nullable public static EngineShaderProgram tooltipOverlay;

    // 刀体渲染 × 4 子件护手精雕 × 锐锋退让刃壳
    @Nullable public static EngineShaderProgram bladeVoid;
    @Nullable public static EngineShaderProgram bladeHdr;
    @Nullable public static EngineShaderProgram bladeLuminous;
    @Nullable public static EngineShaderProgram bladeLuminousHdr;
    @Nullable public static EngineShaderProgram bladeShell;
    @Nullable public static EngineShaderProgram bladeShellHdr;

    // 破碎镜界光轮 × 逆向空间因果日晷 × 拔/纳刀震荡
    @Nullable public static EngineShaderProgram mirrorHaloBody;
    @Nullable public static EngineShaderProgram mirrorHaloHdr;

    // 三阶段空间玻璃撕裂刀光 × 3D 黑曜紫晶反曲幻影刃 × 45° 菱形圣物 GUI 光环
    @Nullable public static EngineShaderProgram slashArcBody;
    @Nullable public static EngineShaderProgram slashArc;
    @Nullable public static EngineShaderProgram phantomBladeBody;
    @Nullable public static EngineShaderProgram phantomBladeHdr;
    @Nullable public static EngineShaderProgram guiHalo;
    @Nullable public static EngineShaderProgram guiHaloOverlay;

    // 真 3D 区块世界切片 × 空间断面门 × 因果骨骼残影 × 实体单平面刚体剖分（SE 1 断空）
    @Nullable public static EngineShaderProgram worldSliceChunk;
    @Nullable public static EngineShaderProgram dankongWorldSlice;
    @Nullable public static EngineShaderProgram dankongPortalBody;
    @Nullable public static EngineShaderProgram dankongPortalHdr;
    @Nullable public static EngineShaderProgram dankongGeoBody;
    @Nullable public static EngineShaderProgram dankongGeoHdr;
    @Nullable public static EngineShaderProgram dankongEntityBody;
    @Nullable public static EngineShaderProgram dankongEntityHdr;

    // SE 2 裂界·因果伤痕（神威）真 3D 非欧奇点 × 共享 D24 立体雕塑 × 活体 3D 螺旋 Voronoi 实体
    @Nullable public static EngineShaderProgram worldRiftVortex;
    @Nullable public static EngineShaderProgram worldRiftGeoBody;
    @Nullable public static EngineShaderProgram worldRiftGeoHdr;
    @Nullable public static EngineShaderProgram worldRiftEntityBody;
    @Nullable public static EngineShaderProgram worldRiftEntityHdr;

    // SE 3 因果坍缩·时空裂痕真 3D 视差异界镜廊 × 冷靛纵瞳 × 碎镜折射 × 真皮肤潮汐拉丝吞噬
    @Nullable public static EngineShaderProgram causalityRiftBody;
    @Nullable public static EngineShaderProgram causalityRiftHdr;
    @Nullable public static EngineShaderProgram causalityRiftWarp;
    @Nullable public static EngineShaderProgram causalityDevourBody;
    @Nullable public static EngineShaderProgram causalityDevourHdr;

    // SE 4 归墟回响·因果反噬破界着色器
    @Nullable public static EngineShaderProgram echoMirrorBody;
    @Nullable public static EngineShaderProgram echoMirrorHdr;
    @Nullable public static EngineShaderProgram echoMirrorWarp;
    @Nullable public static EngineShaderProgram echoChainBody;
    @Nullable public static EngineShaderProgram echoChainHdr;
    @Nullable public static EngineShaderProgram echoGhostBody;
    @Nullable public static EngineShaderProgram echoGhostHdr;
    @Nullable public static EngineShaderProgram echoSlashBody;
    @Nullable public static EngineShaderProgram echoSlashHdr;
    @Nullable public static EngineShaderProgram echoSlashWarp;

    // SE 5 幻影审判·千刃星流破界着色器
    @Nullable public static EngineShaderProgram judgementBladeBody;
    @Nullable public static EngineShaderProgram judgementBladeHdr;
    @Nullable public static EngineShaderProgram judgementGeoBody;
    @Nullable public static EngineShaderProgram judgementGeoHdr;
    @Nullable public static EngineShaderProgram judgementGeoWarp;
    @Nullable public static EngineShaderProgram judgementGlassBody;
    @Nullable public static EngineShaderProgram judgementGlassHdr;
    @Nullable public static EngineShaderProgram judgementShatter;

    // SE 6 虚无权域·万象湮灭破界着色器
    @Nullable public static EngineShaderProgram voidWorldChunk;
    @Nullable public static EngineShaderProgram voidDominionScene;
    @Nullable public static EngineShaderProgram voidMonolithBody;
    @Nullable public static EngineShaderProgram voidMonolithHdr;
    @Nullable public static EngineShaderProgram voidEntityBody;
    @Nullable public static EngineShaderProgram voidEntityHdr;
    @Nullable public static EngineShaderProgram voidRedactionBody;
    @Nullable public static EngineShaderProgram voidRedactionHdr;

    // 终极 SA「空间破碎·万象裂隙」全管线破界着色器
    @Nullable public static EngineShaderProgram saGeoBody;
    @Nullable public static EngineShaderProgram saGeoHdr;
    @Nullable public static EngineShaderProgram saGeoWarp;
    @Nullable public static EngineShaderProgram saSkyFracture;
    @Nullable public static EngineShaderProgram saWorldShatter;
    @Nullable public static EngineShaderProgram saAct1Mirrors;
    @Nullable public static EngineShaderProgram saAct2StarCore;
    @Nullable public static EngineShaderProgram saAct3Blueprint;
    @Nullable public static EngineShaderProgram saAct4Zero;
    @Nullable public static EngineShaderProgram saAct5Supernova;
    @Nullable public static EngineShaderProgram saCinematicComposite;

    // 四维超立方体独立真维度（annihilationbladeex:tesseract_4d）
    @Nullable public static EngineShaderProgram tesseract4d;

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

    /** 在客户端资源重载完成且处于渲染线程时加载全部 80 组 Terminus Core 着色器。 */
    public static void onResourceReload(ResourceProvider provider) {
        releaseAll();
        loadedCount = 0;
        failures = 0;
        if (!EngineGlBackend.isOpenGlActive()) {
            AnnihilationBladeex.LOGGER.warn("[Terminus Engine] Non-OpenGL backend detected; skipping ab_* shader load.");
            return;
        }

        // 湮灭之刃零测地线电影级 HDR Tooltip 专属着色器（主黑洞着色器启用 MRT 双附件 outColor + outEmit）
        register(provider, "terminus/tooltip/ab_tooltip_blackhole", DefaultVertexFormat.POSITION, s -> {
            tooltipBlackHole = s;
            if (s != null) {
                EngineShaders.registerSceneDualEmitIfPresent(s);
            }
        });
        register(provider, "terminus/tooltip/ab_tooltip_hdr_post", DefaultVertexFormat.POSITION, s -> tooltipHdrPost = s);
        register(provider, "terminus/tooltip/ab_tooltip_shards", DefaultVertexFormat.ENTITY, s -> tooltipShards = s);
        register(provider, "terminus/tooltip/ab_tooltip_blade", DefaultVertexFormat.ENTITY, s -> tooltipBlade = s);
        register(provider, "terminus/tooltip/ab_tooltip_blade_wire", DefaultVertexFormat.ENTITY, s -> tooltipBladeWire = s);
        register(provider, "terminus/tooltip/ab_tooltip_causal_field", DefaultVertexFormat.POSITION, s -> tooltipCausalField = s);
        register(provider, "terminus/tooltip/ab_tooltip_resonance", DefaultVertexFormat.POSITION, s -> tooltipResonance = s);
        register(provider, "terminus/tooltip/ab_tooltip_resonance_geo", DefaultVertexFormat.ENTITY, s -> tooltipResonanceGeo = s);
        register(provider, "terminus/tooltip/ab_tooltip_law_post", DefaultVertexFormat.POSITION, s -> tooltipLawPost = s);
        register(provider, "terminus/tooltip/ab_tooltip_overlay", DefaultVertexFormat.POSITION, s -> tooltipOverlay = s);

        // 刀体渲染（静态绑定 GL_TEXTURE12 64³ Noise3D）
        registerNoise3d(provider, "terminus/blade/ab_blade_void", DefaultVertexFormat.ENTITY, s -> bladeVoid = s);
        registerNoise3d(provider, "terminus/blade/ab_blade_hdr", DefaultVertexFormat.ENTITY, s -> bladeHdr = s);
        registerNoise3d(provider, "terminus/blade/ab_blade_luminous", DefaultVertexFormat.ENTITY, s -> bladeLuminous = s);
        registerNoise3d(provider, "terminus/blade/ab_blade_luminous_hdr", DefaultVertexFormat.ENTITY, s -> bladeLuminousHdr = s);
        register(provider, "terminus/blade/ab_blade_shell", DefaultVertexFormat.ENTITY, s -> bladeShell = s);
        register(provider, "terminus/blade/ab_blade_shell_hdr", DefaultVertexFormat.ENTITY, s -> bladeShellHdr = s);

        // 破碎镜界常驻奇观（静态绑定 GL_TEXTURE12 64³ Noise3D）
        registerNoise3d(provider, "terminus/presence/ab_mirror_halo_body", DefaultVertexFormat.ENTITY, s -> mirrorHaloBody = s);
        registerNoise3d(provider, "terminus/presence/ab_mirror_halo_hdr", DefaultVertexFormat.ENTITY, s -> mirrorHaloHdr = s);

        // 空间玻璃撕裂刀光 × 3D 反曲幻影刃 × 45° 菱形圣物 GUI 光环
        registerNoise3d(provider, "terminus/slash/ab_slash_arc_body", DefaultVertexFormat.ENTITY, s -> slashArcBody = s);
        registerNoise3d(provider, "terminus/slash/ab_slash_arc", DefaultVertexFormat.ENTITY, s -> slashArc = s);
        registerNoise3d(provider, "terminus/phantom/ab_phantom_blade_body", DefaultVertexFormat.ENTITY, s -> phantomBladeBody = s);
        registerNoise3d(provider, "terminus/phantom/ab_phantom_blade_hdr", DefaultVertexFormat.ENTITY, s -> phantomBladeHdr = s);
        register(provider, "terminus/gui/ab_gui_halo", DefaultVertexFormat.POSITION_TEX, s -> guiHalo = s);
        register(provider, "terminus/gui/ab_gui_halo_overlay", DefaultVertexFormat.POSITION_TEX, s -> guiHaloOverlay = s);

        // SE 1 断空全套破界着色器
        register(provider, "terminus/world/ab_world_slice_chunk", DefaultVertexFormat.BLOCK, s -> {
            worldSliceChunk = s;
            WorldSliceController.bindChunkShader(s);
        });
        registerSceneDualNoise3d(provider, "terminus/dankong/ab_dankong_world_slice", s -> dankongWorldSlice = s);
        registerNoise3d(provider, "terminus/dankong/ab_dankong_portal_body", DefaultVertexFormat.ENTITY, s -> dankongPortalBody = s);
        registerNoise3d(provider, "terminus/dankong/ab_dankong_portal_hdr", DefaultVertexFormat.ENTITY, s -> dankongPortalHdr = s);
        registerNoise3d(provider, "terminus/dankong/ab_dankong_geo_body", DefaultVertexFormat.ENTITY, s -> dankongGeoBody = s);
        registerNoise3d(provider, "terminus/dankong/ab_dankong_geo_hdr", DefaultVertexFormat.ENTITY, s -> dankongGeoHdr = s);
        registerNoise3d(provider, "terminus/dankong/ab_dankong_entity_body", DefaultVertexFormat.ENTITY, s -> dankongEntityBody = s);
        registerNoise3d(provider, "terminus/dankong/ab_dankong_entity_hdr", DefaultVertexFormat.ENTITY, s -> dankongEntityHdr = s);

        // SE 2 裂界·神威破界着色器
        registerSceneDualNoise3d(provider, "terminus/world_rift/ab_world_rift_vortex", s -> worldRiftVortex = s);
        registerNoise3d(provider, "terminus/world_rift/ab_world_rift_geo_body", DefaultVertexFormat.ENTITY, s -> worldRiftGeoBody = s);
        registerNoise3d(provider, "terminus/world_rift/ab_world_rift_geo_hdr", DefaultVertexFormat.ENTITY, s -> worldRiftGeoHdr = s);
        registerNoise3d(provider, "terminus/world_rift/ab_world_rift_entity_body", DefaultVertexFormat.ENTITY, s -> worldRiftEntityBody = s);
        registerNoise3d(provider, "terminus/world_rift/ab_world_rift_entity_hdr", DefaultVertexFormat.ENTITY, s -> worldRiftEntityHdr = s);

        // SE 3 因果坍缩·时空裂痕破界着色器
        registerNoise3d(provider, "terminus/causality/ab_causality_rift_body", DefaultVertexFormat.ENTITY, s -> causalityRiftBody = s);
        registerNoise3d(provider, "terminus/causality/ab_causality_rift_hdr", DefaultVertexFormat.ENTITY, s -> causalityRiftHdr = s);
        registerNoise3d(provider, "terminus/causality/ab_causality_rift_warp", DefaultVertexFormat.ENTITY, s -> causalityRiftWarp = s);
        registerNoise3d(provider, "terminus/causality/ab_causality_devour_body", DefaultVertexFormat.ENTITY, s -> causalityDevourBody = s);
        registerNoise3d(provider, "terminus/causality/ab_causality_devour_hdr", DefaultVertexFormat.ENTITY, s -> causalityDevourHdr = s);

        // SE 4 归墟回响·因果反噬着色器
        registerNoise3d(provider, "terminus/echo/ab_echo_mirror_body", DefaultVertexFormat.ENTITY, s -> echoMirrorBody = s);
        registerNoise3d(provider, "terminus/echo/ab_echo_mirror_hdr", DefaultVertexFormat.ENTITY, s -> echoMirrorHdr = s);
        register(provider, "terminus/echo/ab_echo_mirror_warp", DefaultVertexFormat.ENTITY, s -> echoMirrorWarp = s);
        registerNoise3d(provider, "terminus/echo/ab_echo_chain_body", DefaultVertexFormat.ENTITY, s -> echoChainBody = s);
        registerNoise3d(provider, "terminus/echo/ab_echo_chain_hdr", DefaultVertexFormat.ENTITY, s -> echoChainHdr = s);
        registerNoise3d(provider, "terminus/echo/ab_echo_ghost_body", DefaultVertexFormat.ENTITY, s -> echoGhostBody = s);
        registerNoise3d(provider, "terminus/echo/ab_echo_ghost_hdr", DefaultVertexFormat.ENTITY, s -> echoGhostHdr = s);
        registerNoise3d(provider, "terminus/echo/ab_echo_slash_body", DefaultVertexFormat.ENTITY, s -> echoSlashBody = s);
        registerNoise3d(provider, "terminus/echo/ab_echo_slash_hdr", DefaultVertexFormat.ENTITY, s -> echoSlashHdr = s);
        register(provider, "terminus/echo/ab_echo_slash_warp", DefaultVertexFormat.ENTITY, s -> echoSlashWarp = s);

        // SE 5 幻影审判·千刃星流着色器
        registerNoise3d(provider, "terminus/judgement/ab_judgement_blade_body", DefaultVertexFormat.ENTITY, s -> judgementBladeBody = s);
        registerNoise3d(provider, "terminus/judgement/ab_judgement_blade_hdr", DefaultVertexFormat.ENTITY, s -> judgementBladeHdr = s);
        registerNoise3d(provider, "terminus/judgement/ab_judgement_geo_body", DefaultVertexFormat.ENTITY, s -> judgementGeoBody = s);
        registerNoise3d(provider, "terminus/judgement/ab_judgement_geo_hdr", DefaultVertexFormat.ENTITY, s -> judgementGeoHdr = s);
        register(provider, "terminus/judgement/ab_judgement_geo_warp", DefaultVertexFormat.ENTITY, s -> judgementGeoWarp = s);
        registerNoise3d(provider, "terminus/judgement/ab_judgement_glass_body", DefaultVertexFormat.ENTITY, s -> judgementGlassBody = s);
        registerNoise3d(provider, "terminus/judgement/ab_judgement_glass_hdr", DefaultVertexFormat.ENTITY, s -> judgementGlassHdr = s);
        registerSceneDualNoise3d(provider, "terminus/judgement/ab_judgement_shatter", s -> judgementShatter = s);

        // SE 6 虚无权域·万象湮灭着色器
        register(provider, "terminus/void_dominion/ab_void_world_chunk", DefaultVertexFormat.BLOCK, s -> {
            voidWorldChunk = s;
            WorldSliceController.bindBlueprintChunkShader(s);
        });
        registerSceneDualNoise3d(provider, "terminus/void_dominion/ab_void_dominion_scene", s -> voidDominionScene = s);
        registerNoise3d(provider, "terminus/void_dominion/ab_void_monolith_body", DefaultVertexFormat.ENTITY, s -> voidMonolithBody = s);
        registerNoise3d(provider, "terminus/void_dominion/ab_void_monolith_hdr", DefaultVertexFormat.ENTITY, s -> voidMonolithHdr = s);
        register(provider, "terminus/void_dominion/ab_void_entity_body", DefaultVertexFormat.ENTITY, s -> voidEntityBody = s);
        register(provider, "terminus/void_dominion/ab_void_entity_hdr", DefaultVertexFormat.ENTITY, s -> voidEntityHdr = s);
        register(provider, "terminus/void_dominion/ab_void_redaction_body", DefaultVertexFormat.ENTITY, s -> {
            voidRedactionBody = s;
            EngineShaders.bindStaticSamplerUnit(s, "AtlasTex", GlGuard.WING_ATLAS_UNIT);
        });
        register(provider, "terminus/void_dominion/ab_void_redaction_hdr", DefaultVertexFormat.ENTITY, s -> {
            voidRedactionHdr = s;
            EngineShaders.bindStaticSamplerUnit(s, "AtlasTex", GlGuard.WING_ATLAS_UNIT);
        });

        // SA「空间破碎·万象裂隙」全套着色器（11 套 OpenGL 3.2 Core 程序）
        registerNoise3d(provider, "terminus/spatial_fracture/ab_sa_geo_body", DefaultVertexFormat.ENTITY, s -> saGeoBody = s);
        registerNoise3d(provider, "terminus/spatial_fracture/ab_sa_geo_hdr", DefaultVertexFormat.ENTITY, s -> saGeoHdr = s);
        register(provider, "terminus/spatial_fracture/ab_sa_geo_warp", DefaultVertexFormat.ENTITY, s -> saGeoWarp = s);
        registerSceneDualNoise3d(provider, "terminus/spatial_fracture/ab_sa_sky_fracture", s -> saSkyFracture = s);
        registerSceneDualNoise3d(provider, "terminus/spatial_fracture/ab_sa_world_shatter", s -> saWorldShatter = s);
        registerSceneDualNoise3d(provider, "terminus/spatial_fracture/ab_sa_act1_mirrors", s -> saAct1Mirrors = s);
        registerSceneDualNoise3d(provider, "terminus/spatial_fracture/ab_sa_act2_starcore", s -> saAct2StarCore = s);
        registerSceneDualNoise3d(provider, "terminus/spatial_fracture/ab_sa_act3_blueprint", s -> saAct3Blueprint = s);
        registerSceneDualNoise3d(provider, "terminus/spatial_fracture/ab_sa_act4_zero", s -> saAct4Zero = s);
        registerSceneDualNoise3d(provider, "terminus/spatial_fracture/ab_sa_act5_supernova", s -> saAct5Supernova = s);
        register(provider, "terminus/spatial_fracture/ab_sa_cinematic_composite", DefaultVertexFormat.POSITION, s -> saCinematicComposite = s);

        // 四维超立方体真维度（双输出 MRT + Noise3D + GL_TEXTURE15 冻结世界切片快照）
        registerSceneDualNoise3d(provider, "terminus/tesseract/ab_tesseract_4d", s -> {
            tesseract4d = s;
            EngineShaders.bindStaticSamplerUnit(s, "WorldSnapshotTex", GlGuard.WORLD_CAPTURE_UNIT);
        });

        for (int i = 0; i < RELOAD_LISTENERS.size(); i++) {
            RELOAD_LISTENERS.get(i).accept(provider);
        }
        TerminusRenderModule.INSTANCE.onTerminusShadersReloaded();
        AnnihilationBladeex.LOGGER.info(
                "[Terminus Engine] Shader reload finished: loaded={}, fail={}.",
                loadedCount, failures
        );
    }

    private static void releaseAll() {
        for (int i = 0; i < OWNED_PROGRAMS.size(); i++) {
            EngineShaderProgram program = OWNED_PROGRAMS.get(i);
            if (program != null) {
                program.close();
            }
        }
        OWNED_PROGRAMS.clear();
        WorldSliceController.bindChunkShader(null);
        WorldSliceController.bindBlueprintChunkShader(null);

        tooltipBlackHole = null;
        tooltipHdrPost = null;
        tooltipShards = null;
        tooltipBlade = null;
        tooltipBladeWire = null;
        tooltipCausalField = null;
        tooltipResonance = null;
        tooltipResonanceGeo = null;
        tooltipLawPost = null;
        tooltipOverlay = null;
        bladeVoid = null;
        bladeHdr = null;
        bladeLuminous = null;
        bladeLuminousHdr = null;
        bladeShell = null;
        bladeShellHdr = null;
        mirrorHaloBody = null;
        mirrorHaloHdr = null;
        slashArcBody = null;
        slashArc = null;
        phantomBladeBody = null;
        phantomBladeHdr = null;
        guiHalo = null;
        guiHaloOverlay = null;
        worldSliceChunk = null;
        dankongWorldSlice = null;
        dankongPortalBody = null;
        dankongPortalHdr = null;
        dankongGeoBody = null;
        dankongGeoHdr = null;
        dankongEntityBody = null;
        dankongEntityHdr = null;
        worldRiftVortex = null;
        worldRiftGeoBody = null;
        worldRiftGeoHdr = null;
        worldRiftEntityBody = null;
        worldRiftEntityHdr = null;
        causalityRiftBody = null;
        causalityRiftHdr = null;
        causalityRiftWarp = null;
        causalityDevourBody = null;
        causalityDevourHdr = null;
        echoMirrorBody = null;
        echoMirrorHdr = null;
        echoMirrorWarp = null;
        echoChainBody = null;
        echoChainHdr = null;
        echoGhostBody = null;
        echoGhostHdr = null;
        echoSlashBody = null;
        echoSlashHdr = null;
        echoSlashWarp = null;
        judgementBladeBody = null;
        judgementBladeHdr = null;
        judgementGeoBody = null;
        judgementGeoHdr = null;
        judgementGeoWarp = null;
        judgementGlassBody = null;
        judgementGlassHdr = null;
        judgementShatter = null;
        voidWorldChunk = null;
        voidDominionScene = null;
        voidMonolithBody = null;
        voidMonolithHdr = null;
        voidEntityBody = null;
        voidEntityHdr = null;
        voidRedactionBody = null;
        voidRedactionHdr = null;
        saGeoBody = null;
        saGeoHdr = null;
        saGeoWarp = null;
        saSkyFracture = null;
        saWorldShatter = null;
        saAct1Mirrors = null;
        saAct2StarCore = null;
        saAct3Blueprint = null;
        saAct4Zero = null;
        saAct5Supernova = null;
        saCinematicComposite = null;
        tesseract4d = null;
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
            loadedCount++;
            sink.accept(program);
        } catch (IOException | RuntimeException exception) {
            failures++;
            sink.accept(null);
            AnnihilationBladeex.LOGGER.error("[Terminus Engine] Failed to load shader {}: {}", name, exception.toString());
        }
    }

    private static void registerNoise3d(
            ResourceProvider provider, String name, VertexFormat format, Consumer<EngineShaderProgram> sink
    ) {
        register(provider, name, format, shader -> {
            sink.accept(shader);
            EngineShaders.bindStaticSamplerUnit(shader, "Noise3D", GlGuard.NOISE3D_UNIT);
        });
    }

    private static void registerSceneDualNoise3d(
            ResourceProvider provider, String name, Consumer<EngineShaderProgram> sink
    ) {
        register(provider, name, DefaultVertexFormat.POSITION, shader -> {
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
