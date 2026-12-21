package QWQ.QingYi.annihilationbladeex.render_engine.capture;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import java.nio.ByteBuffer;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.RenderFence;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
/**
 * 星穹引擎三轨自适应世界捕获系统（核心交付）。
 * <p>
 * 将黑洞周遭 360° 真实世界地形与附近实体渲染至跨平台 3×2 {@code RGBA16F} 立方体图集（配共享 D24 深度 RBO）：
 * <ol>
 *   <li><b>轨道 1（{@link Track#VANILLA_VBO}）</b>：直接读取 已在 AT 开放的 {@code LevelRenderer.viewArea}（{@code f_109469_}）绘制原版已编译区块 VBO；</li>
 *   <li><b>轨道 2（{@link Track#MESH_CACHE}）</b>：检测到 Embeddium / Rubidium / Sodium / Magnesium / Nvidium 或原版 0 区块时自动无感切换至 {@link WorldMeshCache}（16³ FNV-1a 脏检 + 6 面封闭剔除 + 4ms/帧构建预算 + 半径上限 112 格）；</li>
 *   <li><b>轨道 3（{@link Track#FALLBACK_SSR}）</b>：配置关闭或异常熔断时无缝降级为 SSR + 逃逸天空实时借景 + {@code st_astro} 深空，绝不黑屏。</li>
 * </ol>
 * 严格遵守<b>半透明距离保护铁律</b>：绘制 {@code translucent}（水/玻璃/冰）时强制
 * {@code glBlendFuncSeparate(SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ZERO, ONE)}，仅染色而不破坏 Alpha 中记录的不透明线性距离。
 */
@OnlyIn(Dist.CLIENT)
public final class WorldCapture {
   public static final WorldCapture INSTANCE = new WorldCapture();
   /** 未命中天空背景 Alpha 远距编码常量（与 st_blackhole.fsh 严格一致）。 */
   public static final float FAR_DISTANCE = 60000.0F;
   private static final int IDLE_RELEASE_TICKS = 200;

   public enum Track {
      VANILLA_VBO("Vanilla-VBO"),
      MESH_CACHE("MeshCache-16^3"),
      FALLBACK_SSR("Fallback-SSR");

      public final String label;

      Track(String label) {
         this.label = label;
      }
   }

   /**
    * 特效向管线提交的本帧世界捕获请求。
    * <p>
    * {@code ambientMirror == false} 代表主黑洞/重型通道高优先级独占请求；
    * {@code ambientMirror == true} 代表破碎镜界光轮等常驻多平面实景折射的低载 1 面/帧请求，重型黑洞激活时自动让权。
    */
   public record Request(Vec3 center, float captureRadius, boolean allowEntities, boolean ambientMirror) {
      public Request(Vec3 center, float captureRadius, boolean allowEntities) {
         this(center, captureRadius, allowEntities, false);
      }

      public static Request ambientMirror(Vec3 center, float captureRadius) {
         return new Request(center, captureRadius, false, true);
      }
   }

   // 严格右手正交基（cross(F, U) = R），与 st_relativity.glsl stSampleCaptureAtlas 100% 互逆对齐
   private static final Vector3f[] FACE_FWD = new Vector3f[]{
      new Vector3f( 1.0F,  0.0F,  0.0F), // 0: +X  tile (0,0)
      new Vector3f(-1.0F,  0.0F,  0.0F), // 1: -X  tile (1,0)
      new Vector3f( 0.0F,  1.0F,  0.0F), // 2: +Y  tile (2,0)
      new Vector3f( 0.0F, -1.0F,  0.0F), // 3: -Y  tile (0,1)
      new Vector3f( 0.0F,  0.0F,  1.0F), // 4: +Z  tile (1,1)
      new Vector3f( 0.0F,  0.0F, -1.0F)  // 5: -Z  tile (2,1)
   };
   private static final Vector3f[] FACE_RIGHT = new Vector3f[]{
      new Vector3f( 0.0F,  0.0F,  1.0F),
      new Vector3f( 0.0F,  0.0F, -1.0F),
      new Vector3f( 1.0F,  0.0F,  0.0F),
      new Vector3f( 1.0F,  0.0F,  0.0F),
      new Vector3f(-1.0F,  0.0F,  0.0F),
      new Vector3f( 1.0F,  0.0F,  0.0F)
   };
   private static final Vector3f[] FACE_UP = new Vector3f[]{
      new Vector3f( 0.0F,  1.0F,  0.0F),
      new Vector3f( 0.0F,  1.0F,  0.0F),
      new Vector3f( 0.0F,  0.0F,  1.0F),
      new Vector3f( 0.0F,  0.0F, -1.0F),
      new Vector3f( 0.0F,  1.0F,  0.0F),
      new Vector3f( 0.0F,  1.0F,  0.0F)
   };
   private static final int[] TILE_COL = new int[]{0, 1, 2, 0, 1, 2};
   private static final int[] TILE_ROW = new int[]{0, 0, 0, 1, 1, 1};
   private static final Matrix4f[] FACE_VIEWS = new Matrix4f[6];

   static {
      for (int i = 0; i < 6; i++) {
         FACE_VIEWS[i] = new Matrix4f().setLookAt(
            0.0F, 0.0F, 0.0F,
            FACE_FWD[i].x, FACE_FWD[i].y, FACE_FWD[i].z,
            FACE_UP[i].x, FACE_UP[i].y, FACE_UP[i].z
         );
      }
   }

   private final WorldMeshCache meshCache = new WorldMeshCache();
   private final EntityCaptureBatch entityBatch = new EntityCaptureBatch();
   private final Matrix4f faceProj = new Matrix4f();
   private final float[] clearColor = new float[]{0.02F, 0.04F, 0.09F, FAR_DISTANCE};

   private int fbo;
   private int atlasTex;
   private int depthRbo;
   private int faceSize;

   private Track activeTrack = Track.FALLBACK_SSR;
   private boolean chunkModDetected;
   private boolean chunkModChecked;
   private boolean forcedMeshFallback;
   private int vanillaZeroChunkStreak;
   private boolean degraded;

   private Vec3 captureCenter = Vec3.ZERO;
   private float captureRadius = 80.0F;
   private boolean lastRequestAmbientMirror;
   private int doneMask;
   private int nextFaceCursor;
   private int facesUpdatedThisFrame;
   private int idleTicks;
   private boolean validThisFrame;
   private int frameCounter;
   private final int[] lastUpdatedFrame = new int[6];

   private WorldCapture() {
   }

   /** 每客户端 tick 维护空闲显存自动回收，无黑洞超过 10 秒后释放图集与网格缓存。 */
   public void tickIdle() {
      if (this.fbo == 0 && this.meshCache.bakedSectionCount() == 0) {
         return;
      }
      if (!this.validThisFrame) {
         this.idleTicks++;
         if (this.idleTicks >= IDLE_RELEASE_TICKS) {
            this.destroy();
         }
      } else {
         this.idleTicks = 0;
      }
      this.validThisFrame = false;
   }

   /** 黑洞仍在世界中但暂离视锥裁剪区时保活缓存，避免背对视角 10 秒后误销毁 VBO。 */
   public void keepAlive() {
      this.idleTicks = 0;
      if (this.atlasTex != 0 && this.doneMask != 0) {
         this.validThisFrame = true;
      }
   }

   /**
    * 更新本帧 3×2 世界捕获图集（首帧快速填满 6 面，稳态每帧摊销刷新 1~2 面）。
    *
    * @return 图集是否就绪可供 {@code st_blackhole.fsh} 采样
    */
   public boolean update(FxFrame frame, Request request, EngineQuality.Spec spec) {
      this.facesUpdatedThisFrame = 0;
      this.validThisFrame = false;

      EngineConfigSnapshot snap = EngineConfigSnapshot.current();
      if (request == null || this.degraded || !snap.worldCaptureEnabled() || spec.captureFaceSize() <= 0 || EngineShaders.capture == null) {
         this.activeTrack = Track.FALLBACK_SSR;
         return false;
      }

      this.detectChunkOptimizationMods();
      this.frameCounter++;
      boolean ambient = request.ambientMirror();
      int targetFace = ambient ? Math.min(spec.captureFaceSize(), 256) : spec.captureFaceSize();
      float maxAllowedRad = ambient ? Math.min(48.0F, (float)spec.captureRadius()) : (float)spec.captureRadius();
      float targetRadius = Math.min(Math.max(20.0F, request.captureRadius()), maxAllowedRad);
      Vec3 reqCenter = request.center();

      boolean useMeshCache = this.chunkModDetected || this.forcedMeshFallback;
      this.activeTrack = useMeshCache ? Track.MESH_CACHE : Track.VANILLA_VBO;

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("world_capture")) {
         boolean resized = this.ensureAtlas(targetFace);
         boolean modeSwitched = (ambient != this.lastRequestAmbientMirror);
         this.lastRequestAmbientMirror = ambient;
         double movedSq = reqCenter.distanceToSqr(this.captureCenter);
         if (resized || this.doneMask == 0 || modeSwitched || (!ambient && movedSq > 4.0) || (ambient && movedSq > 144.0)) {
            this.captureCenter = reqCenter;
            this.doneMask = 0;
            Arrays.fill(this.lastUpdatedFrame, 0);
         } else if (ambient && movedSq > 2.25) {
            // 常驻镜面折射随玩家移动平滑更新捕获中心但不清空 6 面掩码，恒定维持 1 面/帧零抖动微开销
            this.captureCenter = reqCenter;
         }
         this.captureRadius = targetRadius;

         boolean newlyBaked = false;
         if (useMeshCache) {
            newlyBaked = this.meshCache.update(frame.level, this.captureCenter, this.captureRadius);
         }

         // 计算本帧要刷新的面集合：未满 6 面时首帧直接填满，稳态摊销 1~2 面/帧（常驻镜面固定 1 面/帧）
         int facesToRender = (this.doneMask != 0x3F) ? 6 : (ambient ? 1 : Math.max(1, spec.captureFacesPerFrame()));
         if (!ambient && useMeshCache && newlyBaked && facesToRender < 2) {
            facesToRender = 2;
         }

         // 读取当前世界线性天空色作为未命中背景色（Alpha 始终严格为 60000.0）
         Vec3 skySrgb = frame.level.getSkyColor(this.captureCenter, frame.partialTick);
         this.clearColor[0] = srgbToLinear((float)skySrgb.x);
         this.clearColor[1] = srgbToLinear((float)skySrgb.y);
         this.clearColor[2] = srgbToLinear((float)skySrgb.z);
         this.clearColor[3] = FAR_DISTANCE;

         Minecraft mc = Minecraft.getInstance();
         int blockAtlasId = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getId();
         mc.gameRenderer.lightTexture().turnOnLightLayer();
         int lightTexId = RenderSystem.getShaderTexture(2);
         try {
            // 可选动态实体捕获（每帧只收集一次，复用于本帧刷新的各面）
            boolean hasEntities = false;
            if (request.allowEntities() && spec.captureEntities()) {
               hasEntities = this.entityBatch.captureNearby(frame.level, this.captureCenter, frame.partialTick);
            }

            this.faceProj.setPerspective((float)(Math.PI * 0.5), 1.0F, 0.25F, Math.max(64.0F, this.captureRadius + 32.0F));

            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.fbo);
            GlGuard.syncBlendCache();

            int vanillaDrawnTotal = 0;
            int facesMask = this.pickFacesToUpdate(frame, facesToRender);
            for (int f = 0; f < 6; f++) {
               if ((facesMask & (1 << f)) == 0) {
                  continue;
               }
               int drawn = this.renderSingleFace(
                  f, blockAtlasId, lightTexId, useMeshCache, hasEntities, frame.level
               );
               vanillaDrawnTotal += drawn;
               this.doneMask |= (1 << f);
               this.lastUpdatedFrame[f] = this.frameCounter;
               this.facesUpdatedThisFrame++;
            }

            // 轨道 1 零区块自动回退保险：若原版 ViewArea 连续 2 帧在半径内绘制 0 区块，自动无感切入轨道 2 自建网格
            if (!useMeshCache) {
               if (vanillaDrawnTotal == 0 && this.facesUpdatedThisFrame > 0 && hasAnyNearbySolidBlock(frame.level, this.captureCenter)) {
                  this.vanillaZeroChunkStreak++;
                  if (this.vanillaZeroChunkStreak >= 2) {
                     this.forcedMeshFallback = true;
                     this.activeTrack = Track.MESH_CACHE;
                     this.doneMask = 0;
                     Arrays.fill(this.lastUpdatedFrame, 0);
                     AnnihilationBladeEX.LOGGER.info("[Stellaris WorldCapture] Vanilla ViewArea returned 0 renderable chunks; switching automatically to Track 2 (MeshCache).");
                  }
               } else {
                  this.vanillaZeroChunkStreak = 0;
               }
            }
         } finally {
            mc.gameRenderer.lightTexture().turnOffLightLayer();
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
         }

         this.validThisFrame = this.atlasTex != 0 && this.doneMask != 0;
         this.idleTicks = 0;
         return this.validThisFrame;
      } catch (Throwable throwable) {
         this.degraded = true;
         this.activeTrack = Track.FALLBACK_SSR;
         this.validThisFrame = false;
         AnnihilationBladeEX.LOGGER.error("[Stellaris WorldCapture] World capture degraded safely to Track 3 (Fallback-SSR) until reload.", throwable);
         return false;
      }
   }

   private int pickFacesToUpdate(FxFrame frame, int count) {
      if (this.doneMask != 0x3F && count >= 6) {
         return 0x3F;
      }
      int mask = 0;
      int picked = 0;
      // 优先填满尚未绘制的面
      for (int f = 0; f < 6 && picked < count; f++) {
         if ((this.doneMask & (1 << f)) == 0) {
            mask |= (1 << f);
            picked++;
         }
      }
      // 稳态按陈旧度（帧龄）+ 相机看向黑洞方向对齐度联合打分选面，优先刷新爱因斯坦环高概率投影面且绝不饿死背面
      if (picked < count) {
         Vector3f viewDir = frame != null ? frame.rel(this.captureCenter) : new Vector3f(0.0F, 0.0F, 1.0F);
         float lenSq = viewDir.lengthSquared();
         if (lenSq > 1.0E-4F) {
            viewDir.mul(1.0F / (float)Math.sqrt(lenSq));
         } else {
            viewDir.set(0.0F, 0.0F, 1.0F);
         }
         int scanStart = Math.floorMod(this.nextFaceCursor, 6);
         while (picked < count) {
            int bestFace = -1;
            float bestScore = -1.0E9F;
            for (int k = 0; k < 6; k++) {
               int face = (scanStart + k) % 6;
               if ((mask & (1 << face)) != 0) {
                  continue;
               }
               int age = Math.max(0, this.frameCounter - this.lastUpdatedFrame[face]);
               float alignBias = Math.max(0.0F, FACE_FWD[face].dot(viewDir)) * 2.5F;
               float score = age + alignBias;
               if (score > bestScore) {
                  bestScore = score;
                  bestFace = face;
               }
            }
            if (bestFace < 0) {
               break;
            }
            mask |= (1 << bestFace);
            this.nextFaceCursor = (bestFace + 1) % 6;
            scanStart = this.nextFaceCursor;
            picked++;
         }
      }
      return mask;
   }

   private int renderSingleFace(
      int faceIdx,
      int blockAtlasId,
      int lightTexId,
      boolean useMeshCache,
      boolean hasEntities,
      ClientLevel level
   ) {
      ShaderInstance shader = EngineShaders.capture;
      if (shader == null) {
         return 0;
      }
      int tileX = TILE_COL[faceIdx] * this.faceSize;
      int tileY = TILE_ROW[faceIdx] * this.faceSize;

      GL11.glEnable(GL11.GL_SCISSOR_TEST);
      GL11.glScissor(tileX, tileY, this.faceSize, this.faceSize);
      GlStateManager._viewport(tileX, tileY, this.faceSize, this.faceSize);

      // 清色（Alpha = 60000.0）并清除当前面深度
      GL11.glDepthMask(true);
      GL30.glClearBufferfv(GL11.GL_COLOR, 0, this.clearColor);
      GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);

      Matrix4f viewMat = FACE_VIEWS[faceIdx];
      Vector3f fwd = FACE_FWD[faceIdx];
      Vector3f right = FACE_RIGHT[faceIdx];
      Vector3f up = FACE_UP[faceIdx];

      // 1. 不透明阶段（solid / cutoutMipped / cutout）：关闭混合，Alpha 写入真实线性命中距离
      RenderSystem.enableDepthTest();
      RenderSystem.depthMask(true);
      RenderSystem.depthFunc(GL11.GL_LEQUAL);
      RenderSystem.enableCull();
      RenderSystem.disableBlend();

      shader.setSampler("Sampler0", blockAtlasId);
      shader.setSampler("Sampler1", lightTexId);
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(viewMat);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(this.faceProj);
      }

      int drawnTotal = 0;
      if (useMeshCache) {
         shader.safeGetUniform("CaptureParams").set(0.10F, 0.0F, 1.0F, 0.0F);
         shader.apply();
         try {
            drawnTotal += this.meshCache.renderFace(shader, this.captureCenter, this.captureRadius, fwd, right, up, false);
         } finally {
            shader.clear();
            VertexBuffer.unbind();
         }
      } else {
         drawnTotal += this.renderVanillaLayer(shader, RenderType.solid(), 0.0F, false, fwd, right, up);
         drawnTotal += this.renderVanillaLayer(shader, RenderType.cutoutMipped(), 0.50F, false, fwd, right, up);
         drawnTotal += this.renderVanillaLayer(shader, RenderType.cutout(), 0.10F, false, fwd, right, up);
      }

      // 1b. 可选动态实体（同样在不透明阶段写入真实线性距离，使其自然参与黑洞遮挡与爱因斯坦环弯曲）
      if (hasEntities) {
         this.entityBatch.drawToCurrentFace(shader, lightTexId, viewMat, this.faceProj);
      }

      // 2. 半透明阶段（translucent：水/彩色玻璃/冰）—— 半透明距离保护铁律！
      //    强制 glBlendFuncSeparate(SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ZERO, ONE)，仅参与 RGB 染色、绝不覆写 Alpha 距离
      RenderSystem.enableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);

      shader.setSampler("Sampler0", blockAtlasId);
      shader.setSampler("Sampler1", lightTexId);
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(viewMat);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(this.faceProj);
      }

      if (useMeshCache) {
         shader.safeGetUniform("CaptureParams").set(0.004F, 1.0F, 1.0F, 0.0F);
         shader.apply();
         try {
            drawnTotal += this.meshCache.renderFace(shader, this.captureCenter, this.captureRadius, fwd, right, up, true);
         } finally {
            shader.clear();
            VertexBuffer.unbind();
         }
      } else {
         drawnTotal += this.renderVanillaLayer(shader, RenderType.translucent(), 0.004F, true, fwd, right, up);
      }

      RenderSystem.depthMask(true);
      RenderSystem.disableBlend();
      RenderSystem.enableCull();
      return drawnTotal;
   }

   private int renderVanillaLayer(
      ShaderInstance shader,
      RenderType layer,
      float alphaCutoff,
      boolean translucent,
      Vector3f fwd,
      Vector3f right,
      Vector3f up
   ) {
      LevelRenderer lr = Minecraft.getInstance().levelRenderer;
      if (lr == null) {
         return 0;
      }
      ViewArea area = lr.viewArea;
      if (area == null || area.sections == null || area.sections.length == 0) {
         return 0;
      }

      shader.safeGetUniform("CaptureParams").set(alphaCutoff, translucent ? 1.0F : 0.0F, 1.0F, 0.0F);
      shader.apply();
      Uniform chunkOffset = shader.CHUNK_OFFSET;

      double maxDistSq = (this.captureRadius + 15.0) * (this.captureRadius + 15.0);
      final float boxSphereR = 13.86F;
      final float frustumPad = boxSphereR * 1.42F;
      int drawn = 0;

      try {
         SectionRenderDispatcher.RenderSection[] sections = area.sections;
         for (int i = 0; i < sections.length; i++) {
            SectionRenderDispatcher.RenderSection section = sections[i];
            if (section == null) {
               continue;
            }
            SectionRenderDispatcher.CompiledSection compiled = section.getCompiled();
            if (compiled == null || compiled.hasNoRenderableLayers() || compiled.isEmpty(layer)) {
               continue;
            }
            BlockPos origin = section.getOrigin();
            float relCx = (float)((origin.getX() + 8) - this.captureCenter.x);
            float relCy = (float)((origin.getY() + 8) - this.captureCenter.y);
            float relCz = (float)((origin.getZ() + 8) - this.captureCenter.z);
            if (relCx * relCx + relCy * relCy + relCz * relCz > maxDistSq) {
               continue;
            }

            float z = relCx * fwd.x + relCy * fwd.y + relCz * fwd.z;
            if (z < -boxSphereR) {
               continue;
            }
            float x = Math.abs(relCx * right.x + relCy * right.y + relCz * right.z);
            if (x > z + frustumPad) {
               continue;
            }
            float y = Math.abs(relCx * up.x + relCy * up.y + relCz * up.z);
            if (y > z + frustumPad) {
               continue;
            }

            VertexBuffer vbo = section.getBuffer(layer);
            if (vbo == null) {
               continue;
            }
            if (chunkOffset != null) {
               chunkOffset.set(
                  (float)(origin.getX() - this.captureCenter.x),
                  (float)(origin.getY() - this.captureCenter.y),
                  (float)(origin.getZ() - this.captureCenter.z)
               );
               chunkOffset.upload();
            }
            vbo.bind();
            vbo.draw();
            drawn++;
         }
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
      return drawn;
   }

   private boolean ensureAtlas(int targetFaceSize) {
      targetFaceSize = Math.max(128, Math.min(512, targetFaceSize));
      if (this.fbo != 0 && this.atlasTex != 0 && this.faceSize == targetFaceSize) {
         return false;
      }
      RenderSystem.assertOnRenderThread();
      this.destroyAtlasOnly();

      int atlasW = targetFaceSize * 3;
      int atlasH = targetFaceSize * 2;
      int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int prevRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      int prevRbo = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
      int prevPbo = GlGuard.unbindPixelUnpackBuffer();

      try {
         int tex = GlStateManager._genTexture();
         GlStateManager._bindTexture(tex);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, atlasW, atlasH, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer)null);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);

         int rbo = GL30.glGenRenderbuffers();
         GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, rbo);
         GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL14.GL_DEPTH_COMPONENT24, atlasW, atlasH);

         int newFbo = GlStateManager.glGenFramebuffers();
         GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, newFbo);
         GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);
         GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, rbo);

         int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
         if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Incomplete WorldCapture FBO: 0x" + Integer.toHexString(status));
         }
         GL30.glClearBufferfv(GL11.GL_COLOR, 0, this.clearColor);
         GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);

         this.atlasTex = tex;
         this.depthRbo = rbo;
         this.fbo = newFbo;
         this.faceSize = targetFaceSize;
         return true;
      } catch (Throwable throwable) {
         this.destroyAtlasOnly();
         throw throwable;
      } finally {
         GlGuard.restorePixelUnpackBuffer(prevPbo);
         GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, prevRbo);
         GlStateManager._bindTexture(prevTex);
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
         GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
      }
   }

   private void detectChunkOptimizationMods() {
      if (this.chunkModChecked) {
         return;
      }
      this.chunkModChecked = true;
      ModList mods = ModList.get();
      ClassLoader cl = WorldCapture.class.getClassLoader();
      this.chunkModDetected = mods.isLoaded("embeddium")
         || mods.isLoaded("rubidium")
         || mods.isLoaded("sodium")
         || mods.isLoaded("magnesium")
         || mods.isLoaded("nvidium")
         || (cl != null && cl.getResource("net/caffeinemc/mods/sodium/client/SodiumClientMod.class") != null);
   }

   private static boolean hasAnyNearbySolidBlock(ClientLevel level, Vec3 center) {
      int bx = (int)Math.floor(center.x);
      int by = Math.max(level.getMinBuildHeight(), Math.min(level.getMaxBuildHeight() - 1, (int)Math.floor(center.y)));
      int bz = (int)Math.floor(center.z);
      BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
      for (int dy = -24; dy <= 8; dy += 8) {
         int y = Math.max(level.getMinBuildHeight(), Math.min(level.getMaxBuildHeight() - 1, by + dy));
         for (int dx = -16; dx <= 16; dx += 16) {
            for (int dz = -16; dz <= 16; dz += 16) {
               p.set(bx + dx, y, bz + dz);
               if (!level.getBlockState(p).isAir()) {
                  return true;
               }
            }
         }
      }
      return false;
   }

   private static float srgbToLinear(float c) {
      c = Math.max(0.0F, Math.min(1.0F, c));
      return c <= 0.04045F ? c / 12.92F : (float)Math.pow((c + 0.055) / 1.055, 2.4);
   }

   public void resetDiagnostics() {
      this.degraded = false;
      this.forcedMeshFallback = false;
      this.vanillaZeroChunkStreak = 0;
      this.doneMask = 0;
      Arrays.fill(this.lastUpdatedFrame, 0);
      this.chunkModChecked = false;
   }

   public boolean ready() {
      return this.validThisFrame && this.atlasTex != 0 && this.doneMask != 0;
   }

   public int atlasTexture() {
      return this.atlasTex;
   }

   public int faceSize() {
      return this.faceSize;
   }

   public Vec3 captureCenter() {
      return this.captureCenter;
   }

   public float captureRadius() {
      return this.captureRadius;
   }

   public Track activeTrack() {
      return this.activeTrack;
   }

   public int facesUpdatedThisFrame() {
      return this.facesUpdatedThisFrame;
   }

   public int completedFaceCount() {
      return Integer.bitCount(this.doneMask & 0x3F);
   }

   public WorldMeshCache meshCache() {
      return this.meshCache;
   }

   public EntityCaptureBatch entityBatch() {
      return this.entityBatch;
   }

   private void destroyAtlasOnly() {
      if (this.fbo != 0) {
         GL30.glDeleteFramebuffers(this.fbo);
         this.fbo = 0;
      }
      if (this.atlasTex != 0) {
         GlStateManager._deleteTexture(this.atlasTex);
         this.atlasTex = 0;
      }
      if (this.depthRbo != 0) {
         GL30.glDeleteRenderbuffers(this.depthRbo);
         this.depthRbo = 0;
      }
      this.faceSize = 0;
      this.doneMask = 0;
      Arrays.fill(this.lastUpdatedFrame, 0);
   }

   public void destroy() {
      if (RenderSystem.isOnRenderThread()) {
         this.destroyAtlasOnly();
         this.meshCache.clear();
         this.entityBatch.destroy();
      }
      this.validThisFrame = false;
      this.facesUpdatedThisFrame = 0;
      this.idleTicks = 0;
   }
}
