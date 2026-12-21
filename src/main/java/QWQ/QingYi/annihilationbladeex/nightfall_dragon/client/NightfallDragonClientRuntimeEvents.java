package QWQ.QingYi.annihilationbladeex.nightfall_dragon.client;

import QWQ.QingYi.annihilationbladeex.nightfall_dragon.entity.NightfallDragonScreenShakeEntity;
import QWQ.QingYi.annihilationbladeex.render.client.core.FxCameraShake;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 魔龙夜陨震屏实体的镜头震动来源。
 * <p>
 * 改由 {@link FxCameraShake} 统一汇聚并乘以全局「镜头震动强度」倍率与「镜头震动上限」，
 * 在 {@code AnnihilationBladeEXClient} 初始化时注册。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallDragonClientRuntimeEvents {
   private static final float MAX_DEGREES = 25.0F;

   private NightfallDragonClientRuntimeEvents() {
   }

   public static void contributeShake(float partialTick, float[] out) {
      Minecraft minecraft = Minecraft.getInstance();
      Player player = minecraft.player;
      if (player == null) {
         return;
      }

      float age = player.tickCount + partialTick;
      float shakeAmplitude = 0.0F;
      for (NightfallDragonScreenShakeEntity shake : player.level().getEntitiesOfClass(NightfallDragonScreenShakeEntity.class, player.getBoundingBox().inflate(24.0D))) {
         if (shake.distanceTo(player) < shake.getRadius()) {
            shakeAmplitude += shake.getShakeAmount(player, partialTick);
         }
      }

      if (shakeAmplitude <= 0.0F) {
         return;
      }

      shakeAmplitude = Math.min(shakeAmplitude, 1.0F);
      out[0] += (float) (shakeAmplitude * Math.cos(age * 5.0F + 1.0F) * MAX_DEGREES);
      out[1] += (float) (shakeAmplitude * Math.cos(age * 3.0F + 2.0F) * MAX_DEGREES);
      out[2] += (float) (shakeAmplitude * Math.cos(age * 4.0F) * MAX_DEGREES);
   }
}
