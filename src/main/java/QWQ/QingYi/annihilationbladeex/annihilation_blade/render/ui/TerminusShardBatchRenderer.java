package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.RenderFence;
import com.mojang.blaze3d.systems.RenderSystem;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.ImmediatelyFastCompat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/**
 * 交互式黑洞碎镜 Tooltip · 万花筒 3D 立体碎镜动态 VBO 批处理渲染器（0-GC 包内辅助）。
 * <p>
 * 由 {@link TerminusLiquidGlassPass} 持有并委派：
 * 负责 Pass Z2A（外环后夹层）与 Pass Z2B（外环前夹层）的 3D 厚度侧壁挤出、扇心顶面剖分、
 * 折射源纹理绑定及 `ab_tooltip_shards` 着色器提交，严格零活动 FBO 自采样。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusShardBatchRenderer {
   @Nullable private VertexBuffer shardVbo;

   // 0-GC 3D 碎镜顶面/底面透视顶点缓存（避免每帧在渲染循环内分配任何临时数组）
   private final float[] shardTopX = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] shardTopY = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] shardBotX = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] shardBotY = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] shardProjTmp = new float[2];
   private final float[] voidZonePxScratch = new float[4];

   void renderShardPass(
      TerminusLiquidGlassPass pass,
      GuiGraphics graphics,
      TerminusLiquidGlassPass.LayoutSpec spec,
      TerminusShardField field,
      boolean frontLayer
   ) {
      if (!pass.canRender() || !pass.isShardBackdropCaptured() || !TerminusShaders.tooltipShardsReady()) {
         return;
      }
      ShaderInstance shardShader = TerminusShaders.tooltipShards;
      if (shardShader == null) {
         return;
      }
      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
      if (masterAlpha <= 0.002F || inter.shardDeployProgress() <= 0.002F) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return;
      }

      graphics.flush();
      ImmediatelyFastCompat.flushHudBatchingIfActive();
      Matrix4f guiPose = graphics.pose().last().pose();
      float poseTx = guiPose.m30();
      float poseTy = guiPose.m31();
      double scaleX = (double)fbW / (double)spec.guiWidth();
      double scaleY = (double)fbH / (double)spec.guiHeight();
      float guiScale = (float)Math.max(1.0, 0.5 * (scaleX + scaleY));

      // 按 MICRO → LORE → CORE(常态) → 正被拖拽碎镜 顺序收集本夹层 3D 厚度侧壁与顶面三角形
      BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int triCount = 0;
      int total = field.activeCount();
      for (int passIdx = 0; passIdx < 4; passIdx++) {
         boolean draggedOnly = (passIdx == 3);
         TerminusShardField.ShardKind targetKind = passIdx == 0
            ? TerminusShardField.ShardKind.MICRO
            : (passIdx == 1 ? TerminusShardField.ShardKind.LORE : TerminusShardField.ShardKind.CORE);
         for (int i = 0; i < total; i++) {
            TerminusShardField.Shard s = field.shardAt(i);
            if (!s.active || s.effectiveFront != frontLayer
               || s.shardAlpha <= 0.005F || s.curScale <= 0.05F || s.vertexCount < 3) {
               continue;
            }
            if (draggedOnly) {
               if (!s.dragged) {
                  continue;
               }
            } else {
               if (s.dragged || s.kind != targetKind) {
                  continue;
               }
            }

            // 计算 3D 透视投影后的顶面中心与全部顶面/底面顶点
            s.projectLocalPoint3D(0.0F, 0.0F, 0.0F, this.shardProjTmp);
            float cxPx = (float)((s.curX + this.shardProjTmp[0] + poseTx) * scaleX);
            float cyPx = (float)(fbH - (s.curY + this.shardProjTmp[1] + poseTy) * scaleY);
            int ovX = Mth.clamp(Math.round(cxPx), -32760, 32760);
            int ovY = Mth.clamp(Math.round(cyPx), -32760, 32760);
            float wrappedRot = s.curRotRad % Mth.TWO_PI;
            if (wrappedRot < 0.0F) {
               wrappedRot += Mth.TWO_PI;
            }
            int rotEnc = Mth.clamp(Math.round((wrappedRot / Mth.TWO_PI) * 30000.0F), 0, 30000);
            int focusEnc = Mth.clamp(Math.round(Mth.clamp(s.focusWeight, 0.0F, 1.0F) * 30000.0F), 0, 30000);
            float centerPersp = TerminusShardField.PERSPECTIVE_FOCAL_GUI / Math.max(90.0F, TerminusShardField.PERSPECTIVE_FOCAL_GUI - s.liftZ);
            float inradPx = Math.max(1.5F, s.inradiusGui * s.curScale * centerPersp * guiScale);

            float kindCode = s.kind.shaderCode;
            float sideKindCode = -(kindCode + 1.0F);
            float r = Mth.clamp(s.kaleidoSeed, 0.0F, 1.0F);
            boolean bpFocusedSe = TerminusBlueprintInspector.INSTANCE.hasActiveFocus()
               && s.role == TerminusShardField.CoreRole.SE
               && TerminusBlueprintInspector.INSTANCE.isSeLawHighlighted(s.lawType);
            float g = Mth.clamp(bpFocusedSe ? Math.max(s.highlightEnergy, 0.88F) : s.highlightEnergy, 0.0F, 1.0F);
            float b = Mth.clamp(s.tintCode, 0.0F, 1.0F);
            float bpDim = TerminusBlueprintInspector.INSTANCE.shardReadoutAlphaMul(s);
            float a = Mth.clamp(s.shardAlpha * bpDim, 0.0F, 1.0F);

            int vc = Math.min(s.vertexCount, TerminusShardField.MAX_POLY_VERTS);
            boolean extrudeWalls = (s.kind != TerminusShardField.ShardKind.MICRO || s.boxW >= 8.5F)
               && s.thicknessGui > 0.4F && s.curScale > 0.28F;
            float thickZ = -s.thicknessGui;

            for (int v = 0; v < vc; v++) {
               s.projectLocalPoint3D(s.polyX[v], s.polyY[v], 0.0F, this.shardProjTmp);
               this.shardTopX[v] = (float)((s.curX + this.shardProjTmp[0] + poseTx) * scaleX);
               this.shardTopY[v] = (float)(fbH - (s.curY + this.shardProjTmp[1] + poseTy) * scaleY);
               if (extrudeWalls) {
                  s.projectLocalPoint3D(s.polyX[v], s.polyY[v], thickZ, this.shardProjTmp);
                  this.shardBotX[v] = (float)((s.curX + this.shardProjTmp[0] + poseTx) * scaleX);
                  this.shardBotY[v] = (float)(fbH - (s.curY + this.shardProjTmp[1] + poseTy) * scaleY);
               }
            }

            // 1. 先绘制真 3D 玻璃厚度切面侧壁（半透明顶面叠加其上时，外露侧壁晶莹闪耀、背侧壁透出柔和内全反射！）
            if (extrudeWalls) {
               float cosR = Mth.cos(s.curRotRad);
               float sinR = Mth.sin(s.curRotRad);
               float cosY = Mth.cos(s.tiltY);
               float sinY = Mth.sin(s.tiltY);
               float cosX = Mth.cos(s.tiltX);
               float sinX = Mth.sin(s.tiltX);

               for (int v = 0; v < vc; v++) {
                  int vNext = (v + 1) % vc;
                  // GUI 正向 CCW 下的边局部外法线 = (ey, -ex) 归一化
                  float ex = s.polyX[vNext] - s.polyX[v];
                  float ey = s.polyY[vNext] - s.polyY[v];
                  float eLen = Math.max(1.0E-4F, Mth.sqrt(ex * ex + ey * ey));
                  float ox = ey / eLen;
                  float oy = -ex / eLen;

                  // 将侧壁局部外法线按 curRotRad -> tiltY -> tiltX 旋转到观察空间（并转为 GL Y-up）
                  float rnx = ox * cosR - oy * sinR;
                  float rny = ox * sinR + oy * cosR;
                  float nx1 = rnx * cosY;
                  float nz1 = -rnx * sinY;
                  float ny2 = rny * cosX - nz1 * sinX;
                  float nz2 = rny * sinX + nz1 * cosX;
                  float snx = nx1;
                  float snyGl = -ny2;
                  float snz = nz2;
                  float sLen = Math.max(1.0E-4F, Mth.sqrt(snx * snx + snyGl * snyGl + snz * snz));
                  snx /= sLen;
                  snyGl /= sLen;
                  snz /= sLen;

                  // 外露迎光侧壁 (snz > 0) 亮度饱满，背向内壁 (snz <= 0) 保留柔和内反射轮廓
                  float sideFacing = Mth.clamp(snz * 1.45F + 0.36F, 0.14F, 1.0F);
                  float t0x = this.shardTopX[v];
                  float t0y = this.shardTopY[v];
                  float t1x = this.shardTopX[vNext];
                  float t1y = this.shardTopY[vNext];
                  float b0x = this.shardBotX[v];
                  float b0y = this.shardBotY[v];
                  float b1x = this.shardBotX[vNext];
                  float b1y = this.shardBotY[vNext];

                  bb.addVertex(t0x, t0y, sideKindCode).setColor(r, g, b, a).setUv(1.0F, sideFacing).setUv1(ovX, ovY).setUv2(rotEnc, focusEnc).setNormal(snx, snyGl, snz);
                  bb.addVertex(b0x, b0y, sideKindCode).setColor(r, g, b, a).setUv(0.0F, sideFacing).setUv1(ovX, ovY).setUv2(rotEnc, focusEnc).setNormal(snx, snyGl, snz);
                  bb.addVertex(b1x, b1y, sideKindCode).setColor(r, g, b, a).setUv(0.0F, sideFacing).setUv1(ovX, ovY).setUv2(rotEnc, focusEnc).setNormal(snx, snyGl, snz);

                  bb.addVertex(t0x, t0y, sideKindCode).setColor(r, g, b, a).setUv(1.0F, sideFacing).setUv1(ovX, ovY).setUv2(rotEnc, focusEnc).setNormal(snx, snyGl, snz);
                  bb.addVertex(b1x, b1y, sideKindCode).setColor(r, g, b, a).setUv(0.0F, sideFacing).setUv1(ovX, ovY).setUv2(rotEnc, focusEnc).setNormal(snx, snyGl, snz);
                  bb.addVertex(t1x, t1y, sideKindCode).setColor(r, g, b, a).setUv(1.0F, sideFacing).setUv1(ovX, ovY).setUv2(rotEnc, focusEnc).setNormal(snx, snyGl, snz);
                  triCount += 2;
               }
            }

            // 2. 再绘制真 3D 透视顶面（扇心三角剖分，与厚度侧壁严丝合缝零缝隙！）
            for (int v = 0; v < vc; v++) {
               int vNext = (v + 1) % vc;
               float p0x = this.shardTopX[v];
               float p0y = this.shardTopY[v];
               float p1x = this.shardTopX[vNext];
               float p1y = this.shardTopY[vNext];

               bb.addVertex(cxPx, cyPx, kindCode).setColor(r, g, b, a).setUv(inradPx, 0.0F).setUv1(ovX, ovY).setUv2(rotEnc, focusEnc).setNormal(s.nx, s.ny, s.nz);
               bb.addVertex(p0x, p0y, kindCode).setColor(r, g, b, a).setUv(0.0F, 1.0F).setUv1(ovX, ovY).setUv2(rotEnc, focusEnc).setNormal(s.nx, s.ny, s.nz);
               bb.addVertex(p1x, p1y, kindCode).setColor(r, g, b, a).setUv(0.0F, 1.0F).setUv1(ovX, ovY).setUv2(rotEnc, focusEnc).setNormal(s.nx, s.ny, s.nz);
               triCount++;
            }
         }
      }

      MeshData rendered = bb.build();
      if (rendered == null || triCount == 0) {
         if (rendered != null) {
            rendered.close();
         }
         return;
      }

      boolean uploaded = false;
      try (RenderFence ignoredFence = RenderFence.enterWithProjection(frontLayer ? "TerminusShardsFront" : "TerminusShardsBack")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            if (this.shardVbo == null) {
               this.shardVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.shardVbo.bind();
            this.shardVbo.upload(rendered);
            uploaded = true;

            pass.setupPremultAlphaBlendInternal();
            int blueTex = pass.blueNoiseTextureOrFallback();
            float cursorPxX = (float)((spec.mouseGuiX() + poseTx) * scaleX);
            float cursorPxY = (float)(fbH - (spec.mouseGuiY() + poseTy) * scaleY);
            float bpMix = pass.effectiveBlueprintMix(inter.blueprintMix());

            shardShader.setSampler("Sampler0", pass.screenCopyTexture());
            shardShader.setSampler("Sampler1", blueTex);
            shardShader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
            shardShader.safeGetUniform("BhCenterPx").set(pass.lastBhCxFb(), pass.lastBhCyFb(), (float)(field.clusterRadius() * scaleX), masterAlpha);
            shardShader.safeGetUniform("CursorPx").set(cursorPxX, cursorPxY, guiScale, inter.pinFlash());
            shardShader.safeGetUniform("ShardState").set(spec.timeSec(), bpMix, inter.blueprintScanEdge(), frontLayer ? 1.0F : 0.0F);
            float shardCausalVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
            TerminusResonanceField.INSTANCE.fillVoidZonePxUniform(
               pass.lastBhCxFb(),
               pass.lastBhCyFb(),
               (float)(field.clusterRadius() * scaleX),
               (float)(field.clusterRadius() * scaleY),
               shardCausalVis,
               this.voidZonePxScratch
            );
            shardShader.safeGetUniform("VoidZonePx").set(
               this.voidZonePxScratch[0],
               this.voidZonePxScratch[1],
               this.voidZonePxScratch[2],
               this.voidZonePxScratch[3]
            );

            // 末句诗文碎镜（「执此刃者 → 无需胜利」）精确中心像素与因果黑金蚀刻扫线参数
            TerminusShardField.Shard fv = field.finalVerseShard();
            if (fv != null && fv.active && fv.effectiveFront == frontLayer && fv.shardAlpha > 0.01F) {
               fv.projectLocalPoint3D(0.0F, 0.0F, 0.0F, this.shardProjTmp);
               float fvCx = (float)((fv.curX + this.shardProjTmp[0] + poseTx) * scaleX);
               float fvCy = (float)(fbH - (fv.curY + this.shardProjTmp[1] + poseTy) * scaleY);
               float fvHalfW = Math.max(16.0F, (float)(fv.boxW * 0.5F * fv.curScale * scaleX));
               TerminusPoemDirector pd = TerminusPoemDirector.INSTANCE;
               shardShader.safeGetUniform("PoemEtchGeom").set(fvCx, fvCy, fvHalfW, 1.0F);
               shardShader.safeGetUniform("PoemEtchMeta").set(
                  pd.etchSweepProgress(),
                  pd.isFinalVerseMutated() ? 1.0F : 0.0F,
                  pd.isEtchSweepActive() ? 1.0F : 0.0F,
                  pd.hushEnvelope()
               );
            } else {
               shardShader.safeGetUniform("PoemEtchGeom").set(0.0F, 0.0F, 48.0F, 0.0F);
               shardShader.safeGetUniform("PoemEtchMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
            }

            shardShader.apply();
            try {
               this.shardVbo.draw();
            } finally {
               shardShader.clear();
               VertexBuffer.unbind();
            }
         } catch (Throwable throwable) {
            pass.markDegraded();
            AnnihilationBladeEX.LOGGER.error("[Terminus UI] Kaleidoscope shard pass degraded safely until F3+T reload.", throwable);
         } finally {
            if (!uploaded) {
               rendered.close();
            }
            guard.restore();
            GlGuard.syncBlendCache();
         }
      }
   }

   void release() {
      VertexBuffer vbo = this.shardVbo;
      this.shardVbo = null;
      if (vbo != null) {
         if (RenderSystem.isOnRenderThread()) {
            vbo.close();
         } else {
            RenderSystem.recordRenderCall(vbo::close);
         }
      }
   }
}
