package QWQ.QingYi.annihilationblade.nightfall_dragon.logic;

import QWQ.QingYi.annihilationblade.common.SlashBladeTargeting;
import QWQ.QingYi.annihilationblade.common.SpecialEffectSupport;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 二态觉醒 SA 逻辑入口（Step N0 已清退旧 ScaleGuardSwordEntity，待 Step N3 重写为龙铠须佐五爪爆发态）。
 */
public final class ScaleGuardLogic {
   public static int getSwordCount() {
      return ModConfig.COMMON.nightfallDragon.scaleGuardSwordCount.getValue();
   }

   private ScaleGuardLogic() {
   }

   public static void prepareCast(Player player) {
      if (player instanceof ServerPlayer serverPlayer && canUseAwakenedArt(serverPlayer)) {
         ServerLevel level = serverPlayer.serverLevel();
         Vec3 center = serverPlayer.position().add(0.0D, 1.1D, 0.0D);
         level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.5F, 0.55F);
         level.playSound(null, center.x, center.y, center.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.9F, 0.7F);
         level.sendParticles(ParticleTypes.DRAGON_BREATH, center.x, center.y, center.z, 24, 1.4D, 0.4D, 1.4D, 0.02D);
      }
   }

   public static void unleash(Player player) {
      if (!(player instanceof ServerPlayer serverPlayer) || !canUseAwakenedArt(serverPlayer)) {
         return;
      }

      ServerLevel level = serverPlayer.serverLevel();
      Vec3 center = serverPlayer.position().add(0.0D, 1.1D, 0.0D);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 1.8F, 0.55F);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.3F, 0.65F);

      List<LivingEntity> targets = SpecialEffectSupport.radialTargets(level, serverPlayer, center, 10.0D);
      for (LivingEntity target : targets) {
         if (SlashBladeTargeting.canAttack(serverPlayer, target)) {
            target.invulnerableTime = 0;
            target.hurt(level.damageSources().indirectMagic(serverPlayer, serverPlayer), NightfallDragonDefinitions.BASE_ATTACK_DAMAGE * 2.5F);
         }
      }
   }

   private static boolean canUseAwakenedArt(ServerPlayer player) {
      ItemStack stack = player.getMainHandItem();
      return NightfallDragonItemSupport.isNightfallDragon(stack) && NightfallDragonDefinitions.FORM_AWAKENED.equals(NightfallDragonDefinitions.getForm(stack));
   }
}
