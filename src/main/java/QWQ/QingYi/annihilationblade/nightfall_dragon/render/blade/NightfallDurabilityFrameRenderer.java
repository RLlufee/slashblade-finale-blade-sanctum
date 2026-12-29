package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.gl.SlashBladeRenderCompat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Locale;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/**
 * 魔龙夜陨 45° 菱形耐久外框三态重构渲染器。
 * <p>
 * 由 {@code NightfallDurabilityFrameMixin} 在 {@code SlashBladeTEISR#renderIcon} 绘制 {@code durability.obj} 时调用，
 * 将拔刀剑原生耐久框替换为黑曜锻铁底框与三态流动能量内框，同时保留 Z 轴位移耐久缩进与破损变红机制。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallDurabilityFrameRenderer extends RenderStateShard {
   private static final RenderStateShard.ShaderStateShard FRAME_SHADER =
      new RenderStateShard.ShaderStateShard(() -> NightfallShaders.durabilityFrame);

   private static final Matrix4f ACTIVE_INV_POSE = new Matrix4f();
   private static float activeFormProgress;
   private static float activePartKind;
   private static float activeDamageRatio;
   private static RenderType frameRenderType;

   private NightfallDurabilityFrameRenderer(String name, Runnable setup, Runnable clear) {
      super(name, setup, clear);
   }

   public static void renderFramePart(
      ItemStack stack,
      WavefrontObject durabilityModel,
      String target,
      ResourceLocation durabilityTexture,
      PoseStack poseStack,
      MultiBufferSource bufferSource,
      int packedLight
   ) {
      if (stack == null || durabilityModel == null || target == null || !NightfallShaders.durabilityFrameReady()) {
         BladeRenderState.renderOverrided(stack, durabilityModel, target, durabilityTexture, poseStack, bufferSource, packedLight);
         return;
      }

      String lower = target.toLowerCase(Locale.ROOT);
      float partKind;
      if ("base".equals(lower)) {
         partKind = 0.0F;
      } else if ("color_r".equals(lower)) {
         partKind = 2.0F;
      } else {
         partKind = 1.0F;
      }

      NightfallBladeStateTracker.RenderState guiState = NightfallBladeStateTracker.INSTANCE.sampleGuiStatic(stack);
      float dmg = stack.getMaxDamage() > 0
         ? Math.max(0.0F, Math.min(1.0F, (float)stack.getDamageValue() / (float)stack.getMaxDamage()))
         : 0.0F;

      MultiBufferSource.BufferSource flushable = (bufferSource instanceof MultiBufferSource.BufferSource bs) ? bs : null;
      RenderType rt = getRenderType();
      if (flushable != null) {
         flushable.endBatch(rt);
      }

      activeFormProgress = guiState.formProgress;
      activePartKind = partKind;
      activeDamageRatio = dmg;
      // Face.addFaceForRender 会在 CPU 端把 poseStack 烘焙进 Position，上传逆矩阵以在着色器还原 durability.obj 原始坐标
      Matrix4f currentPose = poseStack.last().pose();
      if (Math.abs(currentPose.determinant()) > 1.0E-12F) {
         ACTIVE_INV_POSE.set(currentPose).invert();
      } else {
         ACTIVE_INV_POSE.identity();
      }

      // 重置拔刀剑在 base 绘制前写入的静态颜色，避免污染本层或后续物品
      BladeRenderState.resetCol();
      try {
         BladeRenderState.renderOverrided(
            stack,
            durabilityModel,
            target,
            durabilityTexture,
            poseStack,
            bufferSource,
            packedLight,
            loc -> rt,
            false
         );
         if (flushable != null) {
            flushable.endBatch(rt);
         }
      } finally {
         SlashBladeRenderCompat.resetBladeStaticState();
      }
   }

   public static void clearCache() {
      frameRenderType = null;
   }

   private static RenderType getRenderType() {
      if (frameRenderType != null) {
         return frameRenderType;
      }
      RenderStateShard.TexturingStateShard uniformBridge = new RenderStateShard.TexturingStateShard(
         "nightfall_durability_frame_uniforms",
         () -> {
            ShaderInstance shader = NightfallShaders.durabilityFrame;
            if (shader != null) {
               shader.safeGetUniform("StTime").set(EngineClock.renderTimeSeconds());
               shader.safeGetUniform("FrameParams").set(activeFormProgress, activePartKind, activeDamageRatio, 1.0F);
               shader.safeGetUniform("FrameInvPose").set(ACTIVE_INV_POSE);
            }
         },
         () -> {
         }
      );

      RenderType.CompositeState state = RenderType.CompositeState.builder()
         .setShaderState(FRAME_SHADER)
         .setTexturingState(uniformBridge)
         .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
         .setCullState(NO_CULL)
         .setWriteMaskState(COLOR_DEPTH_WRITE)
         .setOutputState(MAIN_TARGET)
         .createCompositeState(false);

      frameRenderType = RenderType.create(
         "nightfall_durability_frame",
         DefaultVertexFormat.NEW_ENTITY,
         VertexFormat.Mode.TRIANGLES,
         256,
         false,
         false,
         state
      );
      return frameRenderType;
   }
}
