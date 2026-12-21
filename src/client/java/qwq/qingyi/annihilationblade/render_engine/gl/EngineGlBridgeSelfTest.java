package qwq.qingyi.annihilationblade.render_engine.gl;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

/**
 * Phase 2 阶段性实机 OpenGL 硬件自检（仅用于验证 {@code EngineGlBridge} 全链路在 74 模组真机环境下零错误通过；
 * Phase 3 接入正式 {@code EngineShaders} / {@code FxShaders} 与 {@code EnginePipeline} 后移除）。
 */
public final class EngineGlBridgeSelfTest {
    private enum FormatKind {
        POSITION(DefaultVertexFormat.POSITION),
        POSITION_TEX(DefaultVertexFormat.POSITION_TEX),
        POSITION_COLOR_TEX(EngineVertexFormats.POSITION_COLOR_TEX),
        CAPTURE_BLOCK(EngineVertexFormats.CAPTURE_BLOCK),
        ENTITY(EngineVertexFormats.ENTITY);

        final VertexFormat format;

        FormatKind(VertexFormat format) {
            this.format = format;
        }
    }

    private EngineGlBridgeSelfTest() {
    }

    /** 在客户端资源重载完成时触发，确保位于渲染线程且 OpenGL 上下文已建立。 */
    public static void runAfterReload(ResourceManager resourceManager) {
        if (resourceManager == null) {
            return;
        }
        Runnable task = () -> executeOnRenderThread(resourceManager);
        if (RenderSystem.isOnRenderThread() && RenderSystem.tryGetDevice() != null) {
            task.run();
        } else {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(task);
            }
        }
    }

    private static void executeOnRenderThread(ResourceManager resourceManager) {
        if (!EngineGlBackend.isOpenGlActive()) {
            AnnihilationBladeex.LOGGER.error("[EngineGlBridge] Self-test FAILED: OpenGL backend inactive or ClassTweaker access failed.");
            return;
        }

        // 1. 扫描全部 Phase 2 核心/FX/Stellaris 着色器 JSON 并通过 EngineShaderProgram 真机编译链接
        Map<Identifier, Resource> allJson = new TreeMap<>(resourceManager.listResources(
                "shaders/core",
                id -> AnnihilationBladeex.MOD_ID.equals(id.getNamespace()) && id.getPath().endsWith(".json")
        ));

        int totalShaders = 0;
        int passedShaders = 0;
        int failedShaders = 0;
        Map<FormatKind, EngineShaderProgram> formatSamples = new EnumMap<>(FormatKind.class);

        try {
            for (Map.Entry<Identifier, Resource> entry : allJson.entrySet()) {
                Identifier fullLoc = entry.getKey();
                String path = fullLoc.getPath();
                if (!path.startsWith("shaders/core/") || !path.endsWith(".json")) {
                    continue;
                }
                String shaderPath = path.substring("shaders/core/".length(), path.length() - ".json".length());
                Identifier shaderId = Identifier.fromNamespaceAndPath(fullLoc.getNamespace(), shaderPath);
                totalShaders++;

                try {
                    FormatKind kind = detectFormatKind(entry.getValue());
                    EngineShaderProgram prog = new EngineShaderProgram(resourceManager, shaderId, kind.format);
                    passedShaders++;
                    if (!formatSamples.containsKey(kind)) {
                        formatSamples.put(kind, prog);
                    } else {
                        prog.close();
                    }
                } catch (Throwable error) {
                    failedShaders++;
                    AnnihilationBladeex.LOGGER.error("[EngineGlBridge] Self-test shader compile failed ({}): {}", shaderId, error.toString());
                }
            }

            // 2. 在 GlGuard + RenderFence 保护下，用全部 5 种 VertexFormat 对 1x1 离屏 RGBA16F FBO 执行真机绘制自检
            int formatsDrawn = 0;
            int glError = 0;
            drainGlErrors();

            GlGuard guard = GlGuard.capture();
            int tempTex = 0;
            int tempFbo = 0;
            try (RenderFence fence = RenderFence.enterWithProjection("phase2_selftest")) {
                tempTex = GL11.glGenTextures();
                EngineGlState.bindTexture2D(0, tempTex);
                try (GlGuard.UnpackStateGuard ignored = GlGuard.saveAndResetUnpackState(4)) {
                    GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, 1, 1, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
                }
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

                tempFbo = GL30.glGenFramebuffers();
                EngineGlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, tempFbo);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tempTex, 0);
                int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
                if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("Offscreen test FBO incomplete: 0x" + Integer.toHexString(status));
                }

                EngineGlState.viewport(0, 0, 1, 1);
                EngineGlState.disableDepthTest();
                EngineGlState.disableCull();
                EngineGlState.enableBlend();
                EngineGlState.defaultBlendFunc();
                EngineGlState.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
                EngineGlState.clear(GL11.GL_COLOR_BUFFER_BIT);

                Matrix4f identity = new Matrix4f().identity();
                for (FormatKind kind : FormatKind.values()) {
                    EngineShaderProgram sample = formatSamples.get(kind);
                    if (sample == null) {
                        continue;
                    }
                    drawTestQuad(kind, sample, identity);
                    formatsDrawn++;
                }

                int errInGuard = GL11.glGetError();
                if (errInGuard != GL11.GL_NO_ERROR) {
                    glError = errInGuard;
                }
            } catch (Throwable error) {
                AnnihilationBladeex.LOGGER.error("[EngineGlBridge] Offscreen FBO draw self-test failed: {}", error.toString());
                glError = -1;
            } finally {
                if (tempFbo > 0) {
                    GL30.glDeleteFramebuffers(tempFbo);
                }
                if (tempTex > 0) {
                    GL11.glDeleteTextures(tempTex);
                }
                guard.restore();
            }

            int errAfterRestore = GL11.glGetError();
            if (glError == 0 && errAfterRestore != GL11.GL_NO_ERROR) {
                glError = errAfterRestore;
            }

            int mainFbo = EngineGlBackend.mainTargetFboId();
            boolean irisLoaded = FxCompat.isIrisLoaded();
            boolean irisRevZ = FxCompat.isReverseZ();
            boolean ifLoaded = ImmediatelyFastCompat.isLoaded();

            if (failedShaders == 0 && totalShaders >= 124 && formatsDrawn == FormatKind.values().length && glError == 0) {
                AnnihilationBladeex.LOGGER.info(
                        "[EngineGlBridge] Self-test PASSED: backend=OpenGL, shaders={}/{} (0 fail), formats={}/{}, glError=0, mainFbo={}, irisLoaded={}, reverseZ={}, ifLoaded={}.",
                        passedShaders, totalShaders, formatsDrawn, FormatKind.values().length,
                        mainFbo, irisLoaded, irisRevZ, ifLoaded
                );
            } else {
                AnnihilationBladeex.LOGGER.error(
                        "[EngineGlBridge] Self-test FAILED: shaders={}/{} (fail={}), formats={}/{}, glError=0x{}",
                        passedShaders, totalShaders, failedShaders, formatsDrawn, FormatKind.values().length,
                        Integer.toHexString(glError)
                );
            }
        } finally {
            for (EngineShaderProgram prog : formatSamples.values()) {
                prog.close();
            }
            formatSamples.clear();
            EngineVertexFormats.destroyImmediateBuffer();
        }
    }

    private static void drawTestQuad(FormatKind kind, EngineShaderProgram shader, Matrix4f identity) {
        try (ByteBufferBuilder allocator = new ByteBufferBuilder(4096);
             EngineVertexBuffer vbo = new EngineVertexBuffer()) {
            BufferBuilder bb = new BufferBuilder(allocator, VertexFormat.Mode.QUADS, kind.format);
            float[][] coords = {
                    {-1.0F, -1.0F, 0.0F, 0.0F},
                    {1.0F, -1.0F, 1.0F, 0.0F},
                    {1.0F, 1.0F, 1.0F, 1.0F},
                    {-1.0F, 1.0F, 0.0F, 1.0F}
            };
            for (float[] c : coords) {
                bb.addVertex(c[0], c[1], 0.0F);
                switch (kind) {
                    case POSITION -> {
                    }
                    case POSITION_TEX -> bb.setUv(c[2], c[3]);
                    case POSITION_COLOR_TEX -> bb.setColor(255, 255, 255, 255).setUv(c[2], c[3]);
                    case CAPTURE_BLOCK -> bb.setColor(255, 255, 255, 255).setUv(c[2], c[3]).setUv2(240, 240).setNormal(0.0F, 1.0F, 0.0F);
                    case ENTITY -> bb.setColor(255, 255, 255, 255).setUv(c[2], c[3]).setUv1(0, 10).setUv2(240, 240).setNormal(0.0F, 1.0F, 0.0F);
                }
            }
            MeshData mesh = bb.buildOrThrow();
            vbo.bind();
            vbo.upload(mesh);
            vbo.drawWithShader(identity, identity, shader);
            EngineVertexBuffer.unbind();
        }
    }

    private static FormatKind detectFormatKind(Resource jsonResource) throws Exception {
        try (Reader reader = jsonResource.openAsReader()) {
            JsonObject obj = JsonParser.parseReader(reader).getAsJsonObject();
            List<String> attrs = new ArrayList<>();
            if (obj.has("attributes") && obj.get("attributes").isJsonArray()) {
                JsonArray arr = obj.getAsJsonArray("attributes");
                for (int i = 0; i < arr.size(); i++) {
                    attrs.add(arr.get(i).getAsString());
                }
            }
            if (attrs.equals(List.of("Position", "Color", "UV0", "UV1", "UV2", "Normal"))) {
                return FormatKind.ENTITY;
            }
            if (attrs.equals(List.of("Position", "Color", "UV0", "UV2", "Normal"))) {
                return FormatKind.CAPTURE_BLOCK;
            }
            if (attrs.equals(List.of("Position", "Color", "UV0"))) {
                return FormatKind.POSITION_COLOR_TEX;
            }
            if (attrs.equals(List.of("Position", "UV0"))) {
                return FormatKind.POSITION_TEX;
            }
            return FormatKind.POSITION;
        }
    }

    private static void drainGlErrors() {
        for (int i = 0; i < 16; i++) {
            if (GL11.glGetError() == GL11.GL_NO_ERROR) {
                break;
            }
        }
    }
}
