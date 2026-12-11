package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.InputStream;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * 湮灭之刃掌中终焉档案终端手绘原画纹理管理器（带硬件 Mipmap，供侧挂棱镜舱切换鉴赏）。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipArtTextures {
   public static final TerminusTooltipArtTextures INSTANCE = new TerminusTooltipArtTextures();

   public static final ResourceLocation BLACK_HOLE_ART = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "textures/gui/black_hole_asset_v1_cropped.png"
   );

   private int artTexId;
   private float artAspect = 1.6F;
   private boolean loadAttempted;

   private TerminusTooltipArtTextures() {
   }

   public void onResourceReload(ResourceProvider ignored) {
      this.release();
      this.loadAttempted = false;
   }

   public int ensureArtTexture() {
      if (this.artTexId > 0) {
         return this.artTexId;
      }
      if (this.loadAttempted) {
         return 0;
      }
      this.loadAttempted = true;
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getResourceManager() == null) {
         return 0;
      }
      try {
         Optional<Resource> res = mc.getResourceManager().getResource(BLACK_HOLE_ART);
         if (res.isEmpty()) {
            return 0;
         }
         try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth();
            int h = img.getHeight();
            if (w <= 0 || h <= 0) {
               return 0;
            }
            this.artAspect = (float)w / (float)h;
            int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int prevUnpack = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
            int tex = GL11.glGenTextures();
            try {
               GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
               GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
               GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
               GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
               GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
               GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
               GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer)null);
               img.upload(0, 0, 0, false);
               GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
               this.artTexId = tex;
            } finally {
               GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prevUnpack);
               GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
            }
         }
      } catch (Throwable throwable) {
         Annihilationblade.LOGGER.warn("[Terminus UI] Failed to upload tooltip artwork texture: {}", throwable.toString());
      }
      return this.artTexId;
   }

   public float artAspect() {
      return this.artAspect;
   }

   public void release() {
      if (this.artTexId > 0 && RenderSystem.isOnRenderThread()) {
         GL11.glDeleteTextures(this.artTexId);
      }
      this.artTexId = 0;
   }

   public String statusSummary() {
      return this.artTexId > 0 ? "Art=OK" : "Art=IDLE";
   }
}
