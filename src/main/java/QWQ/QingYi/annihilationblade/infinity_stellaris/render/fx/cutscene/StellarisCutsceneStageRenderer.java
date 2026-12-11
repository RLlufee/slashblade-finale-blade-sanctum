package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.cutscene;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * Step 9.6：SA 双栖导演过场专属 3D 实景电影舞台几何渲染器。
 * <p>
 * 仅在真 3D 实景导演阶段（Shot 0 剑主降世特写 & Shot 1 俯瞰冲云升维）叠加三组电影级空间奇观几何，
 * 严格遵从四阶 HDR 动态范围与纯深空蓝青金白色板（0% 粉紫）：
 * <ul>
 *   <li><b>1. 本尊脚下双层星金×冰青精密天文定锚阵</b>（含极夜吸光底托 + 72 细刻度内环 + 12 宫星金指针外环）；</li>
 *   <li><b>2. 施法者→云洞垂直螺旋引流光流柱 × 12 枚自旋蓝宝石棱晶星锚</b>（为冲云镜头提供强烈速度参照标尺）；</li>
 *   <li><b>3. 破云激波三联环阵</b>（沿垂直冲云轴错落展开的切伦科夫冰白破空环与冲击锥）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisCutsceneStageRenderer {
   private static final int ANCHOR_SHARDS = 12;

   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpE = new Vector3f();

   public static final StellarisCutsceneStageRenderer INSTANCE = new StellarisCutsceneStageRenderer();

   private StellarisCutsceneStageRenderer() {
   }

   /** 极夜暗底托渲染（Body 通道，压暗草地/亮砖防止正午白昼特写脚下星盘发灰洗白）。 */
   public void renderBody(FxGeometry geo, FxFrame frame) {
      StellarisDirectorCamera cam = StellarisDirectorCamera.INSTANCE;
      if (!cam.isActive() || cam.stageFxAlpha() <= 0.01F) {
         return;
      }
      StellarisDirectorCamera.Stage stg = cam.stage();
      if (stg != StellarisDirectorCamera.Stage.SHOT0_CLOSEUP && stg != StellarisDirectorCamera.Stage.SHOT1A_OVERLOOK) {
         return;
      }
      float alpha = cam.stageFxAlpha();
      if (stg == StellarisDirectorCamera.Stage.SHOT1A_OVERLOOK) {
         alpha *= (1.0F - smoothstep(0.0F, 0.65F, cam.stageProgress()));
      }
      if (alpha <= 0.02F) {
         return;
      }
      Vec3 casterFeet = resolveCasterFeet(cam, frame.partialTick);
      float unfold = (stg == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP)
         ? smoothstep(0.0F, 0.35F, cam.stageProgress())
         : 1.0F;
      float rDark = Mth.lerp(unfold, 1.4F, 3.6F);
      Vector3f baseRel = frame.rel(casterFeet.add(0.0, 0.06, 0.0));
      geo.begin(FxGeometry.Style.RING, 0.92F, 0.35F, 0.50F, 0.48F, 0.0F, 0.0F);
      geo.quad(baseRel, this.tmpA.set(rDark, 0.0F, 0.0F), this.tmpB.set(0.0F, 0.0F, rDark), 0.02F, 0.06F, 0.16F, alpha * 0.62F);
      geo.end();
   }

   /** 线性 HDR 实景舞台几何渲染（HdrGeo 通道）。 */
   public void renderHdr(FxGeometry geo, FxFrame frame) {
      StellarisDirectorCamera cam = StellarisDirectorCamera.INSTANCE;
      if (!cam.isActive() || cam.stageFxAlpha() <= 0.01F) {
         return;
      }
      StellarisDirectorCamera.Stage stg = cam.stage();
      if (stg == StellarisDirectorCamera.Stage.REENTRY_RETURN) {
         return;
      }
      float fxAlpha = cam.stageFxAlpha();
      float p = cam.stageProgress();
      Vec3 casterFeet = resolveCasterFeet(cam, frame.partialTick);
      Vec3 domainCenter = cam.domainCenter();

      // ─── 1. Shot 0 ~ Shot 1a 初期：施法者脚下双层精密星金×冰青天文定锚阵 ───
      float sealFade = (stg == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP)
         ? smoothstep(0.0F, 0.18F, p)
         : (stg == StellarisDirectorCamera.Stage.SHOT1A_OVERLOOK ? (1.0F - smoothstep(0.15F, 0.95F, p)) : 0.0F);
      if (sealFade > 0.015F) {
         float unfold = (stg == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP)
            ? (1.0F - (float)Math.pow(1.0F - smoothstep(0.0F, 0.48F, p), 2.4))
            : 1.0F;
         float a = sealFade * fxAlpha;
         Vector3f feetRel = frame.rel(casterFeet.add(0.0, 0.09, 0.0));
         float spin = frame.time * 0.65F;

         // 内环：切伦科夫冰青 72 细刻度游标环
         float rIn = Mth.lerp(unfold, 0.85F, 1.92F);
         geo.begin(FxGeometry.Style.RING, 2.35F * a, 0.30F, 0.91F, 0.026F, 72.0F, 0.58F);
         geo.quad(feetRel, this.tmpA.set(rIn * Mth.cos(spin), 0.0F, rIn * Mth.sin(spin)),
            this.tmpB.set(-rIn * Mth.sin(spin), 0.0F, rIn * Mth.cos(spin)),
            0.14F, 0.92F, 1.00F, a * 0.92F);
         geo.end();

         // 外环：天文星金 12 宫主刻度精密星盘环
         float rOut = Mth.lerp(unfold, 1.25F, 3.15F);
         geo.begin(FxGeometry.Style.RING, 2.15F * a, 0.30F, 0.93F, 0.020F, 12.0F, 0.72F);
         geo.quad(feetRel, this.tmpA.set(rOut * Mth.cos(-spin * 0.7F), 0.0F, rOut * Mth.sin(-spin * 0.7F)),
            this.tmpB.set(-rOut * Mth.sin(-spin * 0.7F), 0.0F, rOut * Mth.cos(-spin * 0.7F)),
            0.98F, 0.82F, 0.46F, a * 0.84F);
         geo.end();

         // 立体悬浮微游标环（环绕施法者腰际随浑天仪上升）
         float haloY = (stg == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP) ? Mth.lerp(p, 0.55F, 2.35F) : 2.85F;
         Vector3f haloRel = frame.rel(casterFeet.add(0.0, haloY, 0.0));
         Vector3f axis = this.tmpC.set(0.14F * Mth.sin(frame.time * 1.4F), 0.98F, 0.14F * Mth.cos(frame.time * 1.4F)).normalize();
         geo.begin(FxGeometry.Style.RIBBON, 2.25F * a, 0.45F, 5.2F, 48.0F, 0.12F, 0.42F);
         geo.torus(haloRel, axis, 1.48F * (0.65F + 0.35F * unfold), 0.022F, 48, 4, frame.time * 1.15F, 0.24F, 0.94F, 1.00F, a * 0.85F);
         geo.end();
      }

      // ─── 2. Shot 0 尾段 ~ Shot 1b：垂直冲霄螺旋引流光柱 × 12 枚自旋蓝宝石棱晶星锚 ───
      float pillarAlpha = switch (stg) {
         case SHOT0_CLOSEUP -> smoothstep(0.32F, 0.92F, p) * 0.72F;
         case SHOT1A_OVERLOOK -> 0.88F;
         case SHOT1B_ASCENT -> 1.00F;
         default -> 0.0F;
      };
      pillarAlpha *= fxAlpha;
      if (pillarAlpha > 0.02F) {
         Vec3 axisBase = (stg == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP) ? casterFeet : domainCenter;
         float maxH = cam.enclosedSpace()
            ? Math.max(8.0F, cam.ceilingClearance() - 0.8F)
            : Math.min(118.0F, cam.cloudBaseRelY() + 36.0F);
         float curH = (stg == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP)
            ? maxH * Mth.lerp(smoothstep(0.32F, 1.0F, p), 0.15F, 0.55F)
            : maxH;
         float coreR = (stg == StellarisDirectorCamera.Stage.SHOT1B_ASCENT) ? 1.55F : 0.95F;

         Vector3f botRel = frame.rel(axisBase.add(0.0, 0.15, 0.0));
         Vector3f topRel = frame.rel(axisBase.add(0.0, curH, 0.0));

         // 中央高对比冰青×星白贯天引流光柱
         geo.begin(FxGeometry.Style.PLASMA_BEAM, 2.45F * pillarAlpha, 0.85F, 1.6F, -6.4F, 0.0F, p);
         geo.cylinder(botRel, topRel, coreR, coreR * 1.42F, 16, frame.time * 1.85F, 0.16F, 0.88F, 1.00F, pillarAlpha * 0.76F);
         geo.end();

         // 12 枚沿冲天轴错落螺旋悬浮的蓝宝石棱晶星锚（提供极强的垂直冲云透视参照！）
         geo.begin(FxGeometry.Style.CRYSTAL_SHARD, 2.75F * pillarAlpha, 0.45F, 2.0F, 2.8F, 0.45F, 0.0F);
         long seed = cam.seed();
         for (int i = 0; i < ANCHOR_SHARDS; i++) {
            float frac = (i + 0.5F) / (float)ANCHOR_SHARDS;
            float y = 2.4F + frac * (curH - 3.5F);
            double ang = frac * Math.PI * 5.2 + frame.time * (1.1 + (i % 3) * 0.25) + (seed & 255L) * 0.02;
            double orbitR = (stg == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP ? 2.1 : 4.2) + (i % 3) * 0.85;
            double wx = axisBase.x + Math.cos(ang) * orbitR;
            double wy = axisBase.y + y;
            double wz = axisBase.z + Math.sin(ang) * orbitR;
            this.tmpA.set((float)(wx - frame.camera.x), (float)(wy - frame.camera.y), (float)(wz - frame.camera.z));
            this.tmpB.set(0.0F, 1.0F, 0.0F);
            this.tmpC.set((float)Math.cos(ang), 0.0F, (float)Math.sin(ang));
            this.tmpD.set((float)(-Math.sin(ang)), 0.0F, (float)Math.cos(ang));
            float sc = (stg == StellarisDirectorCamera.Stage.SHOT1B_ASCENT) ? 0.92F : 0.62F;
            boolean gold = (i % 4 == 0);
            geo.bladeShard(this.tmpA, this.tmpB, this.tmpC, this.tmpD,
               1.65F * sc, 0.78F * sc, 0.26F * sc, 0.14F * sc,
               gold ? 0.98F : 0.18F, gold ? 0.82F : 0.92F, gold ? 0.46F : 1.00F, pillarAlpha * 0.90F);
         }
         geo.end();
      }

      // ─── 3. Shot 1b：沿垂直冲云轴逐环掠过的三联切伦科夫破云激波环 ───
      if (stg == StellarisDirectorCamera.Stage.SHOT1B_ASCENT) {
         float ascentH = cam.enclosedSpace()
            ? Math.max(8.0F, cam.ceilingClearance() - 1.2F)
            : Math.min(82.0F, cam.cloudBaseRelY() + 14.0F);
         for (int k = 0; k < 3; k++) {
            float ringFrac = 0.26F + k * 0.28F;
            float distToCam = Math.abs(p - ringFrac);
            float burst = (float)Math.exp(-distToCam * distToCam * 18.0F);
            float ringA = (0.36F + 0.64F * burst) * fxAlpha * (1.0F - smoothstep(0.88F, 1.0F, p));
            if (ringA <= 0.02F) {
               continue;
            }
            float y = Mth.lerp(ringFrac, 10.0F, ascentH);
            float rad = (5.8F + k * 3.4F) * (0.85F + 0.45F * smoothstep(ringFrac - 0.16F, ringFrac + 0.16F, p));
            Vector3f centerRel = frame.rel(domainCenter.add(0.0, y, 0.0));
            this.tmpE.set(0.0F, 1.0F, 0.0F);
            geo.begin(FxGeometry.Style.RIBBON, 3.6F * ringA, 0.4F, 4.4F, 48.0F, 0.0F, 0.55F);
            geo.torus(centerRel, this.tmpE, rad, 0.16F + 0.08F * burst, 48, 5, frame.time * (k % 2 == 0 ? 1.8F : -1.8F),
               k == 2 ? 0.88F : 0.18F, 0.96F, 1.00F, ringA * 0.94F);
            geo.end();

            geo.begin(FxGeometry.Style.RING, 3.1F * ringA, 0.35F, 0.88F, 0.032F, 0.0F, 0.0F);
            geo.quad(centerRel, this.tmpA.set(rad * 1.45F, 0.0F, 0.0F), this.tmpB.set(0.0F, 0.0F, rad * 1.45F),
               0.28F, 0.94F, 1.00F, ringA * 0.78F);
            geo.end();
         }
      }
   }

   private static Vec3 resolveCasterFeet(StellarisDirectorCamera cam, float partialTick) {
      Minecraft mc = Minecraft.getInstance();
      ClientLevel level = mc.level;
      if (level != null && cam.targetCasterId() >= 0) {
         Entity e = level.getEntity(cam.targetCasterId());
         if (e != null && !e.isRemoved()) {
            return new Vec3(
               Mth.lerp(partialTick, e.xo, e.getX()),
               Mth.lerp(partialTick, e.yo, e.getY()),
               Mth.lerp(partialTick, e.zo, e.getZ())
            );
         }
      }
      if (mc.player != null) {
         return new Vec3(
            Mth.lerp(partialTick, mc.player.xo, mc.player.getX()),
            Mth.lerp(partialTick, mc.player.yo, mc.player.getY()),
            Mth.lerp(partialTick, mc.player.zo, mc.player.getZ())
         );
      }
      return cam.domainCenter();
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
