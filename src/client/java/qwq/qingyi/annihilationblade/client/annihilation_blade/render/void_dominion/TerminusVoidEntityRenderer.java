package qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion;

import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;

import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.VoidDominionPattern;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.FxMath;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.Collection;
import java.util.Set;
import javax.annotation.Nullable;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import static qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion.TerminusVoidDominionNode.*;

/**
 * 虚无权域实体蓝图接管、14 层水平切片蒸发、3D 角标框、45° 折角引线与暗墨体素渲染器。
 * <p>
 * 复用现有 {@code StellarisStringSliceEntityMixin}（原版实体静默）与 {@code TerminusEchoEntityMixin}（微颤定格），
 * 零新增 Mixin 即可在共享 D24 硬件深度缓冲上将目标渲染为「纯黑实心体 + 1px 矩形 CAD 棱线」，彻底根治旧版史莱姆糊白。
 */
public final class TerminusVoidEntityRenderer {
   private static final Int2IntOpenHashMap SUPPRESSED_UNTIL_FRAME = new Int2IntOpenHashMap();
   private static final Int2IntOpenHashMap STASIS_UNTIL_FRAME = new Int2IntOpenHashMap();

   public static final EngineHookRegistry.EntitySuppressionHook SUPPRESSION_HOOK = new EngineHookRegistry.EntitySuppressionHook() {
      @Override
      public String hookId() {
         return "terminus_void_dominion_entity";
      }

      @Override
      public boolean isSuppressed(Entity entity, int renderFrameSeq) {
         if (entity == null || SUPPRESSED_UNTIL_FRAME.isEmpty()) {
            return false;
         }
         int until = SUPPRESSED_UNTIL_FRAME.getOrDefault(entity.getId(), Integer.MIN_VALUE);
         if (until < renderFrameSeq) {
            if (until != Integer.MIN_VALUE) {
               SUPPRESSED_UNTIL_FRAME.remove(entity.getId());
            }
            return false;
         }
         return true;
      }
   };

   public static final EngineHookRegistry.EntityStasisHook STASIS_HOOK = new EngineHookRegistry.EntityStasisHook() {
      @Override
      public String hookId() {
         return "terminus_void_dominion_stasis";
      }

      @Override
      public boolean tryPushStasis(Entity entity, int renderFrameSeq, PoseStack poseStack) {
         if (entity == null || STASIS_UNTIL_FRAME.isEmpty()) {
            return false;
         }
         int until = STASIS_UNTIL_FRAME.getOrDefault(entity.getId(), Integer.MIN_VALUE);
         if (until < renderFrameSeq) {
            if (until != Integer.MIN_VALUE) {
               STASIS_UNTIL_FRAME.remove(entity.getId());
            }
            return false;
         }
         // 极克制 0.8cm 数字化水平像素微颤
         long ms = System.currentTimeMillis() / 35L;
         float h = (float)(((ms * 1103515245L + entity.getId() * 12345L) & 0xFFL) / 255.0 - 0.5);
         float jx = (Math.abs(h) > 0.30F) ? Math.signum(h) * 0.012F : 0.0F;
         poseStack.pushPose();
         poseStack.translate(jx, 0.0F, 0.0F);
         return true;
      }
   };

   static void markSuppressed(int entityId, int frameSeq) {
      if (entityId >= 0) {
         SUPPRESSED_UNTIL_FRAME.put(entityId, frameSeq + 1);
      }
   }

   static void markStasis(int entityId, int frameSeq) {
      if (entityId >= 0) {
         STASIS_UNTIL_FRAME.put(entityId, frameSeq + 1);
      }
   }

   public static void clearAllHooks() {
      SUPPRESSED_UNTIL_FRAME.clear();
      STASIS_UNTIL_FRAME.clear();
   }

   public static void pruneHooks(int frameSeq) {
      if (!SUPPRESSED_UNTIL_FRAME.isEmpty()) {
         SUPPRESSED_UNTIL_FRAME.int2IntEntrySet().removeIf(e -> e.getIntValue() < frameSeq);
      }
      if (!STASIS_UNTIL_FRAME.isEmpty()) {
         STASIS_UNTIL_FRAME.int2IntEntrySet().removeIf(e -> e.getIntValue() < frameSeq);
      }
   }

   @Nullable private ByteBufferBuilder solidMem;
   @Nullable private ByteBufferBuilder lineMem;
   @Nullable private BufferBuilder solidBuilder;
   @Nullable private BufferBuilder lineBuilder;
   @Nullable private EngineVertexBuffer solidVbo;
   @Nullable private EngineVertexBuffer lineVbo;
   private final boolean[] hasSolid = new boolean[1];
   private final boolean[] hasLine = new boolean[1];
   private final int[] solidVerts = new int[1];
   private final int[] lineVerts = new int[1];
   private int diagErrorLogs;
   private int diagDrawLogs;
   private final Vector3f camRight = new Vector3f(1.0F, 0.0F, 0.0F);

   void build(
      FxFrame frame,
      Vec3 domeCenter,
      Vector3f basisRight,
      Vector3f basisUp,
      float scale,
      float t,
      float alpha,
      Collection<TargetEntry> targets,
      Set<Integer> activeIds,
      int renderFrameSeq
   ) {
      this.hasSolid[0] = false;
      this.hasLine[0] = false;
      if (alpha <= 0.003F || targets.isEmpty()) {
         return;
      }
      this.camRight.set(frame.left).negate().normalize();
      Vector3f domeRel = frame.rel(domeCenter);

      float catalogIn = FxMath.window(t, VoidDominionPattern.EXPAND_END_TICK, VoidDominionPattern.EXPAND_END_TICK + 3.0F);
      float catalogLock = FxMath.easeOutCubic(FxMath.window(t, VoidDominionPattern.EXPAND_END_TICK, VoidDominionPattern.EXPAND_END_TICK + 4.5F));
      float collapseOut = 1.0F - FxMath.window(t, VoidDominionPattern.ZERO_SNAP_TICK - 1.5F, VoidDominionPattern.ZERO_SNAP_TICK + 0.5F);
      float collapseProg = FxMath.easeInCubic(FxMath.window(t, VoidDominionPattern.COLLAPSE_TICK, VoidDominionPattern.ZERO_SNAP_TICK - 1.0F));
      boolean inDomainActive = t >= VoidDominionPattern.EXPAND_END_TICK - 1.0F && t < VoidDominionPattern.RESTORE_START_TICK;

      discardSingle(this.solidBuilder); this.solidBuilder = null;
      discardSingle(this.lineBuilder); this.lineBuilder = null;
      if (this.solidMem == null) this.solidMem = new ByteBufferBuilder(262144);
      if (this.lineMem == null) this.lineMem = new ByteBufferBuilder(131072);
      this.solidBuilder = new BufferBuilder(this.solidMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      this.lineBuilder = new BufferBuilder(this.lineMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      try {
         int leaderCount = 0;
         for (TargetEntry target : targets) {
            boolean aliveInDomain = activeIds.contains(target.entityId) && target.impactAge < 0;
            float elapsed = target.impactAge >= 0 ? (t - target.impactAge) : -1.0F;
            boolean inErase = target.impactAge >= 0 && elapsed >= 0.0F && elapsed < 10.5F;

            // 1. 实体网格（Tier 0 & Tier 1）：写入共享 D24 纯黑实心 + 1px 矩形 CAD 棱线 + 14 层水平切片蒸发
            if (target.tier <= 1 && target.mesh != null && inDomainActive && ((aliveInDomain && catalogIn > 0.01F) || inErase)) {
               if (!target.synthetic) {
                  markSuppressed(target.entityId, renderFrameSeq);
               }
               float eraseProg = inErase ? FxMath.window(elapsed, 0.4F, 10.2F) : 0.0F;
               float meshAlpha = alpha * (inErase ? (1.0F - FxMath.window(elapsed, 8.2F, 10.5F)) : catalogIn) * collapseOut;
               if (meshAlpha > 0.01F) {
                  float scanY = fract(t * 0.065F + target.seed01 * 3.0F);
                  emitEntityMesh(this.solidBuilder, frame, target, eraseProg, scanY, meshAlpha);
               }
            } else if (aliveInDomain && !target.synthetic && t >= VoidDominionPattern.EXPAND_END_TICK && t < VoidDominionPattern.COLLAPSE_TICK) {
               markStasis(target.entityId, renderFrameSeq);
            }

            // 2. 编目期 3D L型角标框 + 45° 折角 CAD 引出线
            if (aliveInDomain && target.tier <= 1 && catalogIn > 0.01F && t < VoidDominionPattern.COLLAPSE_TICK + 2.0F) {
               float bracketAlpha = alpha * catalogIn * (1.0F - FxMath.window(t, VoidDominionPattern.COLLAPSE_TICK, VoidDominionPattern.COLLAPSE_TICK + 2.0F));
               float lockScale = Mth.lerp(catalogLock, 1.38F, 1.0F);
               emitSelectionBrackets(this.lineBuilder, frame, target, scale, lockScale, bracketAlpha);

               if (target.tier == 0 && leaderCount < TIER0_LEADER_LIMIT) {
                  emitAngledLeader(this.lineBuilder, frame, domeRel, basisRight, basisUp, scale, target, leaderCount, TIER0_LEADER_LIMIT, bracketAlpha);
                  leaderCount++;
               }
            }

            // 3. 处决瞬间水平白炽删除线（0..3.0t）
            if (target.impactAge >= 0 && elapsed >= 0.0F && elapsed < 3.0F) {
               float draw = FxMath.easeOutCubic(FxMath.window(elapsed, 0.0F, 0.72F));
               float flash = (1.0F - FxMath.window(elapsed, 0.45F, 3.0F)) * alpha;
               if (flash > 0.01F) {
                  Vector3f cRel = frame.rel(target.center);
                  float span = Math.max(1.75F, target.width * 2.45F) * scale;
                  Vector3f lEnd = new Vector3f(cRel).fma(-span * 0.52F, this.camRight);
                  Vector3f rEnd = new Vector3f(lEnd).fma(span * 1.04F * draw, this.camRight);
                  float hw = distHalfWidth(cRel, 0.022F * scale, 0.0014F);
                  emitCameraRibbon(this.lineBuilder, lEnd, rEnd, hw, 0.0F, 1.0F, 255, 255, 255, toByte(flash), packUv1(2, target.seed01), 0, 0, 0);
               }
            }

            // 4. 暗墨翻滚体素残骸（处决 2.6t 后出现，坍缩期螺旋吸入中枢）
            if (target.impactAge >= 0 && target.darkVoxels.length > 0 && t < VoidDominionPattern.ZERO_SNAP_TICK + 0.5F) {
               float debrisAge = t - target.impactAge - 2.6F;
               if (debrisAge >= 0.0F && debrisAge < 36.0F) {
                  float ageFade = FxMath.window(debrisAge, 0.0F, 1.0F) * (1.0F - FxMath.window(debrisAge, 26.0F, 36.0F)) * alpha;
                  int aByte = toByte(ageFade * 0.96F);
                  if (aByte > 2) {
                     for (DarkVoxel v : target.darkVoxels) {
                        float sz = v.size() * (1.0F - collapseProg * 0.78F);
                        if (sz <= 0.008F) continue;
                        Vector3f vp = frame.rel(v.position(t, target.impactAge, target.center, domeCenter));
                        emitTumblingVoxel(this.solidBuilder, vp, sz, t * v.spinRate() + v.phase(), aByte);
                     }
                  }
               }
            }
         }

         this.solidVbo = uploadSingle(this.solidBuilder, this.solidVbo, this.hasSolid, this.solidVerts);
         this.lineVbo = uploadSingle(this.lineBuilder, this.lineVbo, this.hasLine, this.lineVerts);
         this.solidBuilder = null;
         this.lineBuilder = null;
      } catch (Throwable err) {
         if (this.diagErrorLogs < 5) {
            this.diagErrorLogs++;
            AnnihilationBladeex.LOGGER.error("[VoidDominion Diag] entity.build EXCEPTION at t=" + t, err);
         }
         discardSingle(this.solidBuilder);
         discardSingle(this.lineBuilder);
         this.solidBuilder = null;
         this.lineBuilder = null;
      }
   }

   boolean hasGeometry() {
      return this.hasSolid[0] || this.hasLine[0];
   }

   boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      EngineShaderProgram shader = TerminusShaders.voidEntityBody;
      if (shader == null || !this.hasGeometry()) {
         return false;
      }
      boolean drew = false;
      if (this.hasSolid[0] && this.solidVbo != null) {
         if (ctx.hasGeoDepth()) {
            EngineGlState.enableDepthTest();
            EngineGlState.depthFunc(GL11.GL_LEQUAL);
            EngineGlState.depthMask(true);
         }
         EngineGlState.disableCull();
         drew |= this.drawVbo(shader, this.solidVbo, frame, ctx);
      }
      if (this.hasLine[0] && this.lineVbo != null) {
         if (ctx.hasGeoDepth()) {
            EngineGlState.enableDepthTest();
            EngineGlState.depthFunc(GL11.GL_LEQUAL);
            EngineGlState.depthMask(false);
         }
         EngineGlState.disableCull();
         drew |= this.drawVbo(shader, this.lineVbo, frame, ctx);
      }
      EngineGlState.depthMask(false);
      EngineGlState.disableDepthTest();
      return drew;
   }

   boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      EngineShaderProgram shader = TerminusShaders.voidEntityHdr;
      if (shader == null || !this.hasGeometry()) {
         return false;
      }
      boolean drew = false;
      if (ctx.hasGeoDepth()) {
         EngineGlState.enableDepthTest();
         EngineGlState.depthFunc(GL11.GL_LEQUAL);
         EngineGlState.depthMask(false);
      }
      EngineGlState.disableCull();
      if (this.hasSolid[0] && this.solidVbo != null) {
         drew |= this.drawVbo(shader, this.solidVbo, frame, ctx);
      }
      if (this.hasLine[0] && this.lineVbo != null) {
         drew |= this.drawVbo(shader, this.lineVbo, frame, ctx);
      }
      EngineGlState.disableDepthTest();
      return drew;
   }

   private boolean drawVbo(EngineShaderProgram shader, EngineVertexBuffer vbo, FxFrame frame, EnginePipeline.RenderContext ctx) {
      // 修复：必须调用 shader.setSampler 而非 RenderSystem.setShaderTexture，确保 Sampler1 真正绑定场景深度！
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("CamRight").set(this.camRight.x, this.camRight.y, this.camRight.z, 0.0F);
      boolean log = this.diagDrawLogs < 2;
      if (log) this.diagDrawLogs++;
      vbo.bind();
      shader.apply();
      try {
         vbo.draw();
         if (log) {
            AnnihilationBladeex.LOGGER.info(
               "[VoidDominion Diag] entity.draw: prog={} depthTex={} solidVerts={} lineVerts={} glErr={}",
               shader.getId(), ctx.depthTex(), this.solidVerts[0], this.lineVerts[0], GL11.glGetError()
            );
         }
         return true;
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         EngineVertexBuffer.unbind();
      }
   }

   int solidVertCount() {
      return this.solidVerts[0];
   }

   int lineVertCount() {
      return this.lineVerts[0];
   }

   void destroy() {
      discardSingle(this.solidBuilder);
      discardSingle(this.lineBuilder);
      this.solidBuilder = null;
      this.lineBuilder = null;
      closeVbo(this.solidVbo);
      closeVbo(this.lineVbo);
      this.solidVbo = null;
      this.lineVbo = null;
      if (this.solidMem != null) { this.solidMem.close(); this.solidMem = null; }
      if (this.lineMem != null) { this.lineMem.close(); this.lineMem = null; }
   }

   // ───────────────────────────── 几何发射 ─────────────────────────────

   private static void emitEntityMesh(BufferBuilder bb, FxFrame frame, TargetEntry target, float eraseProg, float scanY, float alpha) {
      EntityMeshCapture.CapturedMesh mesh = target.mesh;
      if (mesh == null) return;
      Vector3f footRel = frame.rel(target.foot);
      float fx = footRel.x, fy = footRel.y, fz = footRel.z;
      float[] pos = mesh.triPos;
      float[] norm = mesh.triNorm;
      float[] bc = mesh.triBodyCoord;
      byte[] masks = target.edgeHideMasks;
      int aByte = toByte(alpha);
      int uv1x = packUv1(0, target.seed01);
      int uv1y = packU14(eraseProg);
      int uv2x = packU14(scanY);
      int maxTris = (target.tier == 0) ? mesh.triCount : Math.min(mesh.triCount, 420);

      for (int i = 0; i < maxTris; i++) {
         int p = i * 9;
         int n = i * 3;
         int hideMask = (masks != null && i < masks.length) ? (masks[i] & 7) : 0;
         float nx = norm[n], ny = norm[n + 1], nz = norm[n + 2];
         float by0 = Mth.clamp(bc[p + 1], 0.0F, 1.0F);
         float by1 = Mth.clamp(bc[p + 4], 0.0F, 1.0F);
         float by2 = Mth.clamp(bc[p + 7], 0.0F, 1.0F);
         emitVert(bb, fx + pos[p],     fy + pos[p + 1], fz + pos[p + 2], 255, 255, 255, aByte, 0.0F, by0, uv1x, uv1y, uv2x, hideMask, nx, ny, nz);
         emitVert(bb, fx + pos[p + 3], fy + pos[p + 4], fz + pos[p + 5], 255, 255, 255, aByte, 0.5F, by1, uv1x, uv1y, uv2x, hideMask, nx, ny, nz);
         emitVert(bb, fx + pos[p + 6], fy + pos[p + 7], fz + pos[p + 8], 255, 255, 255, aByte, 1.0F, by2, uv1x, uv1y, uv2x, hideMask, nx, ny, nz);
      }
   }

   private static void emitSelectionBrackets(BufferBuilder bb, FxFrame frame, TargetEntry target, float scale, float lockScale, float alpha) {
      Vector3f c = frame.rel(target.center);
      float hx = target.width * 0.62F * lockScale;
      float hy = target.height * 0.56F * lockScale;
      float hz = target.width * 0.62F * lockScale;
      float arm = Math.min(0.30F * scale, Math.min(hx, hy) * 0.62F);
      float hw = distHalfWidth(c, 0.0085F * scale, 0.00058F);
      int aByte = toByte(alpha * 0.92F);
      int uv1x = packUv1(1, target.seed01);

      Vector3f[] corners = new Vector3f[8];
      for (int i = 0; i < 8; i++) {
         corners[i] = new Vector3f(c.x + ((i & 1) == 0 ? -hx : hx), c.y + ((i & 2) == 0 ? -hy : hy), c.z + ((i & 4) == 0 ? -hz : hz));
      }
      Vector3f tip = new Vector3f();
      for (int i = 0; i < 8; i++) {
         for (int axis = 1; axis <= 4; axis <<= 1) {
            int j = i ^ axis;
            tip.set(corners[j]).sub(corners[i]).normalize().mul(arm).add(corners[i]);
            emitCameraRibbon(bb, corners[i], tip, hw, 0.0F, 1.0F, 240, 140, 255, aByte, uv1x, 0, 0, 0);
         }
      }
   }

   /** 45° 折角工程 CAD 引出线（目标顶角 → 45° 抬升折角 → 水平铭牌托线 → ∅ 主环锚点）。 */
   private static void emitAngledLeader(
      BufferBuilder bb, FxFrame frame, Vector3f domeRel, Vector3f bRight, Vector3f bUp,
      float scale, TargetEntry target, int idx, int total, float alpha
   ) {
      Vector3f start = frame.rel(target.foot.add(0.0, target.height + 0.08, 0.0));
      Vector3f side = new Vector3f(frame.left).negate().normalize();
      float rise = 0.34F * scale;
      Vector3f elbow = new Vector3f(start).fma(rise, side).add(0.0F, rise, 0.0F);
      Vector3f shelf = new Vector3f(elbow).fma(1.24F * scale, side);

      float ang = FxMath.TAU * idx / Math.max(1, total) - (float)(Math.PI * 0.5);
      Vector3f anchor = new Vector3f(domeRel).fma((float)Math.cos(ang) * 2.42F * scale, bRight).fma((float)Math.sin(ang) * 2.42F * scale, bUp);

      float hw = distHalfWidth(start, 0.0065F * scale, 0.00048F);
      int aShort = toByte(alpha * 0.85F);
      int aLong = toByte(alpha * 0.34F);
      int uv1x = packUv1(1, target.seed01);
      emitCameraRibbon(bb, start, elbow, hw, 0.0F, 0.25F, 230, 120, 255, aShort, uv1x, 0, 0, 0);
      emitCameraRibbon(bb, elbow, shelf, hw, 0.25F, 0.45F, 230, 120, 255, aShort, uv1x, 0, 0, 0);
      emitCameraRibbon(bb, shelf, anchor, hw * 0.82F, 0.45F, 1.0F, 160, 45, 255, aLong, uv1x, 0, 0, 0);
   }

   private static void emitTumblingVoxel(BufferBuilder bb, Vector3f c, float hs, float angle, int aByte) {
      Matrix3f rot = new Matrix3f().rotationYXZ(angle, angle * 0.73F, angle * 0.41F);
      Vector3f ax = new Vector3f(1, 0, 0).mul(rot);
      Vector3f ay = new Vector3f(0, 1, 0).mul(rot);
      Vector3f az = new Vector3f(0, 0, 1).mul(rot);
      Vector3f[] v = new Vector3f[8];
      for (int i = 0; i < 8; i++) {
         v[i] = new Vector3f(c).fma((i & 1) == 0 ? -hs : hs, ax).fma((i & 2) == 0 ? -hs : hs, ay).fma((i & 4) == 0 ? -hs : hs, az);
      }
      int[][] faces = { {0, 1, 5, 4}, {2, 6, 7, 3}, {0, 4, 6, 2}, {1, 3, 7, 5}, {0, 2, 3, 1}, {4, 5, 7, 6} };
      int uv1x = packUv1(3, 0.0F);
      for (int[] f : faces) {
         Vector3f p0 = v[f[0]], p1 = v[f[1]], p2 = v[f[2]], p3 = v[f[3]];
         // 隐藏共享对角线 (p0-p2)：三角 1 隐藏 bit 1 (opp p1)，三角 2 隐藏 bit 2 (opp p3)
         emitVert(bb, p0.x, p0.y, p0.z, 255, 255, 255, aByte, 0, 0, uv1x, 0, 0, 2, 0, 1, 0);
         emitVert(bb, p1.x, p1.y, p1.z, 255, 255, 255, aByte, 1, 0, uv1x, 0, 0, 2, 0, 1, 0);
         emitVert(bb, p2.x, p2.y, p2.z, 255, 255, 255, aByte, 1, 1, uv1x, 0, 0, 2, 0, 1, 0);
         emitVert(bb, p0.x, p0.y, p0.z, 255, 255, 255, aByte, 0, 0, uv1x, 0, 0, 4, 0, 1, 0);
         emitVert(bb, p2.x, p2.y, p2.z, 255, 255, 255, aByte, 1, 1, uv1x, 0, 0, 4, 0, 1, 0);
         emitVert(bb, p3.x, p3.y, p3.z, 255, 255, 255, aByte, 0, 1, uv1x, 0, 0, 4, 0, 1, 0);
      }
   }

   private static float fract(float v) {
      return v - (float)Math.floor(v);
   }
}
