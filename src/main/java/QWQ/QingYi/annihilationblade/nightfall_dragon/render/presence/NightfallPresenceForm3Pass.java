package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexBuffer.Usage;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.Collection;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 三态终焉神陨「太古黑蚀龙皇」专属几何合批、真吞光吸收与 Stage 2b 蚀日外环热浪绘制器。
 * <p>
 * 维护常态与 F5 近距透化双批次动态 VBO：巨翼与小龙皇微缩翼（{@code nf_dragon_wing / nf_dragon_wing_hdr}）、
 * 弯月暗焰拖裙（只读深度）以及吞光死黑蚀日扁球（Body 写共享 D24 深度与暗底，Absorption 通道写 {@code hdrGeo.a}）。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallPresenceForm3Pass {
   private static final int MAX_FADED_SLOTS = ShadowProxy.MAX_PLAYERS;
   private static final Matrix4f IDENTITY = new Matrix4f().identity();

   private static final class FadedSlot {
      @Nullable VertexBuffer wingBodyVbo;
      int wingBodyVerts;
      @Nullable VertexBuffer wingFlameVbo;
      int wingFlameVerts;
      @Nullable VertexBuffer eclipseVbo;
      int eclipseVerts;
      float f5Vis = 1.0F;
      float floorLight = 0.72F;
      float combat;

      void resetCounts() {
         this.wingBodyVerts = 0;
         this.wingFlameVerts = 0;
         this.eclipseVerts = 0;
         this.f5Vis = 1.0F;
         this.floorLight = 0.72F;
         this.combat = 0.0F;
      }

      boolean hasOpaque() {
         return (this.wingBodyVerts > 0 && this.wingBodyVbo != null)
            || (this.eclipseVerts > 0 && this.eclipseVbo != null);
      }

      boolean hasAny() {
         return this.wingBodyVerts > 0 || this.wingFlameVerts > 0 || this.eclipseVerts > 0;
      }
   }

   private final BufferBuilder wingBodyBuilder = new BufferBuilder(524288);
   private final BufferBuilder wingFlameBuilder = new BufferBuilder(131072);
   private final BufferBuilder eclipseBuilder = new BufferBuilder(65536);
   private final BufferBuilder warpBuilder = new BufferBuilder(8192);

   @Nullable private VertexBuffer normalWingBodyVbo;
   private int normalWingBodyVerts;
   @Nullable private VertexBuffer normalWingFlameVbo;
   private int normalWingFlameVerts;
   @Nullable private VertexBuffer normalEclipseVbo;
   private int normalEclipseVerts;
   private float normalFloorLight = 0.72F;
   private float normalCombat;

   private final FadedSlot[] fadedSlots = new FadedSlot[MAX_FADED_SLOTS];
   private int activeFadedCount;
   private boolean hasEclipseDraw;

   @Nullable private VertexBuffer warpVbo;
   private int lastWarpVerts;
   private final double[] tmpEclipse = new double[5];

   NightfallPresenceForm3Pass() {
      for (int i = 0; i < MAX_FADED_SLOTS; i++) {
         this.fadedSlots[i] = new FadedSlot();
      }
   }

   void resetFrame() {
      this.normalWingBodyVerts = 0;
      this.normalWingFlameVerts = 0;
      this.normalEclipseVerts = 0;
      this.normalFloorLight = 0.72F;
      this.normalCombat = 0.0F;
      this.activeFadedCount = 0;
      this.hasEclipseDraw = false;
      for (int i = 0; i < MAX_FADED_SLOTS; i++) {
         this.fadedSlots[i].resetCounts();
      }
   }

   void beginBatch() {
      this.wingBodyBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.wingFlameBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.eclipseBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
   }

   BufferBuilder wingBodyBuilder() {
      return this.wingBodyBuilder;
   }

   BufferBuilder wingFlameBuilder() {
      return this.wingFlameBuilder;
   }

   BufferBuilder eclipseBuilder() {
      return this.eclipseBuilder;
   }

   void finishNormalBatch(int wingBodyVerts, int wingFlameVerts, int eclipseVerts, float floorLight, float combat) {
      this.normalFloorLight = Mth.clamp(floorLight, 0.0F, 1.0F);
      this.normalCombat = Mth.clamp(combat, 0.0F, 1.0F);
      this.normalWingBodyVerts = uploadOrDiscard(
         this.wingBodyBuilder, wingBodyVerts, wingBodyVerts > 0 ? ensureNormalWingBodyVbo() : null
      );
      this.normalWingFlameVerts = uploadOrDiscard(
         this.wingFlameBuilder, wingFlameVerts, wingFlameVerts > 0 ? ensureNormalWingFlameVbo() : null
      );
      this.normalEclipseVerts = uploadOrDiscard(
         this.eclipseBuilder, eclipseVerts, eclipseVerts > 0 ? ensureNormalEclipseVbo() : null
      );
      if (this.normalEclipseVerts > 0) {
         this.hasEclipseDraw = true;
      }
   }

   /**
    * 上传指定槽位的 F5 近距透化三态批次（槽位索引与 {@code NightfallPresenceFx.fadedBatches} 一一对应）。
    */
   boolean finishFadedBatch(
      int slotIdx, int wingBodyVerts, int wingFlameVerts, int eclipseVerts,
      float f5Vis, float floorLight, float combat
   ) {
      if (slotIdx < 0 || slotIdx >= MAX_FADED_SLOTS) {
         uploadOrDiscard(this.wingBodyBuilder, 0, null);
         uploadOrDiscard(this.wingFlameBuilder, 0, null);
         uploadOrDiscard(this.eclipseBuilder, 0, null);
         return false;
      }
      FadedSlot slot = this.fadedSlots[slotIdx];
      slot.resetCounts();
      int upBody = uploadOrDiscard(
         this.wingBodyBuilder, wingBodyVerts, wingBodyVerts > 0 ? ensureFadedWingBodyVbo(slot) : null
      );
      int upFlame = uploadOrDiscard(
         this.wingFlameBuilder, wingFlameVerts, wingFlameVerts > 0 ? ensureFadedWingFlameVbo(slot) : null
      );
      int upEclipse = uploadOrDiscard(
         this.eclipseBuilder, eclipseVerts, eclipseVerts > 0 ? ensureFadedEclipseVbo(slot) : null
      );
      slot.wingBodyVerts = upBody;
      slot.wingFlameVerts = upFlame;
      slot.eclipseVerts = upEclipse;
      slot.f5Vis = Mth.clamp(f5Vis, 0.0F, 1.0F);
      slot.floorLight = Mth.clamp(floorLight, 0.0F, 1.0F);
      slot.combat = Mth.clamp(combat, 0.0F, 1.0F);
      if (upEclipse > 0) {
         this.hasEclipseDraw = true;
      }
      if (slot.hasAny()) {
         if (slotIdx + 1 > this.activeFadedCount) {
            this.activeFadedCount = slotIdx + 1;
         }
         return true;
      }
      return false;
   }

   boolean hasAnyDraw() {
      if (this.normalWingBodyVerts > 0 || this.normalWingFlameVerts > 0 || this.normalEclipseVerts > 0) {
         return true;
      }
      for (int i = 0; i < this.activeFadedCount; i++) {
         if (this.fadedSlots[i].hasAny()) {
            return true;
         }
      }
      return false;
   }

   /** 仅在当前帧存在三态黑蚀日顶点且 {@code nf_eclipse_core} 就绪时返回 {@code true}。 */
   boolean hasEclipse() {
      return this.hasEclipseDraw && NightfallShaders.eclipseCoreReady();
   }

   boolean hasFadedSlot(int slotIdx) {
      return slotIdx >= 0 && slotIdx < this.activeFadedCount && this.fadedSlots[slotIdx].hasOpaque();
   }

   /** Body 阶段常规不透明批：写入巨翼实体与死黑蚀日扁球至共享 D24 深度与本体缓冲。 */
   boolean renderNormalOpaqueBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      boolean drew = false;
      ShaderInstance wingShd = NightfallShaders.dragonWing;
      if (wingShd != null && this.normalWingBodyVerts > 0 && this.normalWingBodyVbo != null) {
         drawWingPass(
            wingShd, this.normalWingBodyVbo, frame, ctx,
            1.0F, 1.0F, 1.0F, this.normalFloorLight, this.normalCombat,
            true, false, ctx.hasGeoDepth()
         );
         drew = true;
      }
      ShaderInstance eclipseShd = NightfallShaders.eclipseCore;
      if (eclipseShd != null && this.normalEclipseVerts > 0 && this.normalEclipseVbo != null) {
         drawEclipsePass(
            eclipseShd, this.normalEclipseVbo, frame, ctx,
            0.0F, 1.0F, 1.0F, this.normalFloorLight, this.normalCombat,
            false, ctx.hasGeoDepth()
         );
         drew = true;
      }
      return drew;
   }

   /** F5 近距透化 Pass A：将同玩家的巨翼实体与死黑蚀日扁球合入共享 D24 深度预写，防止双层自透。 */
   void renderFadedDepthPrePass(int slotIdx, FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (!ctx.hasGeoDepth() || slotIdx < 0 || slotIdx >= this.activeFadedCount) {
         return;
      }
      FadedSlot slot = this.fadedSlots[slotIdx];
      ShaderInstance wingShd = NightfallShaders.dragonWing;
      if (wingShd != null && slot.wingBodyVerts > 0 && slot.wingBodyVbo != null) {
         drawWingPass(
            wingShd, slot.wingBodyVbo, frame, ctx,
            1.0F, slot.f5Vis, 1.0F, slot.floorLight, slot.combat,
            true, true, true
         );
      }
      ShaderInstance eclipseShd = NightfallShaders.eclipseCore;
      if (eclipseShd != null && slot.eclipseVerts > 0 && slot.eclipseVbo != null) {
         drawEclipsePass(
            eclipseShd, slot.eclipseVbo, frame, ctx,
            0.0F, slot.f5Vis, 1.0F, slot.floorLight, slot.combat,
            true, true
         );
      }
   }

   /** F5 近距透化 Pass B：按 {@code GL_LEQUAL} 仅对最前表层输出巨翼实体与死黑蚀日暗底。 */
   boolean renderFadedOpaqueBody(int slotIdx, FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (slotIdx < 0 || slotIdx >= this.activeFadedCount) {
         return false;
      }
      FadedSlot slot = this.fadedSlots[slotIdx];
      boolean drew = false;
      ShaderInstance wingShd = NightfallShaders.dragonWing;
      if (wingShd != null && slot.wingBodyVerts > 0 && slot.wingBodyVbo != null) {
         drawWingPass(
            wingShd, slot.wingBodyVbo, frame, ctx,
            slot.f5Vis, slot.f5Vis, 1.0F, slot.floorLight, slot.combat,
            true, false, false
         );
         drew = true;
      }
      ShaderInstance eclipseShd = NightfallShaders.eclipseCore;
      if (eclipseShd != null && slot.eclipseVerts > 0 && slot.eclipseVbo != null) {
         drawEclipsePass(
            eclipseShd, slot.eclipseVbo, frame, ctx,
            0.0F, slot.f5Vis, 1.0F, slot.floorLight, slot.combat,
            false, false
         );
         drew = true;
      }
      return drew;
   }

   /** Body 阶段半透明弯月暗焰拖裙（只读共享 D24，须在全部不透明件之后绘制）。 */
   boolean renderWingFlamesBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance wingShd = NightfallShaders.dragonWing;
      if (wingShd == null) {
         return false;
      }
      boolean drew = false;
      try {
         if (this.normalWingFlameVerts > 0 && this.normalWingFlameVbo != null) {
            drawWingPass(
               wingShd, this.normalWingFlameVbo, frame, ctx,
               1.0F, 1.0F, 1.0F, this.normalFloorLight, this.normalCombat,
               true, false, false
            );
            drew = true;
         }
         for (int i = 0; i < this.activeFadedCount; i++) {
            FadedSlot slot = this.fadedSlots[i];
            if (slot.wingFlameVerts > 0 && slot.wingFlameVbo != null) {
               drawWingPass(
                  wingShd, slot.wingFlameVbo, frame, ctx,
                  slot.f5Vis, slot.f5Vis, 1.0F, slot.floorLight, slot.combat,
                  true, false, false
               );
               drew = true;
            }
         }
      } finally {
         resetWingUniformDefaults(wingShd);
      }
      return drew;
   }

   /** HDR 阶段绘制三态巨翼实体与弯月暗焰拖裙，退出前将 {@code NearVisibility} 恢复为 {@code 1.0F}。 */
   boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance wingHdr = NightfallShaders.dragonWingHdr;
      if (wingHdr == null) {
         return false;
      }
      boolean drew = false;
      try {
         if (this.normalWingBodyVerts > 0 && this.normalWingBodyVbo != null) {
            drawWingPass(
               wingHdr, this.normalWingBodyVbo, frame, ctx,
               1.0F, 1.0F, 1.12F, this.normalFloorLight, this.normalCombat,
               false, false, false
            );
            drew = true;
         }
         if (this.normalWingFlameVerts > 0 && this.normalWingFlameVbo != null) {
            drawWingPass(
               wingHdr, this.normalWingFlameVbo, frame, ctx,
               1.0F, 1.0F, 1.08F, this.normalFloorLight, this.normalCombat,
               false, false, false
            );
            drew = true;
         }
         for (int i = 0; i < this.activeFadedCount; i++) {
            FadedSlot slot = this.fadedSlots[i];
            if (slot.wingBodyVerts > 0 && slot.wingBodyVbo != null) {
               drawWingPass(
                  wingHdr, slot.wingBodyVbo, frame, ctx,
                  slot.f5Vis, slot.f5Vis, 1.12F, slot.floorLight, slot.combat,
                  false, false, false
               );
               drew = true;
            }
            if (slot.wingFlameVerts > 0 && slot.wingFlameVbo != null) {
               drawWingPass(
                  wingHdr, slot.wingFlameVbo, frame, ctx,
                  slot.f5Vis, slot.f5Vis, 1.08F, slot.floorLight, slot.combat,
                  false, false, false
               );
               drew = true;
            }
         }
      } finally {
         resetWingUniformDefaults(wingHdr);
      }
      return drew;
   }

   /**
    * 吞光吸收子通道：以 {@code nf_eclipse_core (EclipseMeta.x=1.0)} 绘制蚀日球体，
    * 向 {@code hdrGeo.a} 写入吸收掩码并同时叠加切线紫金日冕与双贝利珠。
    */
   boolean renderAbsorption(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (!this.hasEclipse()) {
         return false;
      }
      ShaderInstance eclipseShd = NightfallShaders.eclipseCore;
      if (eclipseShd == null) {
         return false;
      }
      boolean drew = false;
      try {
         if (this.normalEclipseVerts > 0 && this.normalEclipseVbo != null) {
            drawEclipsePass(
               eclipseShd, this.normalEclipseVbo, frame, ctx,
               1.0F, 1.0F, 1.06F, this.normalFloorLight, this.normalCombat,
               false, false
            );
            drew = true;
         }
         for (int i = 0; i < this.activeFadedCount; i++) {
            FadedSlot slot = this.fadedSlots[i];
            if (slot.eclipseVerts > 0 && slot.eclipseVbo != null) {
               drawEclipsePass(
                  eclipseShd, slot.eclipseVbo, frame, ctx,
                  1.0F, slot.f5Vis, 1.06F, slot.floorLight, slot.combat,
                  false, false
               );
               drew = true;
            }
         }
      } finally {
         RenderSystem.colorMask(true, true, true, true);
         RenderSystem.depthMask(false);
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
      return drew;
   }

   /** Stage 2b 三态黑蚀日外环克制引力热浪折射绘制（仅覆盖外圈日冕，避开死黑球心）。 */
   boolean renderForm3WarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = NightfallShaders.heatWarp;
      if (shader == null || frame == null) {
         return false;
      }
      int verts = 0;
      this.warpBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      try {
         verts = appendForm3WarpBillboards(this.warpBuilder, frame, this.tmpEclipse);
      } finally {
         BufferBuilder.RenderedBuffer rendered = this.warpBuilder.endOrDiscardIfEmpty();
         if (rendered != null && verts > 0) {
            if (this.warpVbo == null) {
               this.warpVbo = new VertexBuffer(Usage.DYNAMIC);
            }
            this.warpVbo.bind();
            this.warpVbo.upload(rendered);
            VertexBuffer.unbind();
            this.lastWarpVerts = verts;
         } else {
            if (rendered != null) {
               rendered.release();
            }
            this.lastWarpVerts = 0;
         }
      }

      if (this.lastWarpVerts <= 0 || this.warpVbo == null) {
         return false;
      }
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("WarpMeta").set(1.0F, ctx.noise3dTex() > 0 ? 1.0F : 0.0F, 0.0F, 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());

      this.warpVbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.warpVbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
      return true;
   }

   private static int appendForm3WarpBillboards(BufferBuilder bb, FxFrame frame, double[] tmpEc) {
      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      float cfgAlpha = cfg.presenceAlpha();
      if (!cfg.rendererEnabled() || !cfg.presenceEnabled() || cfgAlpha <= 0.08F) return 0;
      Collection<NightfallPresenceController.TrackedEntry> entries = NightfallPresenceController.INSTANCE.trackedEntries();
      if (entries.isEmpty()) return 0;

      int verts = 0, processed = 0;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (processed >= NightfallPresenceForm3Vfx.MAX_PLAYERS) break;
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive() || entry.simplifiedLod) continue;
         NightfallPresencePhysics p = entry.physics;
         float w2 = p.finalFormWeight(), eff = p.effectiveAlpha() * cfgAlpha;
         float f5Vis = p.f5NearFadeVis(), f5Atten = f5Vis * f5Vis;
         if (w2 <= 0.22F || eff <= 0.14F || f5Atten <= 0.05F) continue;

         NightfallPresenceForm3Vfx.resolveEclipseParams(entry.entityId, p, tmpEc);
         double ecx = tmpEc[0], ecy = tmpEc[1], ecz = tmpEc[2];
         float eclipseR = (float)tmpEc[3], crownSc = (float)tmpEc[4];
         float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
         float baseStr = Mth.clamp((0.24F + 0.22F * combat) * eff * w2 * f5Atten, 0.0F, 0.56F);
         float ringR = eclipseR * 1.64F, diskHalf = eclipseR * 0.44F;
         float spin = p.periodicTimeSec() * 0.26F;
         NightfallPresenceSpecs.BackBasis b = p.basis;

         // 沿蚀日外环布置 6 个软盘，内缘距死黑球面保留 >= 0.20*R 间距以维持视界边缘锐度
         for (int k = 0; k < 6; k++) {
            float ang = spin + (k / 6.0F) * Mth.TWO_PI;
            float ca = Mth.cos(ang), sa = Mth.sin(ang);
            double wx = ecx + (b.left.x * ca + b.up.x * sa) * ringR - b.forward.x * (0.10F * crownSc);
            double wy = ecy + (b.left.y * ca + b.up.y * sa) * ringR - b.forward.y * (0.10F * crownSc);
            double wz = ecz + (b.left.z * ca + b.up.z * sa) * ringR - b.forward.z * (0.10F * crownSc);
            verts += emitWarpBillboard(bb, frame, wx, wy, wz, diskHalf, baseStr, (entry.entityId * 43 + k * 37) & 255);
         }
         processed++;
      }
      return verts;
   }

   private static int emitWarpBillboard(
      BufferBuilder b, FxFrame frame, double wx, double wy, double wz, float halfSize, float strength, int seedByte
   ) {
      if (strength <= 0.02F || halfSize <= 0.05F) return 0;
      float cx = (float)(wx - frame.camera.x), cy = (float)(wy - frame.camera.y), cz = (float)(wz - frame.camera.z);
      float lx = frame.left.x * halfSize, ly = frame.left.y * halfSize, lz = frame.left.z * halfSize;
      float ux = frame.up.x * halfSize, uy = frame.up.y * halfSize, uz = frame.up.z * halfSize;
      int rByte = Mth.clamp(Math.round(strength * 255.0F), 0, 255);
      int aByte = Mth.clamp(Math.round(strength * 205.0F), 0, 255);
      putWarpVert(b, cx - lx - ux, cy - ly - uy, cz - lz - uz, rByte, aByte, 0.0F, 0.0F, seedByte);
      putWarpVert(b, cx + lx - ux, cy + ly - uy, cz + lz - uz, rByte, aByte, 1.0F, 0.0F, seedByte);
      putWarpVert(b, cx + lx + ux, cy + ly + uy, cz + lz + uz, rByte, aByte, 1.0F, 1.0F, seedByte);
      putWarpVert(b, cx - lx - ux, cy - ly - uy, cz - lz - uz, rByte, aByte, 0.0F, 0.0F, seedByte);
      putWarpVert(b, cx + lx + ux, cy + ly + uy, cz + lz + uz, rByte, aByte, 1.0F, 1.0F, seedByte);
      putWarpVert(b, cx - lx + ux, cy - ly + uy, cz - lz + uz, rByte, aByte, 0.0F, 1.0F, seedByte);
      return 6;
   }

   private static void putWarpVert(
      BufferBuilder b, float x, float y, float z, int r, int a, float u, float v, int seedByte
   ) {
      b.vertex(x, y, z).color(r, 180, 255, a).uv(u, v).overlayCoords(2, seedByte).uv2(128, 255).normal(0.0F, 1.0F, 0.0F).endVertex();
   }

   static void resetWingUniformDefaults(@Nullable ShaderInstance shader) {
      if (shader != null) {
         shader.safeGetUniform("NearVisibility").set(1.0F);
         shader.safeGetUniform("WingExtra").set(0.0F, 1.0F, 0.0F, 0.0F);
      }
   }

   private static void drawWingPass(
      ShaderInstance shader,
      VertexBuffer vbo,
      FxFrame frame,
      EnginePipeline.RenderContext ctx,
      float alphaScale,
      float f5Vis,
      float gain,
      float floorLight,
      float combat,
      boolean bodyPass,
      boolean depthPrePass,
      boolean writeDepth
   ) {
      if (depthPrePass) {
         RenderSystem.colorMask(false, false, false, false);
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LESS);
         RenderSystem.depthMask(true);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();
      } else {
         RenderSystem.colorMask(true, true, true, bodyPass);
         if (ctx.hasGeoDepth()) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(bodyPass && writeDepth);
         } else {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
         }
         RenderSystem.disableCull();
         GlGuard.syncBlendCache();
         RenderSystem.enableBlend();
         if (bodyPass) {
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
         } else {
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
         }
      }

      bindCommonFrameUniforms(shader, frame, ctx);
      shader.safeGetUniform("LocalMat").set(IDENTITY);
      shader.safeGetUniform("WingMeta").set(alphaScale, -1.0F, gain, ctx.noise3dTex() > 0 ? 1.0F : 0.0F);
      shader.safeGetUniform("NearVisibility").set(f5Vis);

      int flameTexId = NightfallShaders.vfxInkFlameTexId();
      int membraneTexId = NightfallShaders.presenceForm3WingMembraneTexId();
      float dayLight = Mth.lerp(floorLight, 0.42F, 1.0F);
      shader.safeGetUniform("WingExtra").set(depthPrePass ? 1.0F : 0.0F, dayLight, membraneTexId > 0 ? 1.0F : 0.0F, combat);

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      if (flameTexId > 0) {
         RenderSystem.setShaderTexture(1, flameTexId);
         shader.setSampler("Sampler1", flameTexId);
      }
      if (membraneTexId > 0) {
         RenderSystem.setShaderTexture(2, membraneTexId);
         shader.setSampler("Sampler2", membraneTexId);
      }

      vbo.bind();
      shader.apply();
      try {
         // shader.apply 会按 JSON 恢复混合状态，深度预写与 HDR 通道在此显式重锁
         if (depthPrePass) {
            RenderSystem.disableBlend();
            RenderSystem.colorMask(false, false, false, false);
         } else if (!bodyPass) {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
         }
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         RenderSystem.colorMask(true, true, true, bodyPass);
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static void drawEclipsePass(
      ShaderInstance shader,
      VertexBuffer vbo,
      FxFrame frame,
      EnginePipeline.RenderContext ctx,
      float passMode,
      float f5Vis,
      float hdrGain,
      float floorLight,
      float combat,
      boolean depthPrePass,
      boolean writeDepth
   ) {
      boolean absorptionPass = passMode > 0.5F;
      bindCommonFrameUniforms(shader, frame, ctx);
      shader.safeGetUniform("LocalMat").set(IDENTITY);
      shader.safeGetUniform("EclipseMeta").set(passMode, f5Vis, ctx.noise3dTex() > 0 ? 1.0F : 0.0F, hdrGain);
      shader.safeGetUniform("LightMeta").set(Mth.lerp(floorLight, 0.42F, 1.0F), 1.0F, depthPrePass ? 1.0F : 0.0F, combat);

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      int coronaTex = NightfallShaders.presenceForm3CoronaTexId();
      int sampler1Tex = coronaTex > 0 ? coronaTex : ctx.blueNoiseTex();
      RenderSystem.setShaderTexture(1, sampler1Tex);
      shader.setSampler("Sampler1", sampler1Tex);

      vbo.bind();
      shader.apply();
      try {
         // shader.apply 会按 nf_eclipse_core.json 改写混合参数，按当前阶段在 apply 之后显式锁定全部 GL 状态
         if (absorptionPass) {
            GlGuard.syncBlendCache();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(
               SourceFactor.ONE, DestFactor.ONE,
               SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA
            );
            RenderSystem.colorMask(true, true, true, true);
            if (ctx.hasGeoDepth()) {
               RenderSystem.enableDepthTest();
               RenderSystem.depthFunc(GL11.GL_LEQUAL);
            } else {
               RenderSystem.disableDepthTest();
            }
            RenderSystem.depthMask(false);
            RenderSystem.enableCull();
         } else if (depthPrePass) {
            RenderSystem.disableBlend();
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LESS);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
         } else {
            GlGuard.syncBlendCache();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(
               SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA,
               SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA
            );
            RenderSystem.colorMask(true, true, true, true);
            if (ctx.hasGeoDepth()) {
               RenderSystem.enableDepthTest();
               RenderSystem.depthFunc(GL11.GL_LEQUAL);
               RenderSystem.depthMask(writeDepth);
            } else {
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
            }
            RenderSystem.enableCull();
         }
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         RenderSystem.colorMask(true, true, true, true);
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static void bindCommonFrameUniforms(ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(frame.view);
      if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
   }

   private static int uploadOrDiscard(BufferBuilder builder, int vertexCount, @Nullable VertexBuffer vbo) {
      BufferBuilder.RenderedBuffer rendered = builder.endOrDiscardIfEmpty();
      if (rendered == null) {
         return 0;
      }
      if (vbo == null || vertexCount <= 0 || vertexCount != rendered.drawState().vertexCount()) {
         rendered.release();
         if (vertexCount > 0 && vbo != null) {
            throw new IllegalStateException("三态常驻通道顶点计数与批次不一致");
         }
         return 0;
      }
      vbo.bind();
      try {
         vbo.upload(rendered);
      } finally {
         VertexBuffer.unbind();
      }
      return vertexCount;
   }

   private VertexBuffer ensureNormalWingBodyVbo() {
      if (this.normalWingBodyVbo == null) this.normalWingBodyVbo = new VertexBuffer(Usage.DYNAMIC);
      return this.normalWingBodyVbo;
   }

   private VertexBuffer ensureNormalWingFlameVbo() {
      if (this.normalWingFlameVbo == null) this.normalWingFlameVbo = new VertexBuffer(Usage.DYNAMIC);
      return this.normalWingFlameVbo;
   }

   private VertexBuffer ensureNormalEclipseVbo() {
      if (this.normalEclipseVbo == null) this.normalEclipseVbo = new VertexBuffer(Usage.DYNAMIC);
      return this.normalEclipseVbo;
   }

   private static VertexBuffer ensureFadedWingBodyVbo(FadedSlot slot) {
      if (slot.wingBodyVbo == null) slot.wingBodyVbo = new VertexBuffer(Usage.DYNAMIC);
      return slot.wingBodyVbo;
   }

   private static VertexBuffer ensureFadedWingFlameVbo(FadedSlot slot) {
      if (slot.wingFlameVbo == null) slot.wingFlameVbo = new VertexBuffer(Usage.DYNAMIC);
      return slot.wingFlameVbo;
   }

   private static VertexBuffer ensureFadedEclipseVbo(FadedSlot slot) {
      if (slot.eclipseVbo == null) slot.eclipseVbo = new VertexBuffer(Usage.DYNAMIC);
      return slot.eclipseVbo;
   }

   void destroyGpu() {
      if (this.normalWingBodyVbo != null) { this.normalWingBodyVbo.close(); this.normalWingBodyVbo = null; }
      if (this.normalWingFlameVbo != null) { this.normalWingFlameVbo.close(); this.normalWingFlameVbo = null; }
      if (this.normalEclipseVbo != null) { this.normalEclipseVbo.close(); this.normalEclipseVbo = null; }
      for (FadedSlot slot : this.fadedSlots) {
         if (slot.wingBodyVbo != null) { slot.wingBodyVbo.close(); slot.wingBodyVbo = null; }
         if (slot.wingFlameVbo != null) { slot.wingFlameVbo.close(); slot.wingFlameVbo = null; }
         if (slot.eclipseVbo != null) { slot.eclipseVbo.close(); slot.eclipseVbo = null; }
         slot.resetCounts();
      }
      if (this.warpVbo != null) { this.warpVbo.close(); this.warpVbo = null; }
      this.normalWingBodyVerts = 0;
      this.normalWingFlameVerts = 0;
      this.normalEclipseVerts = 0;
      this.activeFadedCount = 0;
      this.hasEclipseDraw = false;
      this.lastWarpVerts = 0;
   }
}
