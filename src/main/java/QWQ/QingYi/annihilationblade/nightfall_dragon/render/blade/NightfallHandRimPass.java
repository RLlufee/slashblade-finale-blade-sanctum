package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 魔龙夜陨 3D 全视角实时 2-Pass 屏幕空间轮廓 SDF 液态流焰后处理通道。
 * <p>
 * 同时服务两套 3D 渲染管线：
 * <ul>
 *   <li><b>第一人称手持（含原版与 Iris 延迟手部）</b>：读取 {@code handEmit.a} 实时 3D 剪影掩码，
 *       经半分辨率 {@code sdfHoriz -> sdfRim} 生成解析域扭曲液态流焰与廓内三态灼光，再 4 点平滑升采样回写 {@code handEmit.rgb} 汇流 4 级 Bloom；</li>
 *   <li><b>3D 世界全场景（第三人称手持/背刀/刀挂台/掉落物）</b>：读取由 {@link NightfallBladeRenderQueue} 写入的深度遮挡半分辨率
 *       {@code worldSilMask}（{@code R=形态, G=视距缩放, A=剪影}），同样执行 2-Pass SDF 并升采样叠加回 Stage 2a {@code hdrGeo.rgb} 汇流 6 级 Bloom。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallHandRimPass {
   public static final NightfallHandRimPass INSTANCE = new NightfallHandRimPass();

   private final FxTarget sdfHoriz = new FxTarget(FxTarget.Format.RGBA16F);
   private final FxTarget sdfRim = new FxTarget(FxTarget.Format.RGBA16F);
   private final FxTarget worldSilMask = new FxTarget(FxTarget.Format.RGBA16F);

   private NightfallHandRimPass() {
   }

   /** 为第一人称 {@code handEmit} 执行实时 2-Pass 轮廓 SDF 液态流焰与内沿灼光。 */
   public void apply(FxTarget handEmit, int noise3dTex, int width, int height) {
      ShaderInstance shader = NightfallShaders.handRimSdf;
      if (shader == null || handEmit == null || handEmit.texture() <= 0 || width < 4 || height < 4) {
         return;
      }

      int hw = Math.max(2, width / 2);
      int hh = Math.max(2, height / 2);
      float scale = Math.max(0.5F, hh / 540.0F);
      float outReachHalfPx = Math.min(44.0F, Math.max(12.0F, 26.0F * scale));
      float inReachHalfPx = Math.min(14.0F, Math.max(4.0F, 8.0F * scale));

      float form = NightfallBladeRenderQueue.lastFirstPersonForm();
      float momentum = NightfallBladeRenderQueue.lastFirstPersonMomentum();
      float pulse = NightfallBladeRenderQueue.lastFirstPersonPulse();
      float now = EngineClock.renderTimeSeconds();

      this.sdfHoriz.ensure(hw, hh);
      this.sdfRim.ensure(hw, hh);

      // Pass 0: handEmit.a -> sdfHoriz
      this.sdfHoriz.bindWrite();
      RenderSystem.disableBlend();
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.setShaderTexture(0, handEmit.texture());
      shader.safeGetUniform("StTime").set(now);
      shader.safeGetUniform("TexelSize").set(1.0F / hw, 1.0F / hh);
      shader.safeGetUniform("PassCfg").set(0.0F, form, momentum, 0.0F);
      shader.safeGetUniform("RimParams").set(outReachHalfPx, inReachHalfPx, 1.0F, pulse);
      EnginePipeline.INSTANCE.drawFullscreen(shader, null, null, hw, hh);

      // Pass 1: sdfHoriz -> sdfRim
      this.sdfRim.bindWrite();
      RenderSystem.disableBlend();
      RenderSystem.setShaderTexture(0, this.sdfHoriz.texture());
      shader.safeGetUniform("PassCfg").set(1.0F, form, momentum, 0.0F);
      EnginePipeline.INSTANCE.drawFullscreen(shader, null, null, hw, hh);

      // Pass 2: sdfRim -> handEmit.rgb（关闭 Alpha 写掩码保持剪影干净）
      handEmit.bindWrite();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      RenderSystem.colorMask(true, true, true, false);
      try {
         RenderSystem.setShaderTexture(0, this.sdfRim.texture());
         shader.safeGetUniform("PassCfg").set(2.0F, form, momentum, 0.0F);
         EnginePipeline.INSTANCE.drawFullscreen(shader, null, null, width, height);
      } finally {
         RenderSystem.colorMask(true, true, true, true);
      }
   }

   /** 获取并清空供 3D 世界刀体写入剪影掩码的半分辨率目标（调用前确保当前处于 Stage 2a）。 */
   public FxTarget prepareWorldMaskTarget(int fullWidth, int fullHeight) {
      int hw = Math.max(2, fullWidth / 2);
      int hh = Math.max(2, fullHeight / 2);
      this.worldSilMask.ensure(hw, hh);
      this.worldSilMask.clear();
      return this.worldSilMask;
   }

   /** 对 {@code worldSilMask} 执行 2-Pass SDF 液态流焰，并加法回写至原绑定的 Stage 2a {@code hdrGeo} 帧缓冲。 */
   public void applyWorldRim(int targetHdrGeoFbo, int fullWidth, int fullHeight, float distReachScale, float defaultForm, float momentum, float pulse) {
      ShaderInstance shader = NightfallShaders.handRimSdf;
      if (shader == null || !this.worldSilMask.ready() || targetHdrGeoFbo <= 0 || fullWidth < 4 || fullHeight < 4) {
         return;
      }

      int hw = this.worldSilMask.width();
      int hh = this.worldSilMask.height();
      float resScale = Math.max(0.5F, hh / 540.0F);
      float clampedDist = Math.max(0.0F, Math.min(1.0F, distReachScale));
      if (clampedDist <= 0.03F) {
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, targetHdrGeoFbo);
         GL11.glViewport(0, 0, fullWidth, fullHeight);
         return;
      }
      // 3D 世界汇流 6 级全局 Bloom：紧缩外焰尺度与增益，并按视距平滑衰减防止远距白雾化
      float outReachHalfPx = Math.min(26.0F, Math.max(4.0F, 16.0F * resScale * clampedDist));
      float inReachHalfPx = Math.min(7.5F, Math.max(2.0F, 4.8F * resScale * clampedDist));
      float worldEnergy = 0.56F * (0.35F + 0.65F * clampedDist);
      float now = EngineClock.renderTimeSeconds();

      this.sdfHoriz.ensure(hw, hh);
      this.sdfRim.ensure(hw, hh);

      // Pass 0: worldSilMask -> sdfHoriz（worldMaskMode = 1.0）
      this.sdfHoriz.bindWrite();
      RenderSystem.disableBlend();
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.setShaderTexture(0, this.worldSilMask.texture());
      shader.safeGetUniform("StTime").set(now);
      shader.safeGetUniform("TexelSize").set(1.0F / hw, 1.0F / hh);
      shader.safeGetUniform("PassCfg").set(0.0F, defaultForm, momentum, 1.0F);
      shader.safeGetUniform("RimParams").set(outReachHalfPx, inReachHalfPx, worldEnergy, pulse);
      EnginePipeline.INSTANCE.drawFullscreen(shader, null, null, hw, hh);

      // Pass 1: sdfHoriz -> sdfRim
      this.sdfRim.bindWrite();
      RenderSystem.disableBlend();
      RenderSystem.setShaderTexture(0, this.sdfHoriz.texture());
      shader.safeGetUniform("PassCfg").set(1.0F, defaultForm, momentum, 1.0F);
      EnginePipeline.INSTANCE.drawFullscreen(shader, null, null, hw, hh);

      // Pass 2: 升采样加法叠加回 Stage 2a hdrGeo.rgb（锁定 Alpha 保护吞光吸收掩码）
      GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, targetHdrGeoFbo);
      GL11.glViewport(0, 0, fullWidth, fullHeight);
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
         GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
      );
      RenderSystem.colorMask(true, true, true, false);
      try {
         RenderSystem.setShaderTexture(0, this.sdfRim.texture());
         shader.safeGetUniform("PassCfg").set(2.0F, defaultForm, momentum, 1.0F);
         EnginePipeline.INSTANCE.drawFullscreen(shader, null, null, fullWidth, fullHeight);
      } finally {
         RenderSystem.colorMask(true, true, true, true);
      }
   }

   public void destroyGpu() {
      this.sdfHoriz.destroy();
      this.sdfRim.destroy();
      this.worldSilMask.destroy();
   }
}
