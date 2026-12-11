package QWQ.QingYi.annihilationblade.render_engine.target;

import QWQ.QingYi.annihilationblade.render.client.core.FxCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
/**
 * 光影阴影同步玩家附着层（Step 3.3 · 0 Mixin，通过 Forge {@code EntityRenderersEvent.AddLayers} 挂载）。
 * <p>
 * <ul>
 *   <li>主场景渲染与非光影环境下首行 {@code if (!FxCompat.shadowPass())} 立即 0 开销返回，绝不在正常画面中画出白模；</li>
 *   <li>仅当 Iris/Oculus 执行 Shadow Pass 且当前玩家持有无尽星空极星翼时，以单批 {@code RenderType.entityCutoutNoCull}
 *       重放 {@link ShadowProxy} 双缓冲前台轮廓四边形，让背后浑天仪与 6 翼在地面实时投射物理阴影！</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class ShadowProxyLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
   /** 原版纯白不透明方块贴图（Alpha 恒为 1.0，在 entityCutoutNoCull 阴影通道中 100% 实心遮光）。 */
   private static final ResourceLocation SOLID_WHITE_TEX = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/white_concrete.png");

   public ShadowProxyLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
      super(parent);
   }

   @Override
   public void render(
      PoseStack poseStack,
      MultiBufferSource bufferSource,
      int packedLight,
      AbstractClientPlayer player,
      float limbSwing,
      float limbSwingAmount,
      float partialTicks,
      float ageInTicks,
      float netHeadYaw,
      float headPitch
   ) {
      // 严禁在主场景可见通道绘制代理几何：仅 Iris/Oculus Shadow Pass 放行！
      if (!FxCompat.shadowPass() || !EngineConfigSnapshot.current().auraEnabled()) {
         return;
      }
      ShadowProxy.PlayerSlot slot = ShadowProxy.INSTANCE.findFrontSlot(player.getId());
      if (slot == null) {
         return;
      }
      int quadCount = slot.frontQuadCount();
      if (quadCount <= 0) {
         return;
      }

      float[] verts = slot.frontBuffer();
      PoseStack.Pose pose = poseStack.last();
      Matrix4f poseMat = pose.pose();
      Matrix3f normalMat = pose.normal();
      VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(SOLID_WHITE_TEX));

      for (int q = 0; q < quadCount; q++) {
         int o = q * 12;
         vc.vertex(poseMat, verts[o],     verts[o + 1],  verts[o + 2]).color(255, 255, 255, 255).uv(0.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packedLight).normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
         vc.vertex(poseMat, verts[o + 3], verts[o + 4],  verts[o + 5]).color(255, 255, 255, 255).uv(1.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packedLight).normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
         vc.vertex(poseMat, verts[o + 6], verts[o + 7],  verts[o + 8]).color(255, 255, 255, 255).uv(1.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packedLight).normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
         vc.vertex(poseMat, verts[o + 9], verts[o + 10], verts[o + 11]).color(255, 255, 255, 255).uv(0.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packedLight).normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
      }
   }
}
