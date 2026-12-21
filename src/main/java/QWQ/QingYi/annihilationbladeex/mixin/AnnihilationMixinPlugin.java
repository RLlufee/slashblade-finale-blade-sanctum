package QWQ.QingYi.annihilationbladeex.mixin;

import java.util.List;
import java.util.Set;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * 模组 Mixin 条件加载插件（严禁提前引用任何 Minecraft 类）。
 * <p>
 * 当检测到 Sodium 0.6+/0.8+ / Embeddium / Rubidium / Xenon / OptiFine 等覆写原版
 * {@code LevelRenderer#renderSectionLayer} 的第三方区块渲染器时，在字节码转换阶段直接跳过
 * {@code TerminusWorldSliceMixin}，避免与 {@code @Overwrite} 冲突，自动无缝走 Track B（高精度 R32F 深度 3D 重建切片）。
 */
public final class AnnihilationMixinPlugin implements IMixinConfigPlugin {
   private static final Logger LOGGER = LogManager.getLogger("AnnihilationBladeEX-Mixin");
   private static final String WORLD_SLICE_MIXIN_SUFFIX = ".TerminusWorldSliceMixin";

   private static final String[] THIRD_PARTY_CHUNK_MOD_IDS = {
      "embeddium", "rubidium", "sodium", "xenon", "magnesium", "chlorine", "nvidium", "vulkanmod", "optifine"
   };

   private static final String[] THIRD_PARTY_CHUNK_CLASS_RESOURCES = {
      "net/caffeinemc/mods/sodium/client/SodiumClientMod.class",
      "net/caffeinemc/mods/sodium/mixin/core/render/world/WorldRendererMixin.class",
      "me/jellysquid/mods/sodium/mixin/core/render/world/WorldRendererMixin.class",
      "org/embeddedt/embeddium/impl/Embeddium.class",
      "net/optifine/Config.class"
   };

   private boolean thirdPartyChunkRendererDetected;

   @Override
   public void onLoad(String mixinPackage) {
      this.thirdPartyChunkRendererDetected = detectThirdPartyChunkRenderer();
   }

   @Override
   public String getRefMapperConfig() {
      return null;
   }

   @Override
   public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
      if (mixinClassName != null && mixinClassName.endsWith(WORLD_SLICE_MIXIN_SUFFIX)) {
         if (this.thirdPartyChunkRendererDetected) {
            LOGGER.info("[Terminus B2] Detected third-party chunk renderer (Sodium/Embeddium/OptiFine); skipping TerminusWorldSliceMixin and using Track B.");
            return false;
         }
      }
      return true;
   }

   @Override
   public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
   }

   @Override
   public List<String> getMixins() {
      return null;
   }

   @Override
   public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }

   @Override
   public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }

   private static boolean detectThirdPartyChunkRenderer() {
      try {
         LoadingModList modList = FMLLoader.getLoadingModList();
         if (modList != null) {
            for (String modId : THIRD_PARTY_CHUNK_MOD_IDS) {
               if (modList.getModFileById(modId) != null) {
                  return true;
               }
            }
         }
      } catch (Throwable ignored) {
      }

      ClassLoader loader = AnnihilationMixinPlugin.class.getClassLoader();
      if (loader != null) {
         for (String res : THIRD_PARTY_CHUNK_CLASS_RESOURCES) {
            try {
               if (loader.getResource(res) != null) {
                  return true;
               }
            } catch (Throwable ignored) {
            }
         }
      }
      return false;
   }
}
