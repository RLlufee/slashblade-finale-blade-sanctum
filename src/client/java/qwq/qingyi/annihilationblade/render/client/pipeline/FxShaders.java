package qwq.qingyi.annihilationblade.render.client.pipeline;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.FxGeometry;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexFormats;

/**
 * 旧版特效管线全部 18 组核心着色器注册中心（26.1.2 {@link EngineShaderProgram} 版）。
 * <p>
 * 由客户端 {@code ResourceLoader} 资源重载回调在渲染线程统一驱动加载与热重载；
 * 每次重载前自动释放旧 GL 程序句柄杜绝泄漏。
 */
public final class FxShaders {
    @Nullable public static EngineShaderProgram world;
    @Nullable public static EngineShaderProgram depthCopy;
    @Nullable public static EngineShaderProgram bloomDown;
    @Nullable public static EngineShaderProgram bloomUp;
    @Nullable public static EngineShaderProgram composite;
    @Nullable public static EngineShaderProgram fractureScene;
    @Nullable public static EngineShaderProgram fractureVolume;
    @Nullable public static EngineShaderProgram descentScene;
    @Nullable public static EngineShaderProgram descentVolume;
    @Nullable public static EngineShaderProgram bloodScene;
    @Nullable public static EngineShaderProgram bloodVolume;
    @Nullable public static EngineShaderProgram sliceScene;
    @Nullable public static EngineShaderProgram woundScene;
    @Nullable public static EngineShaderProgram woundVolume;
    @Nullable public static EngineShaderProgram foldScene;
    @Nullable public static EngineShaderProgram foldVolume;
    @Nullable public static EngineShaderProgram eraseScene;
    @Nullable public static EngineShaderProgram eraseVolume;

    private static final List<EngineShaderProgram> OWNED_PROGRAMS = new ArrayList<>(18);
    private static int failures;

    private FxShaders() {
    }

    /** 在客户端资源重载完成且处于渲染线程时编译并注册全部 18 组 {@code fx/*} 着色器。 */
    public static void onResourceReload(ResourceProvider provider) {
        releaseAll();
        failures = 0;

        if (!EngineGlBackend.isOpenGlActive()) {
            AnnihilationBladeex.LOGGER.warn("[AnnihilationBlade FX] OpenGL backend inactive; skipping fx shader compilation.");
            FxPipeline.INSTANCE.onShadersReloaded();
            return;
        }

        register(provider, "fx/fx_world", EngineVertexFormats.POSITION_COLOR_TEX, shader -> world = shader);
        FxGeometry.setDefaultWorldShaderSupplier(() -> world);
        register(provider, "fx/fx_depth_copy", DefaultVertexFormat.POSITION, shader -> depthCopy = shader);
        register(provider, "fx/fx_bloom_down", DefaultVertexFormat.POSITION, shader -> bloomDown = shader);
        register(provider, "fx/fx_bloom_up", DefaultVertexFormat.POSITION, shader -> bloomUp = shader);
        register(provider, "fx/fx_composite", DefaultVertexFormat.POSITION, shader -> composite = shader);
        register(provider, "fx/fx_fracture_scene", DefaultVertexFormat.POSITION, shader -> fractureScene = shader);
        register(provider, "fx/fx_fracture_volume", DefaultVertexFormat.POSITION, shader -> fractureVolume = shader);
        register(provider, "fx/fx_descent_scene", DefaultVertexFormat.POSITION, shader -> descentScene = shader);
        register(provider, "fx/fx_descent_volume", DefaultVertexFormat.POSITION, shader -> descentVolume = shader);
        register(provider, "fx/fx_blood_scene", DefaultVertexFormat.POSITION, shader -> bloodScene = shader);
        register(provider, "fx/fx_blood_volume", DefaultVertexFormat.POSITION, shader -> bloodVolume = shader);
        register(provider, "fx/fx_slice_scene", DefaultVertexFormat.POSITION, shader -> sliceScene = shader);
        register(provider, "fx/fx_wound_scene", DefaultVertexFormat.POSITION, shader -> woundScene = shader);
        register(provider, "fx/fx_wound_volume", DefaultVertexFormat.POSITION, shader -> woundVolume = shader);
        register(provider, "fx/fx_fold_scene", DefaultVertexFormat.POSITION, shader -> foldScene = shader);
        register(provider, "fx/fx_fold_volume", DefaultVertexFormat.POSITION, shader -> foldVolume = shader);
        register(provider, "fx/fx_erase_scene", DefaultVertexFormat.POSITION, shader -> eraseScene = shader);
        register(provider, "fx/fx_erase_volume", DefaultVertexFormat.POSITION, shader -> eraseVolume = shader);

        if (failures == 0) {
            AnnihilationBladeex.LOGGER.info(
                    "[AnnihilationBlade FX] All {} renderer shaders loaded (0 fail).",
                    OWNED_PROGRAMS.size()
            );
        } else {
            AnnihilationBladeex.LOGGER.error(
                    "[AnnihilationBlade FX] Loaded {}/18 renderer shaders ({} failed).",
                    OWNED_PROGRAMS.size(), failures
            );
        }
        FxPipeline.INSTANCE.onShadersReloaded();
    }

    private static void register(
            ResourceProvider provider,
            String name,
            VertexFormat format,
            Consumer<EngineShaderProgram> sink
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
            AnnihilationBladeex.LOGGER.error("[AnnihilationBlade FX] Failed to load shader {}: {}", name, exception.toString());
        }
    }

    private static void releaseAll() {
        for (EngineShaderProgram program : OWNED_PROGRAMS) {
            if (program != null) {
                program.close();
            }
        }
        OWNED_PROGRAMS.clear();
        world = null;
        depthCopy = null;
        bloomDown = null;
        bloomUp = null;
        composite = null;
        fractureScene = null;
        fractureVolume = null;
        descentScene = null;
        descentVolume = null;
        bloodScene = null;
        bloodVolume = null;
        sliceScene = null;
        woundScene = null;
        woundVolume = null;
        foldScene = null;
        foldVolume = null;
        eraseScene = null;
        eraseVolume = null;
    }

    /** 渲染器运行所需的核心着色器是否齐全。 */
    public static boolean coreReady() {
        return world != null && depthCopy != null && composite != null;
    }

    public static int failureCount() {
        return failures;
    }
}
