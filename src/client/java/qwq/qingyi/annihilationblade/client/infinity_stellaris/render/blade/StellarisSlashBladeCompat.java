package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.util.List;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Face;
import mods.flammpfeil.slashblade.client.renderer.model.obj.GroupObject;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.render_engine.gl.SlashBladeRenderCompat;

/**
 * 无尽星空 SlashBlade ABI 兼容薄转发入口（复用共享底座 {@link SlashBladeRenderCompat}）。
 */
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
