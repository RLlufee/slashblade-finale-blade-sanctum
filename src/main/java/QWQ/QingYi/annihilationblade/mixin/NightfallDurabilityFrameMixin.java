package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallDurabilityFrameRenderer;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.SlashBladeTEISR;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState;
import mods.flammpfeil.slashblade.init.DefaultResources;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 魔龙夜陨 45° 菱形耐久外框三态重构 Mixin。
 * <p>
 * 仅在 {@code SlashBladeTEISR#renderIcon} 绘制拔刀剑原生 {@code durability.obj}（{@code base}/{@code color}/{@code color_r}）
 * 且物品为魔龙夜陨时，重定向至三态流动发光框着色器，保留原生 Z 轴位移耐久度变化与断刀红框语义。
 */
@Mixin(value = SlashBladeTEISR.class, remap = false)
public abstract class NightfallDurabilityFrameMixin {
   @Redirect(
      method = "renderIcon(Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IFZ)V",
      at = @At(
         value = "INVOKE",
         target = "Lmods/flammpfeil/slashblade/client/renderer/util/BladeRenderState;renderOverrided(Lnet/minecraft/world/item/ItemStack;Lmods/flammpfeil/slashblade/client/renderer/model/obj/WavefrontObject;Ljava/lang/String;Lnet/minecraft/resources/ResourceLocation;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
      ),
      remap = false
   )
   private void annihilationblade$rebuildNightfallDurabilityFrame(
      ItemStack stack,
      WavefrontObject model,
      String target,
      ResourceLocation texture,
      PoseStack poseStack,
      MultiBufferSource bufferSource,
      int packedLight
   ) {
      if (NightfallDragonItemSupport.isNightfallDragon(stack)
         && DefaultResources.resourceDurabilityTexture.equals(texture)
         && EngineConfigSnapshot.current().rendererEnabled()
         && NightfallShaders.durabilityFrameReady()) {
         NightfallDurabilityFrameRenderer.renderFramePart(stack, model, target, texture, poseStack, bufferSource, packedLight);
         return;
      }
      BladeRenderState.renderOverrided(stack, model, target, texture, poseStack, bufferSource, packedLight);
   }
}
