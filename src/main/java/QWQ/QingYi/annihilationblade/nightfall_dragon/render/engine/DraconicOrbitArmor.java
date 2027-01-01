package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import com.mojang.blaze3d.vertex.BufferBuilder;
import org.joml.Vector3f;

/** 常驻游龙的腹甲、颈侧鳍与五刃尾鳍。坐标以各节的平行传输标架为基准。 */
final class DraconicOrbitArmor {
   private final Vector3f root = new Vector3f();
   private final Vector3f tip = new Vector3f();
   private final Vector3f ridge = new Vector3f();
   private final Vector3f center = new Vector3f();
   private final Vector3f normal = new Vector3f();
   private final Vector3f axis = new Vector3f();
   private final Vector3f width = new Vector3f();
   private final Vector3f depth = new Vector3f();
   private final Vector3f[] edge = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};

   /** 腹部中脊略向尾侧后掠，上缘压入躯干。两侧肩鳍在前肢根部留出活动空间。 */
   int emitSegment(BufferBuilder bb, DraconicSpineBuilder.SpineStyle style,
      Vector3f a, Vector3f b, Vector3f right, Vector3f up, Vector3f tangent,
      float u, float r, float segment, boolean compact) {
      int vertices = 0;
      if (!compact && u > 0.06F && u < 0.78F) {
         this.root.set(a).fma(0.09F * segment, tangent).fma(-0.79F * r, up);
         this.tip.set(b).fma(0.035F * segment, tangent).fma(-0.89F * r, up);
         this.ridge.set(this.root).lerp(this.tip, 0.62F).fma(-0.20F * r, up);
         this.edge[0].set(this.root).fma(0.49F * r, right).fma(0.10F * r, up);
         this.edge[1].set(this.root).fma(-0.49F * r, right).fma(0.10F * r, up);
         this.edge[2].set(this.tip).fma(-0.45F * r, right).fma(0.13F * r, up).fma(-0.29F * segment, tangent);
         this.edge[3].set(this.tip).fma(0.45F * r, right).fma(0.13F * r, up).fma(-0.29F * segment, tangent);
         this.center.set(this.ridge).fma(0.54F * r, up);
         for (int k = 0; k < 4; k++) {
            face(bb, style, this.edge[k], this.edge[(k + 1) & 3], this.ridge, u,
               0.25F, 0.25F, 0.55F, DraconicSpineBuilder.PART_BELLY_PLATE, k == 2 ? 172 : 129);
         }
         vertices += 12;
      }
      if (u > 0.045F && u < 0.43F && (u < 0.183F || u > 0.26F)) {
         float fan = 1.0F - 0.62F * u;
         for (int side = -1; side <= 1; side += 2) {
            this.root.set(a).fma(side * r * 0.74F, right).fma(0.23F * r, up);
            this.tip.set(a).fma(side * r * (1.08F + 0.62F * fan), right)
               .fma(r * (0.20F + 0.32F * fan), up).fma(r * (0.84F + fan), tangent);
            vertices += blade(bb, style, up, r * 0.41F, r * 0.19F, u,
               DraconicSpineBuilder.PART_SIDE_FIN, 0.87F);
         }
      }
      return vertices;
   }

   /** 中刃沿尾椎方向伸出，两对侧刃分居不同平面。 */
   int emitTail(BufferBuilder bb, DraconicSpineBuilder.SpineStyle style,
      Vector3f tail, Vector3f right, Vector3f up, Vector3f tangent, Vector3f outTip) {
      float length = style.tailFinLength();
      int vertices = 0;
      for (int i = -2; i <= 2; i++) {
         int pair = Math.abs(i);
         float side = Math.signum(i);
         float spread = pair == 1 ? 0.38F : 0.26F;
         float extension = pair == 0 ? 1.13F : pair == 1 ? 0.85F : 0.58F;
         this.root.set(tail).fma(-length * (0.065F + 0.057F * pair), tangent);
         this.tip.set(tail).fma(length * extension, tangent)
            .fma(length * side * spread, pair == 1 ? up : right)
            .fma(length * (pair == 2 ? 0.12F : 0.04F), up);
         if (pair == 0) outTip.set(this.tip);
         vertices += blade(bb, style, pair == 2 ? right : up, length * (0.100F - 0.014F * pair),
            length * (0.054F - 0.009F * pair), 0.96F, DraconicSpineBuilder.PART_TAIL_FIN, 1.0F);
      }
      return vertices;
   }

   // 横截面取宽轴投影与两轴叉积，四个角点由刃根和刃尖共用。
   private int blade(BufferBuilder bb, DraconicSpineBuilder.SpineStyle style, Vector3f wideAxis,
      float halfWidth, float halfDepth, float u, int part, float tipV) {
      this.axis.set(this.tip).sub(this.root).normalize();
      this.depth.set(this.axis).cross(wideAxis).normalize();
      this.width.set(this.depth).cross(this.axis);
      this.center.set(this.root).lerp(this.tip, 0.28F);
      this.edge[0].set(this.center).fma(halfWidth, this.width);
      this.edge[1].set(this.center).fma(halfDepth, this.depth);
      this.edge[2].set(this.center).fma(-halfWidth, this.width);
      this.edge[3].set(this.center).fma(-halfDepth, this.depth);
      for (int k = 0; k < 4; k++) {
         Vector3f a = this.edge[k];
         Vector3f b = this.edge[(k + 1) & 3];
         face(bb, style, a, b, this.root, u, 0.30F, 0.30F, 0.0F, part, 124);
         face(bb, style, a, b, this.tip, u, 0.30F, 0.30F, tipV, part, 205);
      }
      return 24;
   }

   private void face(BufferBuilder bb, DraconicSpineBuilder.SpineStyle style,
      Vector3f a, Vector3f b, Vector3f c, float u, float va, float vb, float vc, int part, int rim) {
      DraconicSpineBuilder.computeTriNormal(a, b, c, this.normal);
      if (this.normal.dot(a) < this.normal.dot(this.center)) {
         this.normal.negate();
         Vector3f swap = a;
         a = b;
         b = swap;
      }
      DraconicSpineBuilder.emitTriStatic(bb, a, this.normal, u, va, b, this.normal, u + 0.012F, vb,
         c, this.normal, u + 0.024F, vc, style, part, rim);
   }
}
