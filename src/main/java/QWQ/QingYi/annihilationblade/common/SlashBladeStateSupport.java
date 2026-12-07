package QWQ.QingYi.annihilationblade.common;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class SlashBladeStateSupport {
   private static final MethodHandle SET_SPECIAL_EFFECTS_HANDLE = resolveSetSpecialEffectsHandle();
   private static final MethodHandle GET_SPECIAL_EFFECTS_HANDLE = resolveGetSpecialEffectsHandle();
   private static boolean warnedFallback;

   private SlashBladeStateSupport() {
   }

   public static boolean isSlashBlade(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() instanceof ItemSlashBlade;
   }

   public static Optional<ISlashBladeState> state(ItemStack stack) {
      return !isSlashBlade(stack) ? Optional.empty() : stack.getCapability(ItemSlashBlade.BLADESTATE).resolve();
   }

   public static int killCount(ItemStack stack) {
      return state(stack).<Integer>map(ISlashBladeState::getKillCount).orElse(0);
   }

   public static int proudSoul(ItemStack stack) {
      return state(stack).<Integer>map(ISlashBladeState::getProudSoulCount).orElse(0);
   }

   public static int refine(ItemStack stack) {
      return state(stack).<Integer>map(ISlashBladeState::getRefine).orElse(0);
   }

   /**
    * 跨版本安全写入拔刀剑 {@link ISlashBladeState} 的 SE 列表。
    * <p>
    * SlashBlade: Resharped 在 1.9.65 及更早版本中将 {@code setSpecialEffects(ListTag)} 声明为 {@code void}，
    * 而 1.9.67 将返回类型改为 {@code Optional<List<ResourceLocation>>}。若直接接口调用，编译期固定的方法描述符
    * 会在另一版本上触发 {@link NoSuchMethodError}。此处通过 {@link MethodHandle} 按方法名与参数绑定并统一
    * 适配为 {@code void} 返回签名，自动忽略可选返回值，从而同时兼容 1.1.18 / 1.9.65 / 1.9.67 等版本。
    */
   public static void setSpecialEffects(@Nullable ISlashBladeState state, @Nullable ListTag specialEffects) {
      if (state == null) {
         return;
      }
      // 1.9.65 实现未对 null 参数判空，统一归一化为空 ListTag
      ListTag safeEffects = specialEffects == null ? new ListTag() : specialEffects;
      if (SET_SPECIAL_EFFECTS_HANDLE != null) {
         try {
            SET_SPECIAL_EFFECTS_HANDLE.invokeExact(state, safeEffects);
            return;
         } catch (Throwable throwable) {
            warnOnce("Failed to invoke ISlashBladeState.setSpecialEffects(ListTag) via MethodHandle, falling back to add/remove.", throwable);
         }
      }
      applySpecialEffectsFallback(state, safeEffects);
   }

   @Nullable
   private static MethodHandle resolveSetSpecialEffectsHandle() {
      try {
         Method method = ISlashBladeState.class.getMethod("setSpecialEffects", ListTag.class);
         // 无论运行时返回 void 还是 Optional，均统一适配为 (ISlashBladeState, ListTag) -> void
         return MethodHandles.publicLookup()
            .unreflect(method)
            .asType(MethodType.methodType(void.class, ISlashBladeState.class, ListTag.class));
      } catch (ReflectiveOperationException exception) {
         warnOnce("Unable to resolve ISlashBladeState.setSpecialEffects(ListTag), using fallback.", exception);
         return null;
      }
   }

   @Nullable
   private static MethodHandle resolveGetSpecialEffectsHandle() {
      try {
         Method method = ISlashBladeState.class.getMethod("getSpecialEffects");
         // 兼容旧版返回 List 与新版返回 Collection，统一以 Object 接收后再做类型判断
         return MethodHandles.publicLookup()
            .unreflect(method)
            .asType(MethodType.methodType(Object.class, ISlashBladeState.class));
      } catch (ReflectiveOperationException ignored) {
         return null;
      }
   }

   private static void applySpecialEffectsFallback(ISlashBladeState state, ListTag specialEffects) {
      if (GET_SPECIAL_EFFECTS_HANDLE != null) {
         try {
            Object raw = GET_SPECIAL_EFFECTS_HANDLE.invokeExact(state);
            if (raw instanceof Collection<?> existing && !existing.isEmpty()) {
               List<ResourceLocation> toRemove = new ArrayList<>();
               for (Object entry : existing) {
                  if (entry instanceof ResourceLocation id) {
                     toRemove.add(id);
                  }
               }
               for (ResourceLocation id : toRemove) {
                  state.removeSpecialEffect(id);
               }
            }
         } catch (Throwable throwable) {
            warnOnce("Failed to clear existing SpecialEffects in fallback path.", throwable);
         }
      }
      for (int i = 0; i < specialEffects.size(); i++) {
         ResourceLocation id = ResourceLocation.tryParse(specialEffects.getString(i));
         if (id != null) {
            state.addSpecialEffect(id);
         }
      }
   }

   private static void warnOnce(String message, Throwable throwable) {
      if (!warnedFallback) {
         warnedFallback = true;
         Annihilationblade.LOGGER.warn("[AnnihilationBlade] {}", message, throwable);
      }
   }
}
