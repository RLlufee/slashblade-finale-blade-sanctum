package QWQ.QingYi.annihilationblade.stellaris.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import java.lang.reflect.Field;
import java.util.Deque;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 星穹引擎轻量级渲染异常围栏（Step 2 底层微加固）。
 * <p>
 * 用于包裹单个子 Pass（世界捕获、3D 浮雕法阵、几何层、重型 MRT、场景改写、TBO 粒子/丝带），确保在异常抛出或中途早退时：
 * <ol>
 *   <li>强制收尾任何处于 {@code building()} 状态的全局 {@link BufferBuilder}（严禁调用 {@code discard()}，统一使用 {@code endOrDiscardIfEmpty() + release()}）；</li>
 *   <li>将泄漏的 {@link RenderSystem#getModelViewStack()} 栈帧安全弹回进入前精确栈深（硬上限 64 防死循环），并恢复栈顶矩阵；</li>
 *   <li>恢复投影矩阵（若启用）、解除残留 {@link VertexBuffer} 绑定、恢复 {@code GL_SCISSOR_TEST}、Draw/Read FBO 与 Viewport；</li>
 *   <li>杜绝单个 Pass 抛错污染后续 Pass 或搞黑整帧画面。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisRenderFence implements AutoCloseable {
   private static final int MAX_UNWIND_POPS = 64;
   private static Field cachedPoseDequeField;
   private static boolean poseDequeLookedUp;

   private final String stageName;
   private final boolean backupProjection;
   private final int savedPoseDepth;
   private final Matrix4f savedModelPose;
   private final Matrix3f savedModelNormal;
   private final int savedDrawFbo;
   private final int savedReadFbo;
   private final int[] savedViewport = new int[4];
   private final boolean savedScissor;
   private boolean closed;

   private StellarisRenderFence(String stageName, boolean backupProjection) {
      this.stageName = stageName;
      this.backupProjection = backupProjection;

      PoseStack mv = RenderSystem.getModelViewStack();
      this.savedPoseDepth = queryPoseDepth(mv);
      PoseStack.Pose top = mv.last();
      this.savedModelPose = new Matrix4f(top.pose());
      this.savedModelNormal = new Matrix3f(top.normal());

      if (backupProjection) {
         RenderSystem.backupProjectionMatrix();
      }
      this.savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      this.savedReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      GL11.glGetIntegerv(GL11.GL_VIEWPORT, this.savedViewport);
      this.savedScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
   }

   /** 开启不备份投影矩阵的子阶段异常围栏（适用于 FBO/全屏 Pass）。 */
   public static StellarisRenderFence enter(String stageName) {
      return new StellarisRenderFence(stageName, false);
   }

   /** 开启含投影矩阵备份的子阶段异常围栏（适用于世界捕获或修改投影矩阵的 3D Pass）。 */
   public static StellarisRenderFence enterWithProjection(String stageName) {
      return new StellarisRenderFence(stageName, true);
   }

   /** 立即刷新挂起全局 BufferBuilder（绝不调用 discard），避免 Already building! 硬崩。 */
   public static void flushStrayTesselator() {
      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      if (builder.building()) {
         BufferBuilder.RenderedBuffer stray = builder.endOrDiscardIfEmpty();
         if (stray != null) {
            stray.release();
         }
      }
   }

   @Override
   public void close() {
      if (this.closed) {
         return;
      }
      this.closed = true;

      try {
         flushStrayTesselator();
      } catch (Throwable ignored) {
      }

      try {
         PoseStack mv = RenderSystem.getModelViewStack();
         int curDepth = queryPoseDepth(mv);
         if (this.savedPoseDepth > 0 && curDepth > this.savedPoseDepth) {
            int toPop = Math.min(MAX_UNWIND_POPS, curDepth - this.savedPoseDepth);
            for (int i = 0; i < toPop; i++) {
               mv.popPose();
            }
            Annihilationblade.LOGGER.warn(
               "[Stellaris Fence] Unwound {} leaked ModelViewStack pose(s) after stage '{}'.",
               toPop, this.stageName
            );
         } else if (this.savedPoseDepth < 0) {
            int pops = 0;
            while (!mv.clear() && pops < MAX_UNWIND_POPS) {
               mv.popPose();
               pops++;
            }
         }
         PoseStack.Pose top = mv.last();
         top.pose().set(this.savedModelPose);
         top.normal().set(this.savedModelNormal);
         RenderSystem.applyModelViewMatrix();
      } catch (Throwable ignored) {
      }

      if (this.backupProjection) {
         try {
            RenderSystem.restoreProjectionMatrix();
         } catch (Throwable ignored) {
         }
      }

      try {
         VertexBuffer.unbind();
      } catch (Throwable ignored) {
      }

      if (this.savedScissor) {
         GL11.glEnable(GL11.GL_SCISSOR_TEST);
      } else {
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
      }
      GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.savedDrawFbo);
      GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.savedReadFbo);
      GlStateManager._viewport(this.savedViewport[0], this.savedViewport[1], this.savedViewport[2], this.savedViewport[3]);
   }

   private static int queryPoseDepth(PoseStack stack) {
      if (!poseDequeLookedUp) {
         poseDequeLookedUp = true;
         for (String name : new String[]{"poseStack", "f_85834_"}) {
            try {
               Field f = PoseStack.class.getDeclaredField(name);
               f.setAccessible(true);
               cachedPoseDequeField = f;
               break;
            } catch (NoSuchFieldException ignored) {
            }
         }
      }
      if (cachedPoseDequeField != null) {
         try {
            Object raw = cachedPoseDequeField.get(stack);
            if (raw instanceof Deque<?> deque) {
               return deque.size();
            }
         } catch (Throwable ignored) {
         }
      }
      return -1;
   }
}
