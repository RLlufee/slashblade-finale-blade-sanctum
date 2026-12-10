package QWQ.QingYi.annihilationblade.stellaris.fx.curvature;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL13;

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisEntityMeshCapture;
/**
 * 星穹引擎层 A · 目标真 3D 活体量子时间相移重影合批渲染器（Step 6.2）。
 * <p>
 * 复用 {@link StellarisEntityMeshCapture} 独立 3D 活体抓拍底座（带实体 ID 懒缓存防每帧重建），
 * 为曲率领域内最多 8 名被俘获目标各渲染 2 层对称相移的半透 3D 量子时间切片：
 * <ul>
 *   <li><b>前导切片（{@code +Δt} · 切伦科夫冷青蓝移）</b>：正向微幅偏置与上行扫描切面；</li>
 *   <li><b>滞后切片（{@code -Δt} · 多普勒绯红/电紫红移）</b>：反向微幅偏置与下行扫描切面。</li>
 * </ul>
 * 即使目标被 {@code EntitySuspensionManager} 定身静止，亦一眼展现震撼的相对论时间膨胀撕裂感。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisCurvatureGhostRenderer {
   /** 缓存条目：避免每帧重复抓取同一活体模型。 */
   private static final class CachedEntry {
      final StellarisEntityMeshCapture.CapturedMesh mesh;
      long lastRefreshTick;

      CachedEntry(StellarisEntityMeshCapture.CapturedMesh mesh, long tick) {
         this.mesh = mesh;
         this.lastRefreshTick = tick;
      }
   }

   /** 单个目标的量子时间重影渲染请求。 */
   public record GhostDesc(
      StellarisEntityMeshCapture.CapturedMesh mesh,
      Vec3 feetWorldPos,
      float strainNorm,
      float alpha,
      float seed01
   ) {
   }

   private static final int MAX_CACHE_ENTRIES = 24;
   private static final Int2ObjectOpenHashMap<CachedEntry> MESH_CACHE = new Int2ObjectOpenHashMap<>();
   @Nullable private static VertexBuffer sharedGhostVbo;
   private static int lastRenderedCount;

   private StellarisCurvatureGhostRenderer() {
   }

   public static void clearCache() {
      MESH_CACHE.clear();
      lastRenderedCount = 0;
   }

   public static void destroy() {
      clearCache();
      if (sharedGhostVbo != null && RenderSystem.isOnRenderThread()) {
         sharedGhostVbo.close();
         sharedGhostVbo = null;
      }
   }

   public static int lastRenderedCount() {
      return lastRenderedCount;
   }

   /** 获取或按需刷新指定实体的 3D 活体抓拍网格（每 24 tick 至多刷新一次，避免每帧开销）。 */
   public static StellarisEntityMeshCapture.CapturedMesh obtainOrCapture(
      @Nullable LivingEntity entity,
      int entityId,
      float fallbackWidth,
      float fallbackHeight,
      long seed,
      long gameTick
   ) {
      CachedEntry existing = MESH_CACHE.get(entityId);
      if (existing != null && (gameTick - existing.lastRefreshTick) < 24L) {
         return existing.mesh;
      }
      if (MESH_CACHE.size() >= MAX_CACHE_ENTRIES) {
         MESH_CACHE.clear();
      }
      StellarisEntityMeshCapture.CapturedMesh mesh = StellarisEntityMeshCapture.captureOrProxy(entity, fallbackWidth, fallbackHeight, seed);
      MESH_CACHE.put(entityId, new CachedEntry(mesh, gameTick));
      return mesh;
   }

   /** 在 {@code hdrGeo} 通道合批渲染全部目标的前导蓝移 + 滞后红移 3D 量子时间切片重影。 */
   public static int renderGhosts(
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      List<GhostDesc> ghosts
   ) {
      lastRenderedCount = 0;
      if (ghosts == null || ghosts.isEmpty() || ctx.quality().curvatureDetailTier() <= 0) {
         return 0;
      }
      ShaderInstance shader = StellarisShaders.curvatureGhost;
      if (shader == null) {
         return 0;
      }

      if (sharedGhostVbo == null) {
         sharedGhostVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }

      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);

      int drawnTargets = 0;
      float t = frame.time;
      for (int i = 0; i < ghosts.size(); i++) {
         GhostDesc g = ghosts.get(i);
         if (g == null || g.mesh() == null || g.mesh().triCount <= 0 || g.alpha() <= 0.004F) {
            continue;
         }
         StellarisEntityMeshCapture.CapturedMesh mesh = g.mesh();
         Vec3 center = g.feetWorldPos().add(0.0, mesh.height * 0.5, 0.0);
         StellarisPass.ScreenRect rect = StellarisPass.projectSphereRect(frame, center, Math.max(mesh.width, mesh.height) * 1.15F + 0.6F);
         if (rect != null && rect.empty()) {
            continue;
         }

         float strain = Mth.clamp(g.strainNorm(), 0.0F, 1.0F);
         float seed = g.seed01();
         float alpha = Mth.clamp(g.alpha(), 0.0F, 1.0F);

         // 相移偏移方向绕目标缓慢旋进，应力越高时间撕裂错位越明显（0.17m → 0.34m）
         double phaseAng = t * (0.95 + 0.85 * strain) + seed * Math.PI * 2.0;
         float sep = (0.17F + 0.17F * strain) * (0.88F + 0.12F * (float)Math.sin(t * 4.2 + seed * 17.0));
         float ox = (float)(g.feetWorldPos().x - frame.camera.x);
         float oy = (float)(g.feetWorldPos().y - frame.camera.y);
         float oz = (float)(g.feetWorldPos().z - frame.camera.z);

         float dx = (float)Math.cos(phaseAng) * sep;
         float dz = (float)Math.sin(phaseAng) * sep;
         float dyLift = 0.035F + 0.045F * strain;

         // 切片 0：前导 +Δt 切伦科夫冷青蓝移（微抬升 + 轻度外扩 1.03×）
         emitMeshSlice(builder, mesh, ox + dx, oy + dyLift, oz + dz, 1.035F, 1.0F, strain, seed, alpha * 0.92F);
         // 切片 1：滞后 -Δt 多普勒绯红/电紫红移（微下沉 + 反向错位）
         emitMeshSlice(builder, mesh, ox - dx * 0.94F, oy - dyLift * 0.55F, oz - dz * 0.94F, 1.025F, 0.0F, strain, seed + 0.37F, alpha * 0.84F);

         drawnTargets++;
      }

      BufferBuilder.RenderedBuffer rendered = builder.endOrDiscardIfEmpty();
      if (rendered == null || drawnTargets <= 0) {
         return 0;
      }
      sharedGhostVbo.bind();
      sharedGhostVbo.upload(rendered);

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      FxPipeline.syncBlendCache();

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("GhostParams").set(1.0F, 0.0F, 0.0F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), 0.0F, 0.0F, 0.0F);

      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         sharedGhostVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }

      lastRenderedCount = drawnTargets;
      return drawnTargets;
   }

   private static void emitMeshSlice(
      BufferBuilder builder,
      StellarisEntityMeshCapture.CapturedMesh mesh,
      float ox, float oy, float oz,
      float scale,
      float polarity,
      float strain,
      float seed,
      float alpha
   ) {
      float midY = mesh.height * 0.5F;
      // 控制总顶点数平衡画质与性能：若单个复杂实体超过 900 三角形则均匀跳采保轮廓完整
      int step = mesh.triCount > 900 ? 2 : 1;
      for (int t = 0; t < mesh.triCount; t += step) {
         int nBase = t * 3;
         int pBase = t * 9;
         float nx = mesh.triNorm[nBase];
         float ny = mesh.triNorm[nBase + 1];
         float nz = mesh.triNorm[nBase + 2];

         for (int v = 0; v < 3; v++) {
            int vi = pBase + v * 3;
            float lx = mesh.triPos[vi];
            float ly = mesh.triPos[vi + 1];
            float lz = mesh.triPos[vi + 2];

            float vx = ox + lx * scale;
            float vy = oy + midY + (ly - midY) * scale;
            float vz = oz + lz * scale;

            float by = Mth.clamp(mesh.triBodyCoord[vi + 1], 0.0F, 1.0F);
            float bx = mesh.triBodyCoord[vi];
            float bz = mesh.triBodyCoord[vi + 2];
            float rad = Mth.clamp((float)Math.sqrt(bx * bx + bz * bz), 0.0F, 1.0F);

            builder.vertex(vx, vy, vz)
               .color(polarity, strain, seed % 1.0F, alpha)
               .uv(by, rad)
               .overlayCoords(0, 10)
               .uv2(240, 240)
               .normal(nx, ny, nz)
               .endVertex();
         }
      }
   }
}
