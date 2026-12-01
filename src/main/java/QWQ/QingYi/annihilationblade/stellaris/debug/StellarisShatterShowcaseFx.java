package QWQ.QingYi.annihilationblade.stellaris.debug;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisEntityMeshCapture;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisEntityShatterRenderer;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Step 4.1 独立 3D 活体网格抓拍与双模碎解实机验收展示体（{@code /stellaris debug test shatter}）。
 * <p>
 * 左侧演播抓拍到的真实活体网格，右侧同步对照演播非标准 Boss 多面体晶化代理体：
 * <ul>
 *   <li>0~80 tick（4 秒）：{@code FROST_CRACK} 3D Voronoi 冻结晶裂与零重力剥离升华；</li>
 *   <li>80~160 tick（4 秒）：{@code STRING_SLICE} 双斜切 4 块刚体居合停顿 → 错位滑移 → 外缘熵化碎散。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisShatterShowcaseFx extends StellarisEffect {
   private static final int PHASE_TICKS = 80;

   private final StellarisEntityMeshCapture.CapturedMesh liveMesh;
   private final StellarisEntityMeshCapture.CapturedMesh proxyMesh;
   private final Vec3 leftFeet;
   private final Vec3 rightFeet;
   private final StellarisEntityShatterRenderer.SlicePlanes sliceLive;
   private final StellarisEntityShatterRenderer.SlicePlanes sliceProxy;
   private final StellarisEntityShatterRenderer renderer = new StellarisEntityShatterRenderer();
   private int builtFrameId = Integer.MIN_VALUE;

   public StellarisShatterShowcaseFx(
      StellarisEntityMeshCapture.CapturedMesh liveMesh,
      StellarisEntityMeshCapture.CapturedMesh proxyMesh,
      Vec3 leftFeet,
      Vec3 rightFeet
   ) {
      super(PHASE_TICKS * 2);
      this.liveMesh = liveMesh;
      this.proxyMesh = proxyMesh;
      this.leftFeet = leftFeet;
      this.rightFeet = rightFeet;
      this.sliceLive = StellarisEntityShatterRenderer.SlicePlanes.defaultCross(liveMesh.height, (float)Math.toRadians(liveMesh.bodyYaw));
      this.sliceProxy = StellarisEntityShatterRenderer.SlicePlanes.defaultCross(proxyMesh.height, (float)Math.toRadians(proxyMesh.bodyYaw));
   }

   @Override
   public Vec3 focus() {
      return this.leftFeet.lerp(this.rightFeet, 0.5);
   }

   @Override
   public boolean hasCustomGeometry() {
      return true;
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      int localTick = this.age % PHASE_TICKS;
      boolean isFrost = this.age < PHASE_TICKS;
      // 在晶化爆裂 / 切面滑移峰值点同步释放少量零重力冰晶星屑增强立体层次
      if (localTick >= 20 && localTick <= 56 && (localTick % 3 == 0)) {
         spawnAmbientShards(particles, this.leftFeet, this.liveMesh.width, this.liveMesh.height, isFrost, localTick);
         spawnAmbientShards(particles, this.rightFeet, this.proxyMesh.width, this.proxyMesh.height, isFrost, localTick + 97);
      }
   }

   private static void spawnAmbientShards(
      StellarisParticles particles,
      Vec3 feet,
      float width,
      float height,
      boolean isFrost,
      int salt
   ) {
      for (int i = 0; i < 4; i++) {
         float h0 = StellarisEntityMeshCapture.hashU32Float(salt * 31 + i * 193);
         float h1 = StellarisEntityMeshCapture.hashU32Float(salt * 67 + i * 419);
         float h2 = StellarisEntityMeshCapture.hashU32Float(salt * 113 + i * 733);
         float ang = h0 * Mth.TWO_PI;
         float speed = 0.025F + 0.055F * h2;
         int rgb = isFrost ? (i == 0 ? 0xEFFBFF : 0x26EFFF) : (i == 0 ? 0xF5EFFF : 0x9C62FF);
         particles.spawn(
            feet.x + (h0 - 0.5) * width * 0.9,
            feet.y + height * (0.25 + 0.65 * h1),
            feet.z + (h2 - 0.5) * width * 0.9,
            (float)Math.cos(ang) * speed,
            0.032F + 0.045F * h1,
            (float)Math.sin(ang) * speed,
            feet.x, feet.y + height * 0.8, feet.z,
            0.0F, 1.0F, 0.0F,
            0.012F,
            0.042F + 0.036F * h2,
            0.25F,
            rgb,
            i == 0 ? 4.0F : 2.2F,
            18 + (int)(h0 * 14.0F),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (i & 1) == 0 ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
         );
      }
   }

   private void ensureBuilt(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (this.builtFrameId == ctx.frameCounter()) {
         return;
      }
      this.builtFrameId = ctx.frameCounter();
      float tTicks = this.age(frame.partialTick);
      boolean isFrost = tTicks < PHASE_TICKS;
      float localProg = Mth.clamp((isFrost ? tTicks : (tTicks - PHASE_TICKS)) / (float)PHASE_TICKS, 0.0F, 1.0F);
      float alpha = this.cancelAlpha(frame.partialTick);

      this.renderer.beginFrame();
      if (isFrost) {
         this.renderer.addFrostCrack(frame, this.liveMesh, this.leftFeet, localProg, 1.05F, alpha);
         this.renderer.addFrostCrack(frame, this.proxyMesh, this.rightFeet, localProg, 1.05F, alpha);
      } else {
         this.renderer.addStringSlice(frame, this.liveMesh, this.leftFeet, this.sliceLive, localProg, 1.08F, alpha);
         this.renderer.addStringSlice(frame, this.proxyMesh, this.rightFeet, this.sliceProxy, localProg, 1.08F, alpha);
      }
      this.renderer.finishAndUpload();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      this.ensureBuilt(frame, ctx);
      return this.renderer.drawBody(frame, ctx, 1.0F);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      this.ensureBuilt(frame, ctx);
      return this.renderer.drawHdr(frame, ctx, 1.0F);
   }

   @Override
   public void onRemoved() {
      this.renderer.close();
   }
}
