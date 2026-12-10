package QWQ.QingYi.annihilationblade.registry;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModSounds {
   public static final DeferredRegister<SoundEvent> SOUND_EVENTS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, Annihilationblade.MODID);

   public static final RegistryObject<SoundEvent> LOLI_SUCCESS = registerSound("loli_success");

   // Step 9.8：无尽星空星穹引擎全量外部 .ogg 听觉资产
   public static final RegistryObject<SoundEvent> STELLARIS_VACUUM_INHALE = registerSound("stellaris_vacuum_inhale");
   public static final RegistryObject<SoundEvent> STELLARIS_GRAVITIC_BOOM = registerSound("stellaris_gravitic_boom");
   public static final RegistryObject<SoundEvent> STELLARIS_AFTERMATH_DRONE = registerSound("stellaris_aftermath_drone");
   public static final RegistryObject<SoundEvent> STELLARIS_HORIZON_SEAL = registerSound("stellaris_horizon_seal");
   public static final RegistryObject<SoundEvent> STELLARIS_CUTSCENE_SCORE = registerSound("stellaris_cutscene_score");
   public static final RegistryObject<SoundEvent> STELLARIS_CUTSCENE_WARP = registerSound("stellaris_cutscene_warp");
   public static final RegistryObject<SoundEvent> STELLARIS_CUTSCENE_BREACH = registerSound("stellaris_cutscene_breach");
   public static final RegistryObject<SoundEvent> STELLARIS_BLACKHOLE_ENTER = registerSound("stellaris_blackhole_enter");
   public static final RegistryObject<SoundEvent> STELLARIS_BLACKHOLE_INTERIOR_DRONE = registerSound("stellaris_blackhole_interior_drone");

   private static RegistryObject<SoundEvent> registerSound(String name) {
      return SOUND_EVENTS.register(
         name, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, name))
      );
   }

   public static void register(IEventBus eventBus) {
      SOUND_EVENTS.register(eventBus);
   }
}
