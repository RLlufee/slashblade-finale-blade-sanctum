package qwq.qingyi.annihilationblade.client.annihilation_blade.render.phantom;

import net.minecraft.client.Minecraft;

import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 湮灭之刃 3D 黑曜紫晶东方反曲幻影刃零 GC 实体构网器。
 * <p>
 * 严格遵循修长冷峻的东方太刀黄金比例（32:1 纤刃比、8 段自然 Sori 反曲弧、镐造六棱脊面、锐利单刃切先 Kissaki、
 * 精巧镂空立体微缩双十字刀镡与纤长黑曜剑柄），写入共享 D24 硬件深度实现 100% 自遮挡零穿模。
 */
final class TerminusPhantomBladeMeshBuilder {
   private static final int BLADE_SEGS = 8;
   @Nullable private ByteBufferBuilder memory;
   @Nullable private BufferBuilder builder;
   @Nullable private EngineVertexBuffer vbo;
   private int uploadedVerts;

   void beginFrame() {
      this.discardFrame();
      if (this.memory == null) this.memory = new ByteBufferBuilder(131072);
      this.builder = new BufferBuilder(this.memory, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
   }

   void discardFrame() {
      this.uploadedVerts = 0;
      if (this.builder != null) {
         try {
            MeshData leftover = this.builder.build();
            if (leftover != null) {
               leftover.close();
            }
         } catch (Throwable ignored) {
         }
         this.builder = null;
      }
   }

   /**
    * 按位置、朝向向量、滚转角与缩放向动态缓冲追加一柄修长 3D 反曲黑曜紫晶太刀幻影刃。
    */
   void appendKatana(
      FxFrame frame,
      Vec3 worldPos,
      Vec3 dirForward,
      float rollRad,
      float lengthScale,
      float seed,
      float speedGlow,
      float alpha
   ) {
      if (alpha <= 0.005F) {
         return;
      }
      Vec3 fwd = dirForward.lengthSqr() > 1.0E-6 ? dirForward.normalize() : new Vec3(0.0, 0.0, 1.0);
      Vec3 refUp = Math.abs(fwd.y) < 0.94 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
      Vec3 right0 = refUp.cross(fwd).normalize();
      Vec3 up0 = fwd.cross(right0).normalize();

      float cR = Mth.cos(rollRad), sR = Mth.sin(rollRad);
      float rX = (float)(right0.x * cR + up0.x * sR);
      float rY = (float)(right0.y * cR + up0.y * sR);
      float rZ = (float)(right0.z * cR + up0.z * sR);
      float uX = (float)(-right0.x * sR + up0.x * cR);
      float uY = (float)(-right0.y * sR + up0.y * cR);
      float uZ = (float)(-right0.z * sR + up0.z * cR);
      float fX = (float)fwd.x, fY = (float)fwd.y, fZ = (float)fwd.z;

      float ox = (float)(worldPos.x - frame.camera.x);
      float oy = (float)(worldPos.y - frame.camera.y);
      float oz = (float)(worldPos.z - frame.camera.z);

      // 修长东方太刀比例（彻底瘦身至 32:1 纤刃，利落优雅）
      float bladeLen = 1.66F * lengthScale;
      float hiltLen = 0.28F * lengthScale;
      float maxHalfW = 0.026F * lengthScale;
      float maxHalfT = 0.011F * lengthScale;
      float sori = 0.092F * lengthScale;

      // 1. 8 段平滑反曲双棱刀身（镐造暗曜背脊 partKind=0.08 + 冰青单锋切刃 partKind=0.38）
      float prevT = 0.0F;
      for (int s = 1; s <= BLADE_SEGS; s++) {
         float t0 = prevT;
         float t1 = (float)s / (float)BLADE_SEGS;
         prevT = t1;

         float w0 = maxHalfW * (1.0F - 0.18F * t0) * (t0 > 0.84F ? (1.0F - (t0 - 0.84F) / 0.16F) : 1.0F);
         float w1 = maxHalfW * (1.0F - 0.18F * t1) * (t1 > 0.84F ? Math.max(0.0F, 1.0F - (t1 - 0.84F) / 0.16F) : 1.0F);
         float th0 = maxHalfT * (1.0F - 0.48F * t0);
         float th1 = maxHalfT * (1.0F - 0.48F * t1);

         float z0 = t0 * bladeLen;
         float z1 = t1 * bladeLen;
         float y0 = sori * t0 * t0;
         float y1 = sori * t1 * t1;

         float sp0x = ox + fX * z0 + uX * (y0 + w0 * 0.78F), sp0y = oy + fY * z0 + uY * (y0 + w0 * 0.78F), sp0z = oz + fZ * z0 + uZ * (y0 + w0 * 0.78F);
         float ed0x = ox + fX * z0 + uX * (y0 - w0),         ed0y = oy + fY * z0 + uY * (y0 - w0),         ed0z = oz + fZ * z0 + uZ * (y0 - w0);
         float lf0x = ox + fX * z0 + uX * (y0 + w0 * 0.12F) + rX * th0, lf0y = oy + fY * z0 + uY * (y0 + w0 * 0.12F) + rY * th0, lf0z = oz + fZ * z0 + uZ * (y0 + w0 * 0.12F) + rZ * th0;
         float rt0x = ox + fX * z0 + uX * (y0 + w0 * 0.12F) - rX * th0, rt0y = oy + fY * z0 + uY * (y0 + w0 * 0.12F) - rY * th0, rt0z = oz + fZ * z0 + uZ * (y0 + w0 * 0.12F) - rZ * th0;

         if (s == BLADE_SEGS) {
            float tipX = ox + fX * bladeLen + uX * (sori + 0.012F * lengthScale);
            float tipY = oy + fY * bladeLen + uY * (sori + 0.012F * lengthScale);
            float tipZ = oz + fZ * bladeLen + uZ * (sori + 0.012F * lengthScale);
            emitTri(this.builder, sp0x, sp0y, sp0z, t0, 0.0F, lf0x, lf0y, lf0z, t0, 0.55F, tipX, tipY, tipZ, 1.0F, 0.55F,
               rX * 0.85F + uX * 0.52F, rY * 0.85F + uY * 0.52F, rZ * 0.85F + uZ * 0.52F, 0.08F, seed, speedGlow, alpha);
            emitTri(this.builder, lf0x, lf0y, lf0z, t0, 0.55F, ed0x, ed0y, ed0z, t0, 1.0F, tipX, tipY, tipZ, 1.0F, 1.0F,
               rX * 0.82F - uX * 0.57F, rY * 0.82F - uY * 0.57F, rZ * 0.82F - uZ * 0.57F, 0.38F, seed, speedGlow, alpha);
            emitTri(this.builder, rt0x, rt0y, rt0z, t0, 0.55F, sp0x, sp0y, sp0z, t0, 0.0F, tipX, tipY, tipZ, 1.0F, 0.55F,
               -rX * 0.85F + uX * 0.52F, -rY * 0.85F + uY * 0.52F, -rZ * 0.85F + uZ * 0.52F, 0.08F, seed, speedGlow, alpha);
            emitTri(this.builder, ed0x, ed0y, ed0z, t0, 1.0F, rt0x, rt0y, rt0z, t0, 0.55F, tipX, tipY, tipZ, 1.0F, 1.0F,
               -rX * 0.82F - uX * 0.57F, -rY * 0.82F - uY * 0.57F, -rZ * 0.82F - uZ * 0.57F, 0.38F, seed, speedGlow, alpha);
            this.uploadedVerts += 12;
         } else {
            float sp1x = ox + fX * z1 + uX * (y1 + w1 * 0.78F), sp1y = oy + fY * z1 + uY * (y1 + w1 * 0.78F), sp1z = oz + fZ * z1 + uZ * (y1 + w1 * 0.78F);
            float ed1x = ox + fX * z1 + uX * (y1 - w1),         ed1y = oy + fY * z1 + uY * (y1 - w1),         ed1z = oz + fZ * z1 + uZ * (y1 - w1);
            float lf1x = ox + fX * z1 + uX * (y1 + w1 * 0.12F) + rX * th1, lf1y = oy + fY * z1 + uY * (y1 + w1 * 0.12F) + rY * th1, lf1z = oz + fZ * z1 + uZ * (y1 + w1 * 0.12F) + rZ * th1;
            float rt1x = ox + fX * z1 + uX * (y1 + w1 * 0.12F) - rX * th1, rt1y = oy + fY * z1 + uY * (y1 + w1 * 0.12F) - rY * th1, rt1z = oz + fZ * z1 + uZ * (y1 + w1 * 0.12F) - rZ * th1;

            // 上半刀身（深黑曜暗靛晶芯 partKind=0.08）
            emitQuad(this.builder, sp0x, sp0y, sp0z, lf0x, lf0y, lf0z, lf1x, lf1y, lf1z, sp1x, sp1y, sp1z,
               t0, 0.0F, t0, 0.55F, t1, 0.55F, t1, 0.0F,
               rX * 0.85F + uX * 0.52F, rY * 0.85F + uY * 0.52F, rZ * 0.85F + uZ * 0.52F, 0.08F, seed, speedGlow, alpha);
            emitQuad(this.builder, rt0x, rt0y, rt0z, sp0x, sp0y, sp0z, sp1x, sp1y, sp1z, rt1x, rt1y, rt1z,
               t0, 0.55F, t0, 0.0F, t1, 0.0F, t1, 0.55F,
               -rX * 0.85F + uX * 0.52F, -rY * 0.85F + uY * 0.52F, -rZ * 0.85F + uZ * 0.52F, 0.08F, seed, speedGlow, alpha);

            // 下半切锋（黑曜过渡至极锐冰青锋线 partKind=0.38）
            emitQuad(this.builder, lf0x, lf0y, lf0z, ed0x, ed0y, ed0z, ed1x, ed1y, ed1z, lf1x, lf1y, lf1z,
               t0, 0.55F, t0, 1.0F, t1, 1.0F, t1, 0.55F,
               rX * 0.82F - uX * 0.57F, rY * 0.82F - uY * 0.57F, rZ * 0.82F - uZ * 0.57F, 0.38F, seed, speedGlow, alpha);
            emitQuad(this.builder, ed0x, ed0y, ed0z, rt0x, rt0y, rt0z, rt1x, rt1y, rt1z, ed1x, ed1y, ed1z,
               t0, 1.0F, t0, 0.55F, t1, 0.55F, t1, 1.0F,
               -rX * 0.82F - uX * 0.57F, -rY * 0.82F - uY * 0.57F, -rZ * 0.82F - uZ * 0.57F, 0.38F, seed, speedGlow, alpha);
            this.uploadedVerts += 24;
         }
      }

      // 2. 精巧紧凑立体八棱小刀镡（Habaki 刀鎺 + 贴合比例的暗曜十字星镡，彻底告别笨重灰菱片！）
      float gw = 0.034F * lengthScale;
      float gh = 0.056F * lengthScale;
      float gt = 0.014F * lengthScale;
      emitGuardCollar(this.builder, ox, oy, oz, rX, rY, rZ, uX, uY, uZ, fX, fY, fZ, gw, gh, gt, 0.75F, seed, speedGlow, alpha);
      this.uploadedVerts += 36;

      // 3. 纤细修长暗曜剑柄（Tsuka, partKind=0.75）
      float hw = 0.017F * lengthScale;
      float ht = 0.011F * lengthScale;
      float p0x = ox - fX * gt, p0y = oy - fY * gt, p0z = oz - fZ * gt;
      float p1x = ox - fX * hiltLen, p1y = oy - fY * hiltLen, p1z = oz - fZ * hiltLen;
      emitQuad(this.builder,
         p0x + uX * hw, p0y + uY * hw, p0z + uZ * hw,
         p0x + rX * ht, p0y + rY * ht, p0z + rZ * ht,
         p1x + rX * ht, p1y + rY * ht, p1z + rZ * ht,
         p1x + uX * hw, p1y + uY * hw, p1z + uZ * hw,
         0.0F, 0.0F, 0.0F, 0.5F, 0.2F, 0.5F, 0.2F, 0.0F, rX + uX, rY + uY, rZ + uZ, 0.75F, seed, speedGlow, alpha);
      emitQuad(this.builder,
         p0x + rX * ht, p0y + rY * ht, p0z + rZ * ht,
         p0x - uX * hw, p0y - uY * hw, p0z - uZ * hw,
         p1x - uX * hw, p1y - uY * hw, p1z - uZ * hw,
         p1x + rX * ht, p1y + rY * ht, p1z + rZ * ht,
         0.0F, 0.5F, 0.0F, 1.0F, 0.2F, 1.0F, 0.2F, 0.5F, rX - uX, rY - uY, rZ - uZ, 0.75F, seed, speedGlow, alpha);
      emitQuad(this.builder,
         p0x - uX * hw, p0y - uY * hw, p0z - uZ * hw,
         p0x - rX * ht, p0y - rY * ht, p0z - rZ * ht,
         p1x - rX * ht, p1y - rY * ht, p1z - rZ * ht,
         p1x - uX * hw, p1y - uY * hw, p1z - uZ * hw,
         0.0F, 1.0F, 0.0F, 0.5F, 0.2F, 0.5F, 0.2F, 1.0F, -rX - uX, -rY - uY, -rZ - uZ, 0.75F, seed, speedGlow, alpha);
      emitQuad(this.builder,
         p0x - rX * ht, p0y - rY * ht, p0z - rZ * ht,
         p0x + uX * hw, p0y + uY * hw, p0z + uZ * hw,
         p1x + uX * hw, p1y + uY * hw, p1z + uZ * hw,
         p1x - rX * ht, p1y - rY * ht, p1z - rZ * ht,
         0.0F, 0.5F, 0.0F, 0.0F, 0.2F, 0.0F, 0.2F, 0.5F, -rX + uX, -rY + uY, -rZ + uZ, 0.75F, seed, speedGlow, alpha);
      this.uploadedVerts += 24;
   }

   /** 构建带真实厚度与立体斜切侧壁的纤巧太刀菱形护手（前后两面 + 4 条闭合切边，36 顶点）。 */
   private static void emitGuardCollar(
      BufferBuilder buf, float cx, float cy, float cz,
      float rX, float rY, float rZ, float uX, float uY, float uZ, float fX, float fY, float fZ,
      float rw, float uh, float ht, float partKind, float seed, float speedGlow, float alpha
   ) {
      float fx = cx + fX * ht, fy = cy + fY * ht, fz = cz + fZ * ht;
      float bx = cx - fX * ht, by = cy - fY * ht, bz = cz - fZ * ht;

      float faX = fx + uX * uh, faY = fy + uY * uh, faZ = fz + uZ * uh;
      float fbX = fx + rX * rw, fbY = fy + rY * rw, fbZ = fz + rZ * rw;
      float fdX = fx - uX * uh, fdY = fy - uY * uh, fdZ = fz - uZ * uh;
      float feX = fx - rX * rw, feY = fy - rY * rw, feZ = fz - rZ * rw;

      float baX = bx + uX * uh, baY = by + uY * uh, baZ = bz + uZ * uh;
      float bbX = bx + rX * rw, bbY = by + rY * rw, bbZ = bz + rZ * rw;
      float bdX = bx - uX * uh, bdY = by - uY * uh, bdZ = bz - uZ * uh;
      float beX = bx - rX * rw, beY = by - rY * rw, beZ = bz - rZ * rw;

      // 前/后两面
      emitQuad(buf, faX, faY, faZ, fbX, fbY, fbZ, fdX, fdY, fdZ, feX, feY, feZ,
         0.1F, 0.0F, 0.1F, 0.5F, 0.1F, 1.0F, 0.1F, 0.5F, fX, fY, fZ, partKind, seed, speedGlow, alpha);
      emitQuad(buf, baX, baY, baZ, beX, beY, beZ, bdX, bdY, bdZ, bbX, bbY, bbZ,
         0.1F, 0.0F, 0.1F, 0.5F, 0.1F, 1.0F, 0.1F, 0.5F, -fX, -fY, -fZ, partKind, seed, speedGlow, alpha);
      // 4 条闭合切边侧壁（受光立显金属锋棱！）
      emitQuad(buf, faX, faY, faZ, baX, baY, baZ, bbX, bbY, bbZ, fbX, fbY, fbZ,
         0.0F, 0.0F, 0.0F, 1.0F, 0.2F, 1.0F, 0.2F, 0.0F, rX + uX, rY + uY, rZ + uZ, partKind, seed, speedGlow, alpha);
      emitQuad(buf, fbX, fbY, fbZ, bbX, bbY, bbZ, bdX, bdY, bdZ, fdX, fdY, fdZ,
         0.0F, 0.0F, 0.0F, 1.0F, 0.2F, 1.0F, 0.2F, 0.0F, rX - uX, rY - uY, rZ - uZ, partKind, seed, speedGlow, alpha);
      emitQuad(buf, fdX, fdY, fdZ, bdX, bdY, bdZ, beX, beY, beZ, feX, feY, feZ,
         0.0F, 0.0F, 0.0F, 1.0F, 0.2F, 1.0F, 0.2F, 0.0F, -rX - uX, -rY - uY, -rZ - uZ, partKind, seed, speedGlow, alpha);
      emitQuad(buf, feX, feY, feZ, beX, beY, beZ, baX, baY, baZ, faX, faY, faZ,
         0.0F, 0.0F, 0.0F, 1.0F, 0.2F, 1.0F, 0.2F, 0.0F, -rX + uX, -rY + uY, -rZ + uZ, partKind, seed, speedGlow, alpha);
   }

   private static void emitQuad(
      BufferBuilder buf,
      float x0, float y0, float z0, float x1, float y1, float z1,
      float x2, float y2, float z2, float x3, float y3, float z3,
      float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3,
      float nx, float ny, float nz, float partKind, float seed, float speedGlow, float alpha
   ) {
      emitTri(buf, x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2, nx, ny, nz, partKind, seed, speedGlow, alpha);
      emitTri(buf, x0, y0, z0, u0, v0, x2, y2, z2, u2, v2, x3, y3, z3, u3, v3, nx, ny, nz, partKind, seed, speedGlow, alpha);
   }

   private static void emitTri(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float nx, float ny, float nz, float partKind, float seed, float speedGlow, float alpha
   ) {
      int r = Mth.clamp(Math.round(partKind * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(seed * 255.0F), 0, 255);
      int b = Mth.clamp(Math.round(Mth.clamp(speedGlow * 0.5F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int a = Mth.clamp(Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F), 0, 255);
      buf.addVertex(x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(nx, ny, nz);
      buf.addVertex(x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(nx, ny, nz);
      buf.addVertex(x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(nx, ny, nz);
   }

   boolean uploadFrame() {
      if (this.builder == null) {
         return false;
      }
      MeshData rb = this.builder.build();
      this.builder = null;
      if (rb == null || this.uploadedVerts < 3) {
         if (rb != null) {
            rb.close();
         }
         return false;
      }
      if (this.vbo == null) {
         this.vbo = new EngineVertexBuffer();
      }
      try {
         this.vbo.bind();
         this.vbo.upload(rb);
      } finally {
         EngineVertexBuffer.unbind();
      }
      return true;
   }

   boolean hasGeometry() {
      return this.uploadedVerts >= 3 && this.vbo != null;
   }

   @Nullable
   EngineVertexBuffer uploadedVbo() {
      return this.hasGeometry() ? this.vbo : null;
   }

   void bindAndDraw() {
      if (this.vbo == null || this.uploadedVerts < 3) {
         return;
      }
      this.vbo.bind();
      this.vbo.draw();
      EngineVertexBuffer.unbind();
   }

   void destroy() {
      this.discardFrame();
      if (this.memory != null) {
         this.memory.close();
         this.memory = null;
      }
      EngineVertexBuffer old = this.vbo;
      this.vbo = null;
      this.uploadedVerts = 0;
      if (old != null) {
         Runnable closer = old::close;
         if (RenderSystem.isOnRenderThread()) {
            closer.run();
         } else {
            Minecraft mc = Minecraft.getInstance(); if (mc != null) { mc.execute(closer::run); }
         }
      }
   }
}
