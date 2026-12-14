package QWQ.QingYi.annihilationblade.infinity_stellaris.render.blade;

import QWQ.QingYi.annihilationblade.render_engine.gl.SlashBladeRenderCompat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Face;
import mods.flammpfeil.slashblade.client.renderer.model.obj.GroupObject;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 无尽星空 SlashBlade ABI 兼容薄转发入口（实现已提炼至共享底座 {@link SlashBladeRenderCompat}）。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisSlashBladeCompat {
   private StellarisSlashBladeCompat() {
   }

   public static void resetBladeStaticState() {
      SlashBladeRenderCompat.resetBladeStaticState();
   }

   public static List<GroupObject> getModelGroups(@Nullable WavefrontObject model) {
      return SlashBladeRenderCompat.getModelGroups(model);
   }

   @Nullable
   public static GroupObject findGroup(@Nullable WavefrontObject model, @Nullable String groupName) {
      return SlashBladeRenderCompat.findGroup(model, groupName);
   }

   public static List<Face> getGroupFaces(@Nullable GroupObject group) {
      return SlashBladeRenderCompat.getGroupFaces(group);
   }

   public static boolean emitGroupTriangles(BufferBuilder builder, @Nullable WavefrontObject model, @Nullable String groupName) {
      return SlashBladeRenderCompat.emitGroupTriangles(builder, model, groupName);
   }
}
