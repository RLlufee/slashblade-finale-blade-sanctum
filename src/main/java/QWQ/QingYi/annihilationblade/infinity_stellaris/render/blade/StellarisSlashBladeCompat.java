package QWQ.QingYi.annihilationblade.infinity_stellaris.render.blade;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Face;
import mods.flammpfeil.slashblade.client.renderer.model.obj.GroupObject;
import mods.flammpfeil.slashblade.client.renderer.model.obj.TextureCoordinate;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Vertex;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * SlashBlade: Resharped 跨版本二进制兼容桥接层（兼容旧版 1.6.x 与新版 1.9.65+ ABI）。
 * <p>
 * 我已经受够了依赖来自旧版导致各种奇奇怪怪的问题，此举解决新版 SlashBlade Resharped（1.9.65+）的三项不向后兼容二进制变更：
 * <ol>
 *   <li>{@code Face.resetMatrix / resetLightMap / resetCol / setMatrix / setLightMap / setCol} 静态方法已移除；</li>
 *   <li>{@code WavefrontObject.tessellateOnly} 签名由 {@code (VertexConsumer, String...)} 变更为 {@code (VertexConsumer, PoseStack, int, int, String...)}；</li>
 *   <li>{@code GroupObject.faces} 字段字节码描述符由 {@code Ljava/util/ArrayList;} 变更为 {@code Ljava/util/List;}，直接访问会导致跨版本 {@code NoSuchFieldError}。</li>
 * </ol>
 * 所有字段与可选旧版 {@link MethodHandle} 仅在类初始化时解析一次，热路径零额外反射开销。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisSlashBladeCompat {
   private static final float SLASHBLADE_UV_INSET = 5.0E-4F;

   @Nullable
   private static final Field MODEL_GROUPS_FIELD;
   @Nullable
   private static final Field GROUP_FACES_FIELD;

   @Nullable
   private static final MethodHandle LEGACY_RESET_MATRIX;
   @Nullable
   private static final MethodHandle LEGACY_RESET_LIGHTMAP;
   @Nullable
   private static final MethodHandle LEGACY_RESET_COL;

   static {
      Field groupsField = null;
      try {
         groupsField = WavefrontObject.class.getField("groupObjects");
      } catch (Throwable ignored) {
      }
      MODEL_GROUPS_FIELD = groupsField;

      Field facesField = null;
      try {
         facesField = GroupObject.class.getField("faces");
      } catch (Throwable ignored) {
      }
      GROUP_FACES_FIELD = facesField;

      MethodHandles.Lookup lookup = MethodHandles.publicLookup();
      MethodType voidNoArgs = MethodType.methodType(void.class);
      LEGACY_RESET_MATRIX = findOptionalStatic(lookup, Face.class, "resetMatrix", voidNoArgs);
      LEGACY_RESET_LIGHTMAP = findOptionalStatic(lookup, Face.class, "resetLightMap", voidNoArgs);
      LEGACY_RESET_COL = findOptionalStatic(lookup, Face.class, "resetCol", voidNoArgs);
   }

   private StellarisSlashBladeCompat() {
   }

   @Nullable
   private static MethodHandle findOptionalStatic(
      MethodHandles.Lookup lookup, Class<?> owner, String name, MethodType type
   ) {
      try {
         return lookup.findStatic(owner, name, type);
      } catch (Throwable ignored) {
         return null;
      }
   }

   /**
    * 跨版本安全复位 SlashBlade 渲染静态状态：
    * 新旧版本均存在的 {@code alphaOverride / uvOperator / BladeRenderState.col} 直接复位；
    * 仅旧版存在的 {@code Face.matrix / lightmap / col} 仅当对应方法存在时调用。
    */
   public static void resetBladeStaticState() {
      Face.resetAlphaOverride();
      Face.resetUvOperator();
      BladeRenderState.resetCol();
      invokeVoidSilent(LEGACY_RESET_MATRIX);
      invokeVoidSilent(LEGACY_RESET_LIGHTMAP);
      invokeVoidSilent(LEGACY_RESET_COL);
   }

   private static void invokeVoidSilent(@Nullable MethodHandle handle) {
      if (handle == null) {
         return;
      }
      try {
         handle.invokeExact();
      } catch (Throwable ignored) {
      }
   }

   /** 跨版本安全获取模型所有分组（兼容 {@code ArrayList} 与 {@code List} 字段类型）。 */
   @SuppressWarnings("unchecked")
   public static List<GroupObject> getModelGroups(@Nullable WavefrontObject model) {
      if (model == null || MODEL_GROUPS_FIELD == null) {
         return Collections.emptyList();
      }
      try {
         Object raw = MODEL_GROUPS_FIELD.get(model);
         return raw instanceof List<?> list ? (List<GroupObject>) list : Collections.emptyList();
      } catch (Throwable ignored) {
         return Collections.emptyList();
      }
   }

   /** 按名称（忽略大小写）查找 OBJ 模型中的指定分组。 */
   @Nullable
   public static GroupObject findGroup(@Nullable WavefrontObject model, @Nullable String groupName) {
      if (model == null || groupName == null || groupName.isEmpty()) {
         return null;
      }
      for (GroupObject go : getModelGroups(model)) {
         if (go != null && groupName.equalsIgnoreCase(go.name)) {
            return go;
         }
      }
      return null;
   }

   /** 跨版本安全获取分组面列表（规避 {@code GroupObject.faces} 从 {@code ArrayList} 改为 {@code List} 导致的 {@code NoSuchFieldError}）。 */
   @SuppressWarnings("unchecked")
   public static List<Face> getGroupFaces(@Nullable GroupObject group) {
      if (group == null || GROUP_FACES_FIELD == null) {
         return Collections.emptyList();
      }
      try {
         Object raw = GROUP_FACES_FIELD.get(group);
         return raw instanceof List<?> list ? (List<Face>) list : Collections.emptyList();
      } catch (Throwable ignored) {
         return Collections.emptyList();
      }
   }

   /**
    * 直接从 OBJ 几何数据将指定分组三角化并写入 {@link BufferBuilder}（{@code DefaultVertexFormat.NEW_ENTITY}），
    * 严格复现 SlashBlade 原生 {@code 5.0E-4F} UV 质心内缩与法线回退逻辑，彻底脱离 {@code Face} 全局静态态与 {@code tessellateOnly} 版本差异。
    */
   public static boolean emitGroupTriangles(BufferBuilder builder, @Nullable WavefrontObject model, @Nullable String groupName) {
      GroupObject targetGroup = findGroup(model, groupName);
      if (targetGroup == null) {
         return false;
      }
      List<Face> faces = getGroupFaces(targetGroup);
      if (faces.isEmpty()) {
         return false;
      }

      boolean emitted = false;
      for (Face face : faces) {
         if (face == null || face.vertices == null || face.vertices.length < 3) {
            continue;
         }
         Vertex[] verts = face.vertices;
         TextureCoordinate[] uvs = face.textureCoordinates;
         Vertex[] vNormals = face.vertexNormals;

         float avgU = 0.0F;
         float avgV = 0.0F;
         boolean hasUv = uvs != null && uvs.length > 0;
         if (hasUv) {
            int validUv = 0;
            for (TextureCoordinate tc : uvs) {
               if (tc != null) {
                  avgU += tc.u;
                  avgV += tc.v;
                  validUv++;
               }
            }
            if (validUv > 0) {
               avgU /= validUv;
               avgV /= validUv;
            } else {
               hasUv = false;
            }
         }

         float fnx;
         float fny;
         float fnz;
         if (face.faceNormal != null) {
            fnx = face.faceNormal.x;
            fny = face.faceNormal.y;
            fnz = face.faceNormal.z;
         } else {
            Vertex v0 = verts[0];
            Vertex v1 = verts[1];
            Vertex v2 = verts[2];
            float e1x = v1.x - v0.x;
            float e1y = v1.y - v0.y;
            float e1z = v1.z - v0.z;
            float e2x = v2.x - v0.x;
            float e2y = v2.y - v0.y;
            float e2z = v2.z - v0.z;
            fnx = e1y * e2z - e1z * e2y;
            fny = e1z * e2x - e1x * e2z;
            fnz = e1x * e2y - e1y * e2x;
         }
         float fnLen2 = fnx * fnx + fny * fny + fnz * fnz;
         if (fnLen2 > 1.0E-10F) {
            float inv = 1.0F / (float) Math.sqrt(fnLen2);
            fnx *= inv;
            fny *= inv;
            fnz *= inv;
         } else {
            fnx = 0.0F;
            fny = 1.0F;
            fnz = 0.0F;
         }

         int n = verts.length;
         for (int t = 1; t < n - 1; t++) {
            emitFaceVertex(builder, verts, uvs, vNormals, hasUv, avgU, avgV, fnx, fny, fnz, 0);
            emitFaceVertex(builder, verts, uvs, vNormals, hasUv, avgU, avgV, fnx, fny, fnz, t);
            emitFaceVertex(builder, verts, uvs, vNormals, hasUv, avgU, avgV, fnx, fny, fnz, t + 1);
            emitted = true;
         }
      }
      return emitted;
   }

   private static void emitFaceVertex(
      BufferBuilder builder,
      Vertex[] verts,
      @Nullable TextureCoordinate[] uvs,
      @Nullable Vertex[] vNormals,
      boolean hasUv,
      float avgU,
      float avgV,
      float fnx,
      float fny,
      float fnz,
      int vi
   ) {
      Vertex v = verts[vi];
      float u = 0.0F;
      float tv = 0.0F;
      if (hasUv && vi < uvs.length && uvs[vi] != null) {
         u = uvs[vi].u;
         tv = uvs[vi].v;
         u += (u > avgU) ? -SLASHBLADE_UV_INSET : SLASHBLADE_UV_INSET;
         tv += (tv > avgV) ? -SLASHBLADE_UV_INSET : SLASHBLADE_UV_INSET;
      }

      float nx = fnx;
      float ny = fny;
      float nz = fnz;
      if (vNormals != null && vi < vNormals.length && vNormals[vi] != null) {
         Vertex vn = vNormals[vi];
         float l2 = vn.x * vn.x + vn.y * vn.y + vn.z * vn.z;
         if (l2 > 1.0E-10F) {
            float inv = 1.0F / (float) Math.sqrt(l2);
            nx = vn.x * inv;
            ny = vn.y * inv;
            nz = vn.z * inv;
         }
      }

      builder.vertex(v.x, v.y, v.z)
         .color(255, 255, 255, 255)
         .uv(u, tv)
         .overlayCoords(OverlayTexture.NO_OVERLAY)
         .uv2(LightTexture.FULL_BRIGHT)
         .normal(nx, ny, nz)
         .endVertex();
   }
}
