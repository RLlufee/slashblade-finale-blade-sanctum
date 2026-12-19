package QWQ.QingYi.annihilationblade.annihilation_blade.render.tesseract;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 四维超立方体独立维度（{@code annihilationblade:tesseract_4d}）客户端天空/雾色规则。
 * <p>
 * 彻底关闭原版方云、日出红晕与发白距离雾，将底层环境雾锚定为极夜冷靛渊蓝（{@code #03081C}），
 * 为全空间 6-DOF 精确 3D DDA 四维超立方体着色器让出纯净深空底幕。
 */
@OnlyIn(Dist.CLIENT)
public final class TesseractDimensionEffects extends DimensionSpecialEffects {
   private static final Vec3 ABYSS_FOG = new Vec3(0.012, 0.028, 0.082);

   public TesseractDimensionEffects() {
      super(Float.NaN, false, DimensionSpecialEffects.SkyType.NONE, false, false);
   }

   @Override
   public Vec3 getBrightnessDependentFogColor(Vec3 biomeFogColor, float brightness) {
      return ABYSS_FOG;
   }

   @Override
   public boolean isFoggyAt(int x, int y) {
      return false;
   }
}
