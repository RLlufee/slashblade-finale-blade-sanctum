package qwq.qingyi.annihilationblade.client.nightfall_dragon;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import qwq.qingyi.annihilationblade.nightfall_dragon.entity.NightfallDragonScreenShakeEntity;

/**
 * 魔龙夜陨震屏实体的镜头震动来源。
 * <p>
 * 统一经 {@link qwq.qingyi.annihilationblade.render.client.core.FxCameraShake} 汇聚至
 * {@link qwq.qingyi.annihilationblade.render_engine.EngineCameraShake} 并受全局震屏倍率与角度上限约束。
 */
public final class NightfallDragonClientRuntimeEvents {
    private static final float MAX_DEGREES = 25.0F;

    private NightfallDragonClientRuntimeEvents() {
    }

    public static void contributeShake(float partialTick, float[] out) {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (player == null || minecraft.isPaused()) {
            return;
        }

        float age = player.tickCount + partialTick;
        float shakeAmplitude = 0.0F;
        for (NightfallDragonScreenShakeEntity shake : player.level().getEntitiesOfClass(
                NightfallDragonScreenShakeEntity.class,
                player.getBoundingBox().inflate(24.0D)
        )) {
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
