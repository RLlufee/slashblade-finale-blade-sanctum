package qwq.qingyi.annihilationblade.render_engine.gl;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

/**
 * 26.1.2 自研 OpenGL 3.2 Core 着色器程序桥接类（替代已移除的 {@code net.minecraft.client.renderer.ShaderInstance}）。
 * <p>
 * <ul>
 *   <li>直接读取原版 1.20/1.21 风格的 {@code assets/<ns>/shaders/core/<path>.json} + {@code .vsh/.fsh}，
 *       无需将 204 组着色器改写为 UBO 或 {@code RenderPipeline}；</li>
 *   <li>使用 26.1.2 内置 {@link GlslPreprocessor} 递归展开 {@code #moj_import}，并内置旧式 {@code fog.glsl}/{@code light.glsl}
 *       GLSL 150 兼容垫片以供 Phase 7 复用；</li>
 *   <li>链接前按 {@link VertexFormat#getElementAttributeNames()} 顺序精确绑定顶点属性槽位，与 {@link EngineVertexBuffer} 100% 对齐；</li>
 *   <li>{@link #apply()} 与 {@link #clear()} 全程经由 {@link EngineGlState} / {@code GlStateManager} 同步 Mojang、Iris 与 ImmediatelyFast 缓存。</li>
 * </ul>
 */
public final class EngineShaderProgram implements AutoCloseable {
    /** 兼容旧版 1.20/1.21 着色器的极简 GLSL 150 fog.glsl 垫片（仅在非 26.1 UBO 风格的旧着色器请求时使用）。 */
    private static final String LEGACY_FOG_GLSL = """
            vec4 linear_fog(vec4 inColor, float vertexDistance, float fogStart, float fogEnd, vec4 fogColor) {
                if (vertexDistance <= fogStart) {
                    return inColor;
                }
                float fogValue = vertexDistance < fogEnd ? smoothstep(fogStart, fogEnd, vertexDistance) : 1.0;
                return vec4(mix(inColor.rgb, fogColor.rgb, fogValue * fogColor.a), inColor.a);
            }
            float fog_distance(vec3 pos, int shape) {
                if (shape == 0) {
                    return length(pos);
                } else {
                    float distXZ = length(pos.xz);
                    float distY = abs(pos.y);
                    return max(distXZ, distY);
                }
            }
            """;

    /** 兼容旧版 1.20/1.21 着色器的极简 GLSL 150 light.glsl 垫片。 */
    private static final String LEGACY_LIGHT_GLSL = """
            vec4 minecraft_sample_lightmap(sampler2D lightMap, ivec2 uv) {
                return texture(lightMap, clamp(uv / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)));
            }
            """;

    private final String name;
    private final VertexFormat vertexFormat;
    private final List<String> samplerNames = new ArrayList<>();
    private final List<Integer> samplerLocations = new ArrayList<>();
    private final Map<String, Object> samplerMap = new HashMap<>();
    private final List<EngineUniform> uniforms = new ArrayList<>();
    private final Map<String, EngineUniform> uniformMap = new HashMap<>();

    private int programId;
    private boolean closed;

    // 与 1.21.1 ShaderInstance 保持一致的标准 Uniform 公共字段
    @Nullable public final EngineUniform MODEL_VIEW_MATRIX;
    @Nullable public final EngineUniform PROJECTION_MATRIX;
    @Nullable public final EngineUniform COLOR_MODULATOR;
    @Nullable public final EngineUniform FOG_START;
    @Nullable public final EngineUniform FOG_END;
    @Nullable public final EngineUniform FOG_COLOR;
    @Nullable public final EngineUniform FOG_SHAPE;
    @Nullable public final EngineUniform GAME_TIME;
    @Nullable public final EngineUniform SCREEN_SIZE;
    @Nullable public final EngineUniform CHUNK_OFFSET;

    public EngineShaderProgram(ResourceProvider provider, Identifier id, VertexFormat vertexFormat) throws IOException {
        RenderSystem.assertOnRenderThread();
        this.name = id.toString();
        this.vertexFormat = vertexFormat;

        Identifier jsonLoc = Identifier.fromNamespaceAndPath(id.getNamespace(), "shaders/core/" + id.getPath() + ".json");
        JsonObject root = readJson(provider, jsonLoc);

        String vertRef = root.get("vertex").getAsString();
        String fragRef = root.get("fragment").getAsString();

        if (root.has("samplers") && root.get("samplers").isJsonArray()) {
            for (JsonElement elem : root.getAsJsonArray("samplers")) {
                JsonObject sObj = elem.getAsJsonObject();
                this.samplerNames.add(sObj.get("name").getAsString());
            }
        }

        if (root.has("uniforms") && root.get("uniforms").isJsonArray()) {
            for (JsonElement elem : root.getAsJsonArray("uniforms")) {
                parseUniform(elem.getAsJsonObject());
            }
        }

        String vertSource = loadAndPreprocessShader(provider, resolveShaderFile(vertRef, ".vsh"));
        String fragSource = loadAndPreprocessShader(provider, resolveShaderFile(fragRef, ".fsh"));

        int vs = 0;
        int fs = 0;
        int prog = 0;
        try {
            vs = compileStage(vertRef + ".vsh", GL20.GL_VERTEX_SHADER, vertSource);
            fs = compileStage(fragRef + ".fsh", GL20.GL_FRAGMENT_SHADER, fragSource);

            prog = GL20.glCreateProgram();
            if (prog <= 0) {
                throw new IOException("glCreateProgram returned 0 for " + this.name);
            }
            GL20.glAttachShader(prog, vs);
            GL20.glAttachShader(prog, fs);

            // 严格按 VertexFormat 属性顺序绑定顶点输入槽位，与 EngineVertexBuffer VAO 索引 1:1 匹配
            List<String> attrNames = vertexFormat.getElementAttributeNames();
            for (int i = 0; i < attrNames.size(); i++) {
                GL20.glBindAttribLocation(prog, i, attrNames.get(i));
            }

            GL20.glLinkProgram(prog);
            if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                String log = GL20.glGetProgramInfoLog(prog, 8192);
                throw new IOException("Shader link failed for " + this.name + ":\n" + log);
            }
            this.programId = prog;
            prog = 0;
        } finally {
            if (prog != 0) {
                GL20.glDeleteProgram(prog);
            }
            if (vs != 0) {
                GL20.glDeleteShader(vs);
            }
            if (fs != 0) {
                GL20.glDeleteShader(fs);
            }
        }

        this.MODEL_VIEW_MATRIX = this.getUniform("ModelViewMat");
        this.PROJECTION_MATRIX = this.getUniform("ProjMat");
        this.COLOR_MODULATOR = this.getUniform("ColorModulator");
        this.FOG_START = this.getUniform("FogStart");
        this.FOG_END = this.getUniform("FogEnd");
        this.FOG_COLOR = this.getUniform("FogColor");
        this.FOG_SHAPE = this.getUniform("FogShape");
        this.GAME_TIME = this.getUniform("GameTime");
        this.SCREEN_SIZE = this.getUniform("ScreenSize");
        this.CHUNK_OFFSET = this.getUniform("ChunkOffset");

        this.refreshLocations();
    }

    private void parseUniform(JsonObject obj) {
        String uName = obj.get("name").getAsString();
        String uTypeStr = obj.get("type").getAsString();
        int uCount = obj.get("count").getAsInt();
        int uType = EngineUniform.parseType(uTypeStr, uCount);
        EngineUniform u = new EngineUniform(uName, uType, uCount);

        if (obj.has("values") && obj.get("values").isJsonArray()) {
            JsonArray arr = obj.getAsJsonArray("values");
            float[] vals = new float[arr.size()];
            for (int i = 0; i < arr.size(); i++) {
                vals[i] = arr.get(i).getAsFloat();
            }
            if (uType <= EngineUniform.TYPE_INT4) {
                switch (vals.length) {
                    case 1 -> u.set((int) vals[0]);
                    case 2 -> u.set((int) vals[0], (int) vals[1]);
                    case 3 -> u.set((int) vals[0], (int) vals[1], (int) vals[2]);
                    default -> {
                        if (vals.length >= 4) {
                            u.set((int) vals[0], (int) vals[1], (int) vals[2], (int) vals[3]);
                        }
                    }
                }
            } else {
                u.set(vals);
            }
        }

        this.uniforms.add(u);
        this.uniformMap.put(uName, u);
    }

    /** 链接或 MRT {@code glBindFragDataLocation} 重链后刷新全部 Uniform 与 Sampler 位置，无需反射。 */
    public void refreshLocations() {
        if (this.closed || this.programId <= 0) {
            return;
        }
        this.samplerLocations.clear();
        for (String sName : this.samplerNames) {
            int loc = GL20.glGetUniformLocation(this.programId, sName);
            this.samplerLocations.add(loc);
        }
        for (EngineUniform u : this.uniforms) {
            int loc = GL20.glGetUniformLocation(this.programId, u.getName());
            u.setLocation(loc);
        }
    }

    public int getId() {
        return this.programId;
    }

    public String getName() {
        return this.name;
    }

    public VertexFormat getVertexFormat() {
        return this.vertexFormat;
    }

    public boolean isClosed() {
        return this.closed || this.programId <= 0;
    }

    @Nullable
    public EngineUniform getUniform(String name) {
        return this.uniformMap.get(name);
    }

    /** 永不返回 null；若着色器未声明或被驱动裁掉，返回零开销 {@link EngineUniform#DUMMY}。 */
    public EngineUniform safeGetUniform(String name) {
        EngineUniform u = this.uniformMap.get(name);
        return u != null ? u : EngineUniform.DUMMY;
    }

    /** 绑定采样器来源（支持 Integer GL 纹理 ID、GpuTexture、GpuTextureView、AbstractTexture、RenderTarget、Identifier）。 */
    public void setSampler(String name, Object textureOrId) {
        if (textureOrId == null) {
            this.samplerMap.remove(name);
        } else {
            this.samplerMap.put(name, textureOrId);
        }
    }

    /** 为 {@link EngineVertexBuffer#drawWithShader} 填充标准矩阵、颜色、分辨率与缺省纹理槽。 */
    public void setDefaultUniforms(Matrix4fc modelView, Matrix4fc projection) {
        if (this.MODEL_VIEW_MATRIX != null) {
            this.MODEL_VIEW_MATRIX.set(modelView);
        }
        if (this.PROJECTION_MATRIX != null) {
            this.PROJECTION_MATRIX.set(projection);
        }
        if (this.COLOR_MODULATOR != null) {
            float[] c = EngineGlState.getShaderColor();
            this.COLOR_MODULATOR.set(c[0], c[1], c[2], c[3]);
        }
        if (this.SCREEN_SIZE != null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getWindow() != null) {
                this.SCREEN_SIZE.set((float) mc.getWindow().getWidth(), (float) mc.getWindow().getHeight());
            }
        }
        for (int i = 0; i < this.samplerNames.size(); i++) {
            String sName = this.samplerNames.get(i);
            if (!this.samplerMap.containsKey(sName) && sName.startsWith("Sampler")) {
                try {
                    int slot = Integer.parseInt(sName.substring("Sampler".length()));
                    if (slot >= 0 && slot < GlGuard.TRACKED_TEXTURE_UNITS) {
                        int tracked = EngineGlState.getShaderTexture(slot);
                        if (tracked > 0) {
                            this.samplerMap.put(sName, tracked);
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    /** 激活 OpenGL 程序、绑定已设置的采样器并上传全部脏 Uniform（同步 GlStateManager/Iris 缓存）。 */
    public void apply() {
        if (this.closed || this.programId <= 0) {
            return;
        }
        EngineGlState.useProgram(this.programId);

        for (int i = 0; i < this.samplerNames.size(); i++) {
            String sName = this.samplerNames.get(i);
            Object source = this.samplerMap.get(sName);
            if (source == null) {
                // 未显式 setSampler 的高槽位采样器（如 Noise3D = 12）保留其静态单元号与外部绑定
                continue;
            }
            int loc = this.samplerLocations.get(i);
            if (loc < 0) {
                continue;
            }
            GL20.glUniform1i(loc, i);
            int texId = EngineGlBackend.glTextureId(source);
            EngineGlState.bindTexture2D(i, texId);
        }
        EngineGlState.activeTextureUnit(0);

        for (EngineUniform u : this.uniforms) {
            u.uploadIfDirty();
        }
    }

    /** 解绑当前着色器程序（不破坏外部混合与深度状态，交由调用方或 {@link GlGuard} 统一管理）。 */
    public void clear() {
        if (!this.closed) {
            EngineGlState.useProgram(0);
        }
    }

    @Override
    public void close() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        int id = this.programId;
        this.programId = 0;
        this.samplerMap.clear();
        if (id > 0 && RenderSystem.isOnRenderThread()) {
            GL20.glDeleteProgram(id);
        }
    }

    private static JsonObject readJson(ResourceProvider provider, Identifier loc) throws IOException {
        Optional<Resource> opt = provider.getResource(loc);
        if (opt.isEmpty()) {
            throw new IOException("Missing shader JSON: " + loc);
        }
        try (Reader reader = opt.get().openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static Identifier resolveShaderFile(String ref, String ext) {
        Identifier parsed = Identifier.parse(ref);
        return Identifier.fromNamespaceAndPath(parsed.getNamespace(), "shaders/core/" + parsed.getPath() + ext);
    }

    private static String loadAndPreprocessShader(ResourceProvider provider, Identifier shaderLoc) throws IOException {
        String raw = readText(provider, shaderLoc);
        Set<String> imported = new HashSet<>();
        String baseDir = shaderLoc.getPath();
        int lastSlash = baseDir.lastIndexOf('/');
        String dirPrefix = lastSlash >= 0 ? baseDir.substring(0, lastSlash + 1) : "";

        GlslPreprocessor preprocessor = new GlslPreprocessor() {
            @Override
            @Nullable
            public String applyImport(boolean useFullPath, String path) {
                String key = (useFullPath ? "rel:" : "inc:") + path;
                if (!imported.add(key)) {
                    return null;
                }
                try {
                    if (!useFullPath) {
                        if ("fog.glsl".equals(path)) {
                            return LEGACY_FOG_GLSL;
                        }
                        if ("light.glsl".equals(path)) {
                            return LEGACY_LIGHT_GLSL;
                        }
                        Identifier incLoc;
                        if (path.contains(":")) {
                            Identifier parsed = Identifier.parse(path);
                            incLoc = Identifier.fromNamespaceAndPath(parsed.getNamespace(), "shaders/include/" + parsed.getPath());
                        } else {
                            incLoc = Identifier.fromNamespaceAndPath(shaderLoc.getNamespace(), "shaders/include/" + path);
                            if (provider.getResource(incLoc).isEmpty()) {
                                incLoc = Identifier.withDefaultNamespace("shaders/include/" + path);
                            }
                        }
                        return readText(provider, incLoc);
                    } else {
                        Identifier relLoc = Identifier.fromNamespaceAndPath(shaderLoc.getNamespace(), dirPrefix + path);
                        return readText(provider, relLoc);
                    }
                } catch (IOException error) {
                    AnnihilationBladeex.LOGGER.error(
                            "[EngineGlBridge] Failed to resolve #moj_import '{}' in {}: {}",
                            path, shaderLoc, error.toString()
                    );
                    return null;
                }
            }
        };

        List<String> processed = preprocessor.process(raw);
        if (processed.isEmpty()) {
            throw new IOException("GlslPreprocessor produced empty output for " + shaderLoc);
        }
        StringBuilder combined = new StringBuilder(raw.length() + 512);
        for (String chunk : processed) {
            combined.append(chunk);
        }
        return combined.toString();
    }

    private static String readText(ResourceProvider provider, Identifier loc) throws IOException {
        Optional<Resource> opt = provider.getResource(loc);
        if (opt.isEmpty()) {
            throw new IOException("Missing shader file: " + loc);
        }
        StringBuilder sb = new StringBuilder(2048);
        try (BufferedReader reader = opt.get().openAsReader()) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static int compileStage(String label, int stageType, String source) throws IOException {
        int shader = GL20.glCreateShader(stageType);
        if (shader <= 0) {
            throw new IOException("glCreateShader returned 0 for " + label);
        }
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(shader, 8192);
            GL20.glDeleteShader(shader);
            throw new IOException("Shader compile failed for " + label + ":\n" + log);
        }
        return shader;
    }
}
