package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GLCapabilities;

/**
 * D3 纯客户端 TBO 实例化翻块 OpenGL 3.2 Core 着色器与单位立方体 VAO 管理器。
 * <p>
 * 编译并热重载 {@code shaders/nightfall/nf_fracture_block.{vsh,fsh}}（自动展开 {@code #moj_import}），
 * 维护 24 顶点 / 36 索引单位立方体 VAO 与 {@code GL_RGBA32F} 缓冲纹理，用于单次 {@code glDrawElementsInstanced} 绘制。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTboShaders {
   public static final NightfallTboShaders INSTANCE = new NightfallTboShaders();

   private static final ResourceLocation BLOCK_VSH = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "shaders/nightfall/nf_fracture_block.vsh"
   );
   private static final ResourceLocation BLOCK_FSH = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "shaders/nightfall/nf_fracture_block.fsh"
   );
   private static final Pattern MOJ_IMPORT_PATTERN = Pattern.compile("^\\s*#moj_import\\s*<([^>]+)>\\s*$");

   private String vertSrc;
   private String fragSrc;
   private boolean sourcesDirty;
   private boolean compiled;
   private boolean supported;
   private boolean failed;
   private String diagnostic = "pending";

   private int program;
   private int cubeVao;
   private int cubeVbo;
   private int cubeEbo;
   private int instanceVbo;
   private int instanceTboTex;

   int locBlockData = -1;
   int locBlockAtlas = -1;
   int locDepthTex = -1;
   int locViewProj = -1;
   int locViewMat = -1;
   int locInvProj = -1;
   int locOutSize = -1;
   int locStTime = -1;
   int locPassMode = -1;

   private NightfallTboShaders() {
   }

   /** 在 {@code RegisterShadersEvent} 中重新读取并预处理 TBO 翻块着色器源码。 */
   public void onResourceReload(ResourceProvider provider) {
      try {
         this.vertSrc = readAndPreprocess(provider, BLOCK_VSH, new HashSet<>());
         this.fragSrc = readAndPreprocess(provider, BLOCK_FSH, new HashSet<>());
         this.sourcesDirty = true;
         this.failed = false;
         this.diagnostic = "loaded_sources";
         if (RenderSystem.isOnRenderThread()) {
            this.ensureReady();
         }
      } catch (Throwable throwable) {
         this.failed = true;
         this.diagnostic = "io_fail:" + throwable.getClass().getSimpleName();
         Annihilationblade.LOGGER.warn("[Nightfall TBO] Failed to read fracture block shader sources.", throwable);
      }
   }

   private static String readAndPreprocess(ResourceProvider provider, ResourceLocation id, Set<ResourceLocation> visited) throws IOException {
      if (!visited.add(id)) {
         return "";
      }
      Optional<Resource> opt = provider.getResource(id);
      if (opt.isEmpty()) {
         throw new IOException("Missing shader resource: " + id);
      }
      StringBuilder sb = new StringBuilder(4096);
      try (BufferedReader reader = opt.get().openAsReader()) {
         String line;
         while ((line = reader.readLine()) != null) {
            Matcher matcher = MOJ_IMPORT_PATTERN.matcher(line);
            if (matcher.matches()) {
               String target = matcher.group(1).trim();
               String ns = Annihilationblade.MODID;
               String path = target;
               int colon = target.indexOf(':');
               if (colon >= 0) {
                  ns = target.substring(0, colon);
                  path = target.substring(colon + 1);
               }
               ResourceLocation incId = ResourceLocation.fromNamespaceAndPath(ns, "shaders/include/" + path);
               sb.append(readAndPreprocess(provider, incId, visited)).append('\n');
            } else {
               sb.append(line).append('\n');
            }
         }
      }
      return sb.toString();
   }

   public boolean ensureReady() {
      if (this.failed) {
         return false;
      }
      if (this.compiled && !this.sourcesDirty) {
         return this.supported && this.program != 0;
      }
      if (this.vertSrc == null || this.fragSrc == null) {
         return false;
      }
      RenderSystem.assertOnRenderThread();
      this.destroyGlObjects();

      GLCapabilities caps = GL.getCapabilities();
      this.supported = caps.OpenGL32 || (caps.OpenGL31 && caps.GL_ARB_texture_buffer_object);
      if (!this.supported) {
         this.compiled = true;
         this.sourcesDirty = false;
         this.diagnostic = "unsupported_gl";
         return false;
      }

      try {
         this.program = compileAndLink(this.vertSrc, this.fragSrc);
         this.cacheUniformLocations();
         this.buildCubeVao();
         this.initInstanceTbo();
         this.compiled = true;
         this.sourcesDirty = false;
         this.diagnostic = "OK(GL32 TBO RGBA32F)";
         return true;
      } catch (Throwable throwable) {
         this.destroyGlObjects();
         this.failed = true;
         this.compiled = true;
         this.sourcesDirty = false;
         this.diagnostic = "compile_fail";
         Annihilationblade.LOGGER.error("[Nightfall TBO] Failed to compile/link fracture block shader.", throwable);
         return false;
      }
   }

   private void initInstanceTbo() {
      this.instanceVbo = GL15.glGenBuffers();
      this.instanceTboTex = GL11.glGenTextures();
      int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
      GL13.glActiveTexture(GL13.GL_TEXTURE0 + GlGuard.TBO_UNIT);
      int prevTbo = GL11.glGetInteger(GL31.GL_TEXTURE_BINDING_BUFFER);
      try {
         GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, this.instanceVbo);
         GL15.glBufferData(GL31.GL_TEXTURE_BUFFER, 24 * 4, GL15.GL_STREAM_DRAW);
         GL11.glBindTexture(GL31.GL_TEXTURE_BUFFER, this.instanceTboTex);
         GL31.glTexBuffer(GL31.GL_TEXTURE_BUFFER, GL30.GL_RGBA32F, this.instanceVbo);
      } finally {
         GL11.glBindTexture(GL31.GL_TEXTURE_BUFFER, prevTbo);
         GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, 0);
         GlGuard.syncActiveTexture(prevActive);
      }
   }

   /** 构建 24 顶点 / 36 索引单位立方体静态 VAO（每面独立外法线、标准 UV 与 faceId）。 */
   private void buildCubeVao() {
      // 顶点布局：pos(3) + normal(3) + faceUv(2) + faceId(1) = 9 floats
      float h = 0.5F;
      float[] verts = new float[]{
         // Face 0: +Y 顶面 (faceId=0)
         -h,  h, -h,  0,  1,  0,  0, 0,  0,
         -h,  h,  h,  0,  1,  0,  0, 1,  0,
          h,  h,  h,  0,  1,  0,  1, 1,  0,
          h,  h, -h,  0,  1,  0,  1, 0,  0,
         // Face 1: -Y 底面 (faceId=1)
         -h, -h,  h,  0, -1,  0,  0, 0,  1,
         -h, -h, -h,  0, -1,  0,  0, 1,  1,
          h, -h, -h,  0, -1,  0,  1, 1,  1,
          h, -h,  h,  0, -1,  0,  1, 0,  1,
         // Face 2: +Z 南面 (faceId=2)
         -h,  h,  h,  0,  0,  1,  0, 0,  2,
         -h, -h,  h,  0,  0,  1,  0, 1,  2,
          h, -h,  h,  0,  0,  1,  1, 1,  2,
          h,  h,  h,  0,  0,  1,  1, 0,  2,
         // Face 3: -Z 北面 (faceId=3)
          h,  h, -h,  0,  0, -1,  0, 0,  3,
          h, -h, -h,  0,  0, -1,  0, 1,  3,
         -h, -h, -h,  0,  0, -1,  1, 1,  3,
         -h,  h, -h,  0,  0, -1,  1, 0,  3,
         // Face 4: +X 东面 (faceId=4)
          h,  h,  h,  1,  0,  0,  0, 0,  4,
          h, -h,  h,  1,  0,  0,  0, 1,  4,
          h, -h, -h,  1,  0,  0,  1, 1,  4,
          h,  h, -h,  1,  0,  0,  1, 0,  4,
         // Face 5: -X 西面 (faceId=5)
         -h,  h, -h, -1,  0,  0,  0, 0,  5,
         -h, -h, -h, -1,  0,  0,  0, 1,  5,
         -h, -h,  h, -1,  0,  0,  1, 1,  5,
         -h,  h,  h, -1,  0,  0,  1, 0,  5
      };

      int[] indices = new int[36];
      for (int f = 0; f < 6; f++) {
         int v = f * 4;
         int idx = f * 6;
         indices[idx] = v;
         indices[idx + 1] = v + 1;
         indices[idx + 2] = v + 2;
         indices[idx + 3] = v;
         indices[idx + 4] = v + 2;
         indices[idx + 5] = v + 3;
      }

      FloatBuffer vBuf = ByteBuffer.allocateDirect(verts.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
      vBuf.put(verts).flip();
      IntBuffer iBuf = ByteBuffer.allocateDirect(indices.length * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
      iBuf.put(indices).flip();

      int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
      int prevVbo = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
      int prevEbo = GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING);
      try {
         this.cubeVao = GL30.glGenVertexArrays();
         this.cubeVbo = GL15.glGenBuffers();
         this.cubeEbo = GL15.glGenBuffers();

         GL30.glBindVertexArray(this.cubeVao);
         GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.cubeVbo);
         GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vBuf, GL15.GL_STATIC_DRAW);
         GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, this.cubeEbo);
         GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, iBuf, GL15.GL_STATIC_DRAW);

         int stride = 9 * 4;
         GL20.glEnableVertexAttribArray(0);
         GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, stride, 0L);
         GL20.glEnableVertexAttribArray(1);
         GL20.glVertexAttribPointer(1, 3, GL11.GL_FLOAT, false, stride, 3L * 4L);
         GL20.glEnableVertexAttribArray(2);
         GL20.glVertexAttribPointer(2, 2, GL11.GL_FLOAT, false, stride, 6L * 4L);
         GL20.glEnableVertexAttribArray(3);
         GL20.glVertexAttribPointer(3, 1, GL11.GL_FLOAT, false, stride, 8L * 4L);
      } finally {
         GL30.glBindVertexArray(prevVao);
         GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevVbo);
         GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, prevEbo);
      }
   }

   private static int compileAndLink(String vSrc, String fSrc) {
      int vs = compileStage("nf_fracture_block.vsh", GL20.GL_VERTEX_SHADER, vSrc);
      int fs = 0;
      int prog = 0;
      try {
         fs = compileStage("nf_fracture_block.fsh", GL20.GL_FRAGMENT_SHADER, fSrc);
         prog = GL20.glCreateProgram();
         GL20.glAttachShader(prog, vs);
         GL20.glAttachShader(prog, fs);
         GL20.glBindAttribLocation(prog, 0, "inPos");
         GL20.glBindAttribLocation(prog, 1, "inNormal");
         GL20.glBindAttribLocation(prog, 2, "inFaceUv");
         GL20.glBindAttribLocation(prog, 3, "inFaceId");
         GL30.glBindFragDataLocation(prog, 0, "fragColor");
         GL20.glLinkProgram(prog);
         if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            throw new IllegalStateException("Link error in nf_fracture_block: " + GL20.glGetProgramInfoLog(prog, 4096));
         }
         return prog;
      } catch (Throwable t) {
         if (prog != 0) {
            GL20.glDeleteProgram(prog);
         }
         throw t;
      } finally {
         if (vs != 0) {
            GL20.glDeleteShader(vs);
         }
         if (fs != 0) {
            GL20.glDeleteShader(fs);
         }
      }
   }

   private static int compileStage(String name, int type, String src) {
      int id = GL20.glCreateShader(type);
      GL20.glShaderSource(id, src);
      GL20.glCompileShader(id);
      if (GL20.glGetShaderi(id, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
         String log = GL20.glGetShaderInfoLog(id, 4096);
         GL20.glDeleteShader(id);
         throw new IllegalStateException("Compile error in " + name + ": " + log);
      }
      return id;
   }

   private void cacheUniformLocations() {
      this.locBlockData = GL20.glGetUniformLocation(this.program, "BlockData");
      this.locBlockAtlas = GL20.glGetUniformLocation(this.program, "BlockAtlas");
      this.locDepthTex = GL20.glGetUniformLocation(this.program, "DepthTex");
      this.locViewProj = GL20.glGetUniformLocation(this.program, "ViewProj");
      this.locViewMat = GL20.glGetUniformLocation(this.program, "ViewMat");
      this.locInvProj = GL20.glGetUniformLocation(this.program, "InvProj");
      this.locOutSize = GL20.glGetUniformLocation(this.program, "OutSize");
      this.locStTime = GL20.glGetUniformLocation(this.program, "StTime");
      this.locPassMode = GL20.glGetUniformLocation(this.program, "PassMode");
   }

   /** 上传实例数据至流式 TBO 并绑定到 {@link GlGuard#TBO_UNIT}。 */
   public void uploadAndBindTbo(FloatBuffer data) {
      int byteCount = data.remaining() * 4;
      GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, this.instanceVbo);
      // 先孤立重分配再写入，避免同步等待上一帧 GPU 读完
      GL15.glBufferData(GL31.GL_TEXTURE_BUFFER, byteCount, GL15.GL_STREAM_DRAW);
      GL15.glBufferSubData(GL31.GL_TEXTURE_BUFFER, 0L, data);
      GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, 0);

      GL13.glActiveTexture(GL13.GL_TEXTURE0 + GlGuard.TBO_UNIT);
      GL11.glBindTexture(GL31.GL_TEXTURE_BUFFER, this.instanceTboTex);
   }

   public void bindTboOnly() {
      GL13.glActiveTexture(GL13.GL_TEXTURE0 + GlGuard.TBO_UNIT);
      GL11.glBindTexture(GL31.GL_TEXTURE_BUFFER, this.instanceTboTex);
   }

   public int program() {
      return this.program;
   }

   public int cubeVao() {
      return this.cubeVao;
   }

   public String diagnostic() {
      return this.diagnostic;
   }

   public void destroyGlObjects() {
      if (this.program != 0) {
         GL20.glDeleteProgram(this.program);
         this.program = 0;
      }
      if (this.cubeVao != 0) {
         GL30.glDeleteVertexArrays(this.cubeVao);
         this.cubeVao = 0;
      }
      if (this.cubeVbo != 0) {
         GL15.glDeleteBuffers(this.cubeVbo);
         this.cubeVbo = 0;
      }
      if (this.cubeEbo != 0) {
         GL15.glDeleteBuffers(this.cubeEbo);
         this.cubeEbo = 0;
      }
      if (this.instanceVbo != 0) {
         GL15.glDeleteBuffers(this.instanceVbo);
         this.instanceVbo = 0;
      }
      if (this.instanceTboTex != 0) {
         GL11.glDeleteTextures(this.instanceTboTex);
         this.instanceTboTex = 0;
      }
   }
}
