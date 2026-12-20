package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 交互式黑洞碎镜 Tooltip · 3D OBJ 四组刀体/刀鞘网格解析、量化焊接特征边提取与退化 Quad 顶点打包助手（包级私有）。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusBladeObjMeshLoader {
   private static final float CREASE_COS_SOLID = (float)Math.cos(Math.toRadians(30.0));
   private static final float MAJOR_COS_SOLID = (float)Math.cos(Math.toRadians(55.0));
   private static final float CREASE_COS_LUM = (float)Math.cos(Math.toRadians(58.0));
   private static final float MAJOR_COS_LUM = (float)Math.cos(Math.toRadians(78.0));

   private TerminusBladeObjMeshLoader() {
   }

   static void appendPartVertices(
      BufferBuilder consumer,
      TerminusTooltipBladeRenderer.MeshPart part,
      int partKind,
      int red,
      int green,
      int blue
   ) {
      float[] vertices = part.vertices();
      for (int offset = 0; offset + 7 < vertices.length; offset += 8) {
         consumer.vertex(vertices[offset], vertices[offset + 1], vertices[offset + 2])
            .color(red, green, blue, 255)
            .uv(vertices[offset + 3], 1.0F - vertices[offset + 4])
            .overlayCoords(partKind, 0)
            .uv2(LightTexture.FULL_BRIGHT)
            .normal(vertices[offset + 5], vertices[offset + 6], vertices[offset + 7])
            .endVertex();
      }
   }

   /** 将提取出的锐角特征边扩展为屏幕空间自适应扩宽退化 Quad（每边 2 三角形 / 6 顶点）。 */
   static int appendFeatureEdges(
      BufferBuilder consumer,
      TerminusTooltipBladeRenderer.FeatureEdge[] edges,
      int partKind,
      float widthFactor,
      int red,
      int green,
      int blue,
      int alpha
   ) {
      int count = 0;
      for (int i = 0; i < edges.length; i++) {
         TerminusTooltipBladeRenderer.FeatureEdge e = edges[i];
         float dx = e.bx() - e.ax();
         float dy = e.by() - e.ay();
         float dz = e.bz() - e.az();
         float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
         if (len < 1.0E-3F) {
            continue;
         }
         float tx = dx / len;
         float ty = dy / len;
         float tz = dz / len;
         int major = e.major() ? 1 : 0;

         emitWireVert(consumer, e.ax(), e.ay(), e.az(), red, green, blue, alpha, widthFactor, -1.0F, partKind, major, tx, ty, tz);
         emitWireVert(consumer, e.ax(), e.ay(), e.az(), red, green, blue, alpha, widthFactor,  1.0F, partKind, major, tx, ty, tz);
         emitWireVert(consumer, e.bx(), e.by(), e.bz(), red, green, blue, alpha, widthFactor,  1.0F, partKind, major, tx, ty, tz);
         emitWireVert(consumer, e.ax(), e.ay(), e.az(), red, green, blue, alpha, widthFactor, -1.0F, partKind, major, tx, ty, tz);
         emitWireVert(consumer, e.bx(), e.by(), e.bz(), red, green, blue, alpha, widthFactor,  1.0F, partKind, major, tx, ty, tz);
         emitWireVert(consumer, e.bx(), e.by(), e.bz(), red, green, blue, alpha, widthFactor, -1.0F, partKind, major, tx, ty, tz);
         count++;
      }
      return count;
   }

   private static void emitWireVert(
      BufferBuilder consumer,
      float x, float y, float z,
      int r, int g, int b, int a,
      float widthFactor, float sideSign,
      int partKind, int major,
      float tx, float ty, float tz
   ) {
      consumer.vertex(x, y, z)
         .color(r, g, b, a)
         .uv(widthFactor, sideSign)
         .overlayCoords(partKind, major)
         .uv2(LightTexture.FULL_BRIGHT)
         .normal(tx, ty, tz)
         .endVertex();
   }

   static TerminusTooltipBladeRenderer.Mesh parse(BufferedReader reader) throws IOException {
      List<float[]> positions = new ArrayList<>(3000);
      List<float[]> texCoords = new ArrayList<>(3000);
      List<float[]> normals = new ArrayList<>(700);
      PartBuilder blade = new PartBuilder();
      PartBuilder bladeLuminous = new PartBuilder();
      PartBuilder handle = new PartBuilder();
      PartBuilder sheath = new PartBuilder();
      PartBuilder activePart = null;

      String line;
      while ((line = reader.readLine()) != null) {
         String trimmed = line.trim();
         if (trimmed.isEmpty() || trimmed.charAt(0) == '#') {
            continue;
         }
         String[] fields = trimmed.split("\\s+");
         switch (fields[0]) {
            case "v" -> {
               if (fields.length >= 4) {
                  positions.add(new float[]{Float.parseFloat(fields[1]), Float.parseFloat(fields[2]), Float.parseFloat(fields[3])});
               }
            }
            case "vt" -> {
               if (fields.length >= 3) {
                  texCoords.add(new float[]{Float.parseFloat(fields[1]), Float.parseFloat(fields[2])});
               }
            }
            case "vn" -> {
               if (fields.length >= 4) {
                  normals.add(new float[]{Float.parseFloat(fields[1]), Float.parseFloat(fields[2]), Float.parseFloat(fields[3])});
               }
            }
            case "g" -> activePart = fields.length > 1 ? switch (fields[1]) {
               case "blade" -> blade;
               case "blade_luminous" -> bladeLuminous;
               case "handle" -> handle;
               case "sheath" -> sheath;
               default -> null;
            } : null;
            case "f" -> {
               if (activePart != null && fields.length >= 4) {
                  ObjIndex first = parseIndex(fields[1], positions.size(), texCoords.size(), normals.size());
                  ObjIndex previous = parseIndex(fields[2], positions.size(), texCoords.size(), normals.size());
                  for (int i = 3; i < fields.length; i++) {
                     ObjIndex current = parseIndex(fields[i], positions.size(), texCoords.size(), normals.size());
                     appendVertex(activePart, first, positions, texCoords, normals);
                     appendVertex(activePart, previous, positions, texCoords, normals);
                     appendVertex(activePart, current, positions, texCoords, normals);
                     previous = current;
                  }
               }
            }
            default -> {
            }
         }
      }
      TerminusTooltipBladeRenderer.MeshPart bladePart = blade.toPart();
      TerminusTooltipBladeRenderer.MeshPart lumPart = bladeLuminous.toPart();
      TerminusTooltipBladeRenderer.MeshPart handlePart = handle.toPart();
      TerminusTooltipBladeRenderer.MeshPart sheathPart = sheath.toPart();
      return new TerminusTooltipBladeRenderer.Mesh(
         bladePart,
         lumPart,
         handlePart,
         sheathPart,
         extractFeatureEdges(bladePart, CREASE_COS_SOLID, MAJOR_COS_SOLID, 0.05F),
         extractFeatureEdges(handlePart, CREASE_COS_SOLID, MAJOR_COS_SOLID, 0.05F),
         extractFeatureEdges(lumPart, CREASE_COS_LUM, MAJOR_COS_LUM, 5.2F),
         extractFeatureEdges(sheathPart, CREASE_COS_SOLID, MAJOR_COS_SOLID, 0.05F)
      );
   }

   static TerminusTooltipBladeRenderer.FeatureEdge[] extractFeatureEdges(
      TerminusTooltipBladeRenderer.MeshPart part,
      float creaseCosThreshold,
      float majorCosThreshold,
      float minEdgeLen
   ) {
      float[] verts = part.vertices();
      int triCount = verts.length / 24;
      if (triCount <= 0) {
         return new TerminusTooltipBladeRenderer.FeatureEdge[0];
      }
      float minLen2 = Math.max(1.0E-6F, minEdgeLen * minEdgeLen);
      Map<EdgeKey, EdgeAccum> map = new HashMap<>(triCount * 2);
      for (int t = 0; t < triCount; t++) {
         int o0 = t * 24;
         int o1 = o0 + 8;
         int o2 = o0 + 16;
         float x0 = verts[o0], y0 = verts[o0 + 1], z0 = verts[o0 + 2];
         float x1 = verts[o1], y1 = verts[o1 + 1], z1 = verts[o1 + 2];
         float x2 = verts[o2], y2 = verts[o2 + 1], z2 = verts[o2 + 2];

         float ux = x1 - x0, uy = y1 - y0, uz = z1 - z0;
         float vx = x2 - x0, vy = y2 - y0, vz = z2 - z0;
         float nx = uy * vz - uz * vy;
         float ny = uz * vx - ux * vz;
         float nz = ux * vy - uy * vx;
         float nLen = Mth.sqrt(nx * nx + ny * ny + nz * nz);
         if (nLen < 1.0E-6F) {
            continue;
         }
         nx /= nLen;
         ny /= nLen;
         nz /= nLen;

         accumEdge(map, x0, y0, z0, x1, y1, z1, nx, ny, nz);
         accumEdge(map, x1, y1, z1, x2, y2, z2, nx, ny, nz);
         accumEdge(map, x2, y2, z2, x0, y0, z0, nx, ny, nz);
      }

      List<TerminusTooltipBladeRenderer.FeatureEdge> result = new ArrayList<>(map.size() / 2);
      for (EdgeAccum acc : map.values()) {
         float dx = acc.bx - acc.ax;
         float dy = acc.by - acc.ay;
         float dz = acc.bz - acc.az;
         if (dx * dx + dy * dy + dz * dz < minLen2) {
            continue;
         }
         if (acc.faceCount == 1) {
            result.add(new TerminusTooltipBladeRenderer.FeatureEdge(acc.ax, acc.ay, acc.az, acc.bx, acc.by, acc.bz, true));
         } else if (acc.minNormalDot < creaseCosThreshold) {
            boolean major = acc.minNormalDot < majorCosThreshold;
            result.add(new TerminusTooltipBladeRenderer.FeatureEdge(acc.ax, acc.ay, acc.az, acc.bx, acc.by, acc.bz, major));
         }
      }
      return result.toArray(new TerminusTooltipBladeRenderer.FeatureEdge[0]);
   }

   private static void accumEdge(
      Map<EdgeKey, EdgeAccum> map,
      float ax, float ay, float az,
      float bx, float by, float bz,
      float nx, float ny, float nz
   ) {
      long ka = quantizeKey(ax, ay, az);
      long kb = quantizeKey(bx, by, bz);
      if (ka == kb) {
         return;
      }
      EdgeKey key = ka < kb ? new EdgeKey(ka, kb) : new EdgeKey(kb, ka);
      EdgeAccum acc = map.get(key);
      if (acc == null) {
         acc = new EdgeAccum(ax, ay, az, bx, by, bz, nx, ny, nz);
         map.put(key, acc);
      } else {
         float dot = acc.firstNx * nx + acc.firstNy * ny + acc.firstNz * nz;
         if (dot < acc.minNormalDot) {
            acc.minNormalDot = dot;
         }
         acc.faceCount++;
      }
   }

   private static long quantizeKey(float x, float y, float z) {
      long qx = Math.round(x * 100.0F) + 500000L;
      long qy = Math.round(y * 100.0F) + 500000L;
      long qz = Math.round(z * 100.0F) + 500000L;
      return (qx & 0x1FFFFFL) | ((qy & 0x1FFFFFL) << 21) | ((qz & 0x1FFFFFL) << 42);
   }

   private static ObjIndex parseIndex(String token, int positionCount, int uvCount, int normalCount) {
      String[] fields = token.split("/", -1);
      return new ObjIndex(
         resolveIndex(fields[0], positionCount),
         fields.length > 1 && !fields[1].isEmpty() ? resolveIndex(fields[1], uvCount) : -1,
         fields.length > 2 && !fields[2].isEmpty() ? resolveIndex(fields[2], normalCount) : -1
      );
   }

   private static int resolveIndex(String value, int count) {
      int index = Integer.parseInt(value);
      return index > 0 ? index - 1 : count + index;
   }

   private static void appendVertex(
      PartBuilder target,
      ObjIndex index,
      List<float[]> positions,
      List<float[]> texCoords,
      List<float[]> normals
   ) {
      if (index.position() < 0 || index.position() >= positions.size()) {
         return;
      }
      float[] position = positions.get(index.position());
      float[] uv = index.uv() >= 0 && index.uv() < texCoords.size() ? texCoords.get(index.uv()) : PartBuilder.ZERO_UV;
      float[] normal = index.normal() >= 0 && index.normal() < normals.size() ? normals.get(index.normal()) : PartBuilder.DEFAULT_NORMAL;
      target.add(position[0], position[1], position[2], uv[0], uv[1], normal[0], normal[1], normal[2]);
   }

   private record ObjIndex(int position, int uv, int normal) {
   }

   private record EdgeKey(long a, long b) {
   }

   private static final class EdgeAccum {
      final float ax, ay, az;
      final float bx, by, bz;
      final float firstNx, firstNy, firstNz;
      float minNormalDot = 1.0F;
      int faceCount = 1;

      EdgeAccum(float ax, float ay, float az, float bx, float by, float bz, float nx, float ny, float nz) {
         this.ax = ax; this.ay = ay; this.az = az;
         this.bx = bx; this.by = by; this.bz = bz;
         this.firstNx = nx; this.firstNy = ny; this.firstNz = nz;
      }
   }

   private static final class PartBuilder {
      private static final float[] ZERO_UV = new float[]{0.0F, 0.0F};
      private static final float[] DEFAULT_NORMAL = new float[]{0.0F, 0.0F, 1.0F};
      private float[] values = new float[1024];
      private int size;

      void add(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
         this.ensureCapacity(8);
         this.values[this.size++] = x;
         this.values[this.size++] = y;
         this.values[this.size++] = z;
         this.values[this.size++] = u;
         this.values[this.size++] = v;
         this.values[this.size++] = nx;
         this.values[this.size++] = ny;
         this.values[this.size++] = nz;
      }

      TerminusTooltipBladeRenderer.MeshPart toPart() {
         float[] exact = new float[this.size];
         System.arraycopy(this.values, 0, exact, 0, this.size);
         return new TerminusTooltipBladeRenderer.MeshPart(exact);
      }

      private void ensureCapacity(int additional) {
         if (this.size + additional <= this.values.length) {
            return;
         }
         float[] grown = new float[Math.max(this.values.length * 2, this.size + additional)];
         System.arraycopy(this.values, 0, grown, 0, this.size);
         this.values = grown;
      }
   }
}
