package QWQ.QingYi.annihilationblade.annihilation_blade.dimension;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;

/**
 * 湮灭之刃 Step T5.5 专属四维超立方体独立维度常量注册表（纯双端公共定义，零客户端类引用）。
 * <p>
 * 对应数据包维度 {@code annihilationblade:tesseract_4d}：
 * <ul>
 *   <li>无杂怪、无原版太阳云雾、纯虚空扁平基底 + 中心黑曜/遮光玻璃星象观测锚台；</li>
 *   <li>客户端在进入该维度时由 {@code TesseractDimensionController} 与 {@code ab_tesseract_4d} 接管全空间 6-DOF
 *       精确 3D DDA 无限四维超立方体廊道与真实 MC 世界时间切片投影；</li>
 *   <li>原点 {@link #SPAWN_POS} 位于 16m 超立方体中庭开阔中心，前方 {@link #RETURN_RIFT_POS} 矗立归返主裂隙。</li>
 * </ul>
 */
public final class TesseractDimension {
   public static final ResourceLocation DIMENSION_ID = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "tesseract_4d");
   public static final ResourceLocation EFFECTS_ID = DIMENSION_ID;

   public static final ResourceKey<Level> LEVEL_KEY = ResourceKey.create(Registries.DIMENSION, DIMENSION_ID);
   public static final ResourceKey<DimensionType> TYPE_KEY = ResourceKey.create(Registries.DIMENSION_TYPE, DIMENSION_ID);

   /** 玩家进入四维空间的默认中庭降落点（对齐 16m 超立方体开阔腔室正中，绝不卡入结构梁）。 */
   public static final Vec3 SPAWN_POS = new Vec3(0.5, 65.0, 0.5);
   /** 中庭归返主空间裂隙的锚点坐标（距降落点正北 8.5 格，高耸发光便于一眼辨识）。 */
   public static final Vec3 RETURN_RIFT_POS = new Vec3(0.5, 65.5, -8.0);
   /** 核心观测台地板基准 Y 坐标。 */
   public static final int PLATFORM_Y = 64;

   private TesseractDimension() {
   }

   public static boolean isTesseract(@Nullable Level level) {
      return level != null && LEVEL_KEY.equals(level.dimension());
   }

   public static boolean isTesseract(@Nullable ResourceKey<Level> key) {
      return key != null && LEVEL_KEY.equals(key);
   }
}
