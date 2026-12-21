package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.judgement;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.PhantomJudgementPattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.FxMath;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import static QWQ.QingYi.annihilationbladeex.annihilation_blade.render.judgement.TerminusJudgementPrimitives.*;

/**
 * 湮灭之刃 SE 5「幻影审判·千刃星流」零 GC 动态 3D 构网调度器。
 * <p>
 * 按深度/材质策略维护 3 组动态 VBO（{@code bladeVbo} / {@code sigilVbo} / {@code flowVbo}），
 * 并在丝带构建阶段采用 Barry-Goldman 向心 Catmull-Rom（{@code alpha=0.5}）4×~6× 子步插值，彻底消除 20Hz 折角。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusJudgementMeshBuilder {
   private static final int CAGE_START = PhantomJudgementPattern.CAGE_TICK;
   private static final int MAX_SMOOTH_PTS = 192;

   @Nullable private ByteBufferBuilder bladeMem;
   @Nullable private ByteBufferBuilder sigilMem;
   @Nullable private ByteBufferBuilder flowMem;
   @Nullable private BufferBuilder bladeBuilder;
   @Nullable private BufferBuilder sigilBuilder;
   @Nullable private BufferBuilder flowBuilder;

   @Nullable private VertexBuffer bladeVbo;
   @Nullable private VertexBuffer sigilVbo;
   @Nullable private VertexBuffer flowVbo;
   private int bladeVerts;
   private int sigilVerts;
   private int flowVerts;
   private boolean building;
   private boolean uploaded;

   private final float[] rawPts = new float[32 * 3];
   private final float[] smoothPts = new float[MAX_SMOOTH_PTS * 3];
   private final float[] smoothU = new float[MAX_SMOOTH_PTS];

   void beginFrame() {
      this.discardBuffers();
      this.bladeVerts = 0;
      this.sigilVerts = 0;
      this.flowVerts = 0;
      if (this.bladeMem == null) this.bladeMem = new ByteBufferBuilder(524288);
      if (this.sigilMem == null) this.sigilMem = new ByteBufferBuilder(262144);
      if (this.flowMem == null) this.flowMem = new ByteBufferBuilder(524288);
      this.bladeBuilder = new BufferBuilder(this.bladeMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.sigilBuilder = new BufferBuilder(this.sigilMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.flowBuilder = new BufferBuilder(this.flowMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.uploaded = false;
   }

   void buildAll(FxFrame frame, TerminusJudgementNode node, Vec3 casterPos, Vec3 recallPos, float ageF, float phase, float bp) {
      float overload = node.overloadFactor(ageF);
      float cancelDissolve = node.cancelDissolve(ageF);
      float globalFade = (node.cancelledAt >= 0 && !node.detonated) ? (1.0F - cancelDissolve) : 1.0F;
      if (globalFade <= 0.005F) {
         return;
      }

      if (node.cancelledAt < 0 && !node.detonated) {
         this.emitUnsheatheAndLocks(frame, node, casterPos, ageF, phase, bp);
      }

      this.emitShardsAndTrails(frame, node, ageF, phase, overload, cancelDissolve, globalFade, bp);
      this.emitSplitPulses(frame, node, phase, bp);

      if (node.cancelledAt < 0 && ageF >= CAGE_START - 4.0F && ageF < node.detonateAt + 5.0F) {
         this.emitCageFormations(frame, node, ageF, phase, overload, bp);
      }

      if (node.detonated) {
         float post = ageF - node.detonateAt;
         if (post >= 0.0F && post < 38.0F) {
            this.emitDetonationSlashNet(frame, node, post, phase, bp);
            this.emitBurstArcs(frame, node, post, phase, overload, bp);
            this.emitDetonationRingsAndStars(frame, node, post, ageF, phase, bp);
            this.emitDeathCrystals(frame, node, post, ageF, phase, bp);
            this.emitResidualScars(frame, node, post, ageF, phase, bp);
         }
         this.emitRecallAura(frame, node, recallPos, ageF, phase, bp);
      }
   }

   private void emitShardsAndTrails(
      FxFrame frame, TerminusJudgementNode node, float ageF,
      float phase, float overload, float cancelDissolve, float globalFade, float bp
   ) {
      for (int i = 0; i < node.shards.size(); i++) {
         TerminusJudgementNode.ShardUnit s = node.shards.get(i);
         if (!s.active) {
            continue;
         }
         if (!s.recalled) {
            float alpha = globalFade;
            if (s.recallStarted) {
               alpha *= 1.0F - FxMath.window(FxMath.window(ageF, s.recallAt, s.recallAt + s.recallDur), 0.80F, 1.0F);
            } else {
               alpha *= FxMath.easeOutCubic(FxMath.window(ageF, s.spawnTick, s.spawnTick + 2.0F));
            }
            if (alpha > 0.01F) {
               Vec3 posW = s.interpolatedPos(frame.partialTick);
               float rx = (float)(posW.x - frame.camera.x), ry = (float)(posW.y - frame.camera.y), rz = (float)(posW.z - frame.camera.z);
               float dist = (float)Math.sqrt(rx * rx + ry * ry + rz * rz);
               float nf = FxMath.window(dist, s.role == 0 && ageF < 9.0F ? 0.95F : 1.05F, 2.05F);
               if (nf > 0.01F) {
                  Vec3 dir = s.interpolatedDir(frame.partialTick);
                  float roll = s.rollPhase + ageF * s.rollSpeed * (1.0F + 1.8F * overload);
                  float splitFlash = 1.0F - FxMath.window(ageF - s.spawnTick, 0.0F, 4.5F);
                  if (s.fromRift) {
                     splitFlash = Math.max(splitFlash, 0.72F * (1.0F - FxMath.window(ageF - s.spawnTick, 0.0F, 7.0F)));
                  }
                  float stretch = s.recallStarted ? 1.24F : (1.0F + 0.14F * overload);
                  float speedGlow = s.recallStarted ? 1.0F : (0.55F + 0.45F * overload);
                  float a = alpha * nf;
                  if (s.role == 0) {
                     this.bladeVerts += emitMasterKatana(this.bladeBuilder, rx, ry, rz, dir, roll, s.lengthScale * stretch, phase, overload, bp, a, s.seed01, cancelDissolve, speedGlow, splitFlash);
                  } else if (s.role == 1) {
                     this.bladeVerts += emitSubCrystalBlade(this.bladeBuilder, rx, ry, rz, dir, roll, s.lengthScale * stretch, phase, overload, bp, a, s.seed01, cancelDissolve, speedGlow, splitFlash);
                  } else {
                     this.bladeVerts += emitTrackerNeedle(this.bladeBuilder, rx, ry, rz, dir, roll, s.lengthScale * stretch, phase, overload, bp, a, s.seed01, cancelDissolve, speedGlow, splitFlash);
                  }
               }
            }
         }
         if (s.trailCount >= 2) {
            float trailFade = globalFade * (s.role == 2 && !s.recallStarted ? 0.82F : 1.0F);
            if (s.recalled) {
               float since = ageF - (s.recallAt + s.recallDur);
               if (since >= 5.0F) {
                  continue;
               }
               trailFade *= 1.0F - FxMath.window(since, 0.0F, 5.0F);
            }
            if (trailFade > 0.01F) {
               this.emitSmoothTrail(frame, node, s, phase, overload, bp, trailFade);
            }
         }
      }
   }

   private void emitSmoothTrail(
      FxFrame frame, TerminusJudgementNode node, TerminusJudgementNode.ShardUnit s,
      float phase, float overload, float bp, float trailFade
   ) {
      int rawCount = 0;
      if (!s.recalled) {
         Vec3 head = s.interpolatedPos(frame.partialTick);
         this.rawPts[0] = (float)(head.x - frame.camera.x);
         this.rawPts[1] = (float)(head.y - frame.camera.y);
         this.rawPts[2] = (float)(head.z - frame.camera.z);
         rawCount = 1;
      }
      int maxLen = s.recallStarted ? (s.role == 0 ? 12 : (s.role == 1 ? 9 : 7))
         : (s.role == 0 ? 12 : (s.role == 1 ? 9 : 7));
      int limit = Math.min(s.trailCount, maxLen);
      for (int i = 0; i < limit; i++) {
         Vec3 p = s.trailAt(i);
         float px = (float)(p.x - frame.camera.x), py = (float)(p.y - frame.camera.y), pz = (float)(p.z - frame.camera.z);
         if (rawCount > 0) {
            float dx = px - this.rawPts[(rawCount - 1) * 3], dy = py - this.rawPts[(rawCount - 1) * 3 + 1], dz = pz - this.rawPts[(rawCount - 1) * 3 + 2];
            if (dx * dx + dy * dy + dz * dz < 1.0E-4F) {
               continue;
            }
         }
         int o = rawCount * 3;
         this.rawPts[o] = px; this.rawPts[o + 1] = py; this.rawPts[o + 2] = pz;
         rawCount++;
      }
      if (rawCount < 2) {
         return;
      }

      int sCount = 0;
      for (int i = 0; i < rawCount - 1; i++) {
         int i0 = Math.max(0, i - 1), i1 = i, i2 = i + 1, i3 = Math.min(rawCount - 1, i + 2);
         float x0 = this.rawPts[i0 * 3], y0 = this.rawPts[i0 * 3 + 1], z0 = this.rawPts[i0 * 3 + 2];
         float x1 = this.rawPts[i1 * 3], y1 = this.rawPts[i1 * 3 + 1], z1 = this.rawPts[i1 * 3 + 2];
         float x2 = this.rawPts[i2 * 3], y2 = this.rawPts[i2 * 3 + 1], z2 = this.rawPts[i2 * 3 + 2];
         float x3 = this.rawPts[i3 * 3], y3 = this.rawPts[i3 * 3 + 1], z3 = this.rawPts[i3 * 3 + 2];

         int sub = 4;
         if (i > 0) {
            float ax = x1 - x0, ay = y1 - y0, az = z1 - z0, bx = x2 - x1, by = y2 - y1, bz = z2 - z1;
            float la = (float)Math.sqrt(ax * ax + ay * ay + az * az), lb = (float)Math.sqrt(bx * bx + by * by + bz * bz);
            if (la > 1.0E-4F && lb > 1.0E-4F && (ax * bx + ay * by + az * bz) / (la * lb) < 0.88F) {
               sub = 6;
            }
         }
         float t0 = 0.0F;
         float t1 = t0 + (float)Math.pow(Math.max(1.0E-4F, dist3(x0, y0, z0, x1, y1, z1)), 0.5);
         float t2 = t1 + (float)Math.pow(Math.max(1.0E-4F, dist3(x1, y1, z1, x2, y2, z2)), 0.5);
         float t3 = t2 + (float)Math.pow(Math.max(1.0E-4F, dist3(x2, y2, z2, x3, y3, z3)), 0.5);
         int steps = (i == rawCount - 2) ? sub : sub - 1;
         for (int k = 0; k <= steps && sCount < MAX_SMOOTH_PTS; k++) {
            float frac = (float)k / sub;
            float t = t1 + (t2 - t1) * frac;
            float a1x = lerpT(x0, x1, t0, t1, t), a1y = lerpT(y0, y1, t0, t1, t), a1z = lerpT(z0, z1, t0, t1, t);
            float a2x = lerpT(x1, x2, t1, t2, t), a2y = lerpT(y1, y2, t1, t2, t), a2z = lerpT(z1, z2, t1, t2, t);
            float a3x = lerpT(x2, x3, t2, t3, t), a3y = lerpT(y2, y3, t2, t3, t), a3z = lerpT(z2, z3, t2, t3, t);
            float b1x = lerpT(a1x, a2x, t0, t2, t), b1y = lerpT(a1y, a2y, t0, t2, t), b1z = lerpT(a1z, a2z, t0, t2, t);
            float b2x = lerpT(a2x, a3x, t1, t3, t), b2y = lerpT(a2y, a3y, t1, t3, t), b2z = lerpT(a2z, a3z, t1, t3, t);
            int o = sCount * 3;
            this.smoothPts[o] = lerpT(b1x, b2x, t1, t2, t);
            this.smoothPts[o + 1] = lerpT(b1y, b2y, t1, t2, t);
            this.smoothPts[o + 2] = lerpT(b1z, b2z, t1, t2, t);
            this.smoothU[sCount] = (i + frac) / (rawCount - 1);
            sCount++;
         }
      }
      if (sCount < 2) {
         return;
      }

      float baseW = (s.role == 0 ? 0.108F : (s.role == 1 ? 0.074F : 0.050F)) * node.scale * (s.recallStarted ? 1.15F : 1.0F);
      float tierTint = s.role == 0 ? 0.06F : (s.role == 1 ? 0.36F : (s.seed01 > 0.45F ? 0.90F : 0.72F));
      int cr = toByte(phase), cg = toByte(overload), cb = toByte(bp);
      int uv1x = packUv1(0, s.seed01), uv1y = packU14(1.0F), uv2x = packU14(tierTint), uv2y = packU14(s.fromRift ? 1.0F : 0.0F);

      float prevLx = 0, prevLy = 0, prevLz = 0, prevRx = 0, prevRy = 0, prevRz = 0, prevU = 0;
      int prevA = 0;
      for (int i = 0; i < sCount; i++) {
         int o = i * 3;
         float px = this.smoothPts[o], py = this.smoothPts[o + 1], pz = this.smoothPts[o + 2];
         float tx, ty, tz;
         if (i == 0) {
            tx = this.smoothPts[3] - px; ty = this.smoothPts[4] - py; tz = this.smoothPts[5] - pz;
         } else if (i == sCount - 1) {
            tx = px - this.smoothPts[o - 3]; ty = py - this.smoothPts[o - 2]; tz = pz - this.smoothPts[o - 1];
         } else {
            tx = this.smoothPts[o + 3] - this.smoothPts[o - 3]; ty = this.smoothPts[o + 4] - this.smoothPts[o - 2]; tz = this.smoothPts[o + 5] - this.smoothPts[o - 1];
         }
         float sx = ty * (-pz) - tz * (-py), sy = tz * (-px) - tx * (-pz), sz = tx * (-py) - ty * (-px);
         float sl2 = sx * sx + sy * sy + sz * sz;
         if (sl2 < 1.0E-8F) {
            sx = frame.up.x; sy = frame.up.y; sz = frame.up.z;
         } else {
            float inv = 1.0F / (float)Math.sqrt(sl2);
            sx *= inv; sy *= inv; sz *= inv;
         }
         float u = this.smoothU[i];
         float htRaw = Math.min(1.0F, u / 0.12F);
         float headTaper = htRaw * htRaw * (3.0F - 2.0F * htRaw);
         float widthTaper = (float)Math.pow(1.0F - u, 1.35F);
         float hw = baseW * headTaper * (0.06F + 0.94F * widthTaper);
         // 避免与片元着色器双重幂次衰减（旧版 (1-u)^4.4 导致刚离刃即淡出）：此处仅传全局可见度，衰减曲线由着色器统一精确控制
         int ca = toByte(trailFade * FxMath.window((float)Math.sqrt(px * px + py * py + pz * pz), 1.30F, 2.75F));
         float lx = px + sx * hw, ly = py + sy * hw, lz = pz + sz * hw;
         float rx = px - sx * hw, ry = py - sy * hw, rz = pz - sz * hw;
         if (i > 0 && (prevA > 2 || ca > 2)) {
            emitTriAlpha3(this.flowBuilder, prevLx, prevLy, prevLz, prevU, 0.0F, prevA, prevRx, prevRy, prevRz, prevU, 1.0F, prevA, rx, ry, rz, u, 1.0F, ca,
               0.0F, 1.0F, 0.0F, cr, cg, cb, uv1x, uv1y, uv2x, uv2y);
            emitTriAlpha3(this.flowBuilder, prevLx, prevLy, prevLz, prevU, 0.0F, prevA, rx, ry, rz, u, 1.0F, ca, lx, ly, lz, u, 0.0F, ca,
               0.0F, 1.0F, 0.0F, cr, cg, cb, uv1x, uv1y, uv2x, uv2y);
            this.flowVerts += 6;
         }
         prevLx = lx; prevLy = ly; prevLz = lz; prevRx = rx; prevRy = ry; prevRz = rz; prevU = u; prevA = ca;
      }
   }

   private void emitUnsheatheAndLocks(FxFrame frame, TerminusJudgementNode node, Vec3 casterPos, float ageF, float phase, float bp) {
      Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
      if (ageF < 10.5F) {
         float p = FxMath.window(ageF, 0.0F, 10.5F);
         float ease = FxMath.easeOutCubic(p);
         float fade = (1.0F - p) * (1.0F - p * 0.35F);
         Vec3 cc = casterPos.add(0.0, -0.35 * node.scale, 0.0);
         float r1 = (0.95F + 3.2F * ease) * node.scale, r2 = (0.65F + 2.2F * ease) * node.scale;
         for (int i = 0; i < 3; i++) {
            float a0 = i * (FxMath.TAU / 3.0F) + ageF * 0.14F + node.seedFloat;
            this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, cc, up, r1, 0.12F * node.scale, 0.032F * node.scale, a0, a0 + 1.42F, 12, phase, 0.35F, bp, fade * 0.88F, 0.12F * i, 0.75F);
            this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, cc, up, r2, 0.075F * node.scale, 0.020F * node.scale, -a0 + 0.5F, -a0 + 1.65F, 10, phase, 0.45F, bp, fade * 0.76F, 0.55F + 0.11F * i, 0.0F);
         }
      }
      float presence = 1.0F - FxMath.window(ageF, 10.5F, 15.5F);
      if (presence > 0.01F) {
         for (int i = 0; i < node.targets.size(); i++) {
            TerminusJudgementNode.TargetAnchor t = node.targets.get(i);
            float e = ageF - t.lockAt;
            if (e < 0.0F) continue;
            float reveal = FxMath.easeOutCubic(FxMath.window(e, 0.0F, 1.3F));
            Vec3 to = t.top().add(0.0, 0.38 * node.scale, 0.0);
            float al = presence * (0.32F + 0.68F * (1.0F - FxMath.window(e, 1.6F, 6.0F)));
            this.flowVerts += emitSlashString(this.flowBuilder, frame, casterPos.lerp(to, 0.18), to, reveal, 0.016F * node.scale, false, 0.08F, phase, 0.25F, bp, al, (i * 0.17F) % 1.0F);
         }
      }
      float markFade = 1.0F - FxMath.window(ageF, node.detonateAt - 4.0F, node.detonateAt);
      if (markFade > 0.01F) {
         for (int i = 0; i < node.targets.size(); i++) {
            TerminusJudgementNode.TargetAnchor t = node.targets.get(i);
            float e = ageF - t.lockAt;
            if (e < 0.0F) continue;
            float shrink = FxMath.easeOutCubic(FxMath.window(e, 0.0F, 3.6F));
            float r = Math.max(0.78F, t.height * 0.62F) * (1.58F - 0.66F * shrink) * node.scale;
            float spin = ageF * 0.16F + t.lockAt;
            float al = markFade * (0.48F + 0.52F * (1.0F - FxMath.window(e, 3.5F, 9.0F)));
            Vector3f toCam = new Vector3f((float)(frame.camera.x - t.center.x), (float)(frame.camera.y - t.center.y), (float)(frame.camera.z - t.center.z));
            if (toCam.lengthSquared() < 1.0E-4F) toCam.set(0.0F, 0.0F, 1.0F); else toCam.normalize();
            for (int k = 0; k < 3; k++) {
               float a0 = spin + k * (FxMath.TAU / 3.0F);
               this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, t.center, toCam, r, 0.082F * node.scale, 0.024F * node.scale, a0, a0 + 0.96F, 8, phase, 0.38F, bp, al * 0.96F, 0.2F * k, 0.0F);
            }
            float pulse = 0.88F + 0.12F * Mth.sin(ageF * 0.55F + t.lockAt);
            this.flowVerts += emitPinStar(this.flowBuilder, frame, t.top().add(0.0, 0.66 * node.scale, 0.0), 0.36F * node.scale * pulse, 0.0F, 0.05F, phase, 0.4F, bp, FxMath.easeOutCubic(FxMath.window(e, 0.0F, 1.4F)) * markFade);
         }
      }
   }

   private void emitCageFormations(FxFrame frame, TerminusJudgementNode node, float ageF, float phase, float overload, float bp) {
      float cageIn = FxMath.easeOutCubic(FxMath.window(ageF, CAGE_START - 4.0F, CAGE_START + 2.0F));
      float cageOut = node.detonated ? (1.0F - FxMath.window(ageF, node.detonateAt, node.detonateAt + 5.0F)) : 1.0F;
      float alpha = cageIn * cageOut;
      if (alpha <= 0.01F) return;

      Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
      for (int ti = 0; ti < node.targets.size(); ti++) {
         TerminusJudgementNode.TargetAnchor t = node.targets.get(ti);
         float r0 = (float)PhantomJudgementPattern.cageRadius(t.width, t.height, 0, node.scale) * (1.0F - 0.38F * overload);
         this.flowVerts += emitGroundPool(this.flowBuilder, frame, t.feet.add(0.0, 0.035, 0.0), r0 * 1.42F * cageIn, phase, overload, bp, alpha, (float)(t.yawOffset * 0.16));
         Vec3 foot = t.feet.add(0.0, 0.075, 0.0);
         float rot = ageF * (0.055F + 0.12F * overload) + (float)t.yawOffset;
         for (int k = 0; k < 3; k++) {
            float a0 = rot + k * (FxMath.TAU / 3.0F);
            this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, foot, up, r0 * 1.12F * cageIn, 0.155F * node.scale, 0.042F * node.scale, a0, a0 + 1.56F, 12, phase, overload, bp, alpha * 0.96F, k * 0.31F, 0.85F);
            this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, foot, up, r0 * 0.62F * cageIn, 0.084F * node.scale, 0.024F * node.scale, -a0 + 0.4F, -a0 + 1.72F, 10, phase, overload, bp, alpha * 0.92F, 0.5F + k * 0.23F, 0.0F);
         }
         float hexR = r0 * 1.02F * cageIn;
         this.sigilVerts += emitBeveledTriangle(this.sigilBuilder, frame, foot, hexR, rot, 0.068F * node.scale, 0.032F * node.scale, phase, overload, bp, alpha * 0.95F, 0.18F);
         this.sigilVerts += emitBeveledTriangle(this.sigilBuilder, frame, foot, hexR, rot + (float)(Math.PI / 3.0), 0.068F * node.scale, 0.032F * node.scale, phase, overload, bp, alpha * 0.95F, 0.62F);

         double cy = Math.cos(t.yawOffset), sy = Math.sin(t.yawOffset);
         for (int layer = 0; layer < 3; layer++) {
            float r = (float)PhantomJudgementPattern.cageRadius(t.width, t.height, layer, node.scale) * (1.0F - 0.45F * overload);
            double tilt = layer == 0 ? 0.14 : (layer == 1 ? 0.74 : -0.74);
            Vector3f normal = new Vector3f((float)(Math.sin(tilt) * sy), (float)Math.cos(tilt), (float)(-Math.sin(tilt) * cy)).normalize();
            float spin = ageF * (layer == 1 ? -0.11F : 0.095F) * (1.0F + 1.35F * overload) + layer * 1.9F;
            float w = (0.084F + 0.038F * overload) * node.scale, h = (0.026F + 0.014F * overload) * node.scale;
            this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, t.center, normal, r, w, h, spin, spin + 2.48F, 14, phase, overload, bp, alpha * (0.82F + 0.18F * overload), layer * 0.29F, layer == 0 ? 0.55F : 0.0F);
            this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, t.center, normal, r, w * 0.86F, h * 0.86F, spin + 3.18F, spin + 5.05F, 12, phase, overload, bp, alpha * (0.76F + 0.22F * overload), 0.52F + layer * 0.19F, 0.0F);
         }
      }
      if (overload > 0.02F && !node.detonated) {
         int step = Math.max(1, node.shards.size() / 36);
         for (int i = 0; i < node.shards.size(); i += step) {
            TerminusJudgementNode.ShardUnit s = node.shards.get(i);
            if (!s.active) continue;
            TerminusJudgementNode.TargetAnchor t = node.targets.get(s.targetIdx % node.targets.size());
            this.flowVerts += emitSlashString(this.flowBuilder, frame, s.interpolatedPos(frame.partialTick), t.center, 1.0F, (0.010F + 0.016F * overload) * node.scale, false, s.role == 0 ? 0.34F : 0.05F, phase, overload, bp, overload * 0.78F, s.seed01);
         }
      }
   }

   private void emitDetonationSlashNet(FxFrame frame, TerminusJudgementNode node, float post, float phase, float bp) {
      this.emitSlashList(frame, node.scale, node.slashStrings, post, 19.0F, 8.0F, phase, bp);
      this.emitSlashList(frame, node.scale, node.echoStrings, post, 15.5F, 5.5F, phase, bp);
      if (post < 10.5F) {
         for (int i = 0; i < node.resonanceChords.size(); i++) {
            TerminusJudgementNode.ResonanceChord rc = node.resonanceChords.get(i);
            float t = post - rc.delay();
            if (t < 0.0F || t >= 8.0F) continue;
            float fade = 1.0F - FxMath.window(t, 2.4F, 8.0F);
            this.flowVerts += emitSlashString(this.flowBuilder, frame, rc.a(), rc.b(), FxMath.easeOutCubic(FxMath.window(t, 0.0F, 1.4F)), 0.026F * node.scale * fade, false, rc.tint01(), phase, 0.45F, bp, fade * 0.85F, rc.seed01());
         }
      }
   }

   private void emitSlashList(FxFrame frame, float scale, List<TerminusJudgementNode.SlashString> list, float post, float maxLife, float fadeStart, float phase, float bp) {
      for (int i = 0; i < list.size(); i++) {
         TerminusJudgementNode.SlashString line = list.get(i);
         float t = post - line.delay();
         if (t < 0.0F || t >= maxLife) continue;
         float fade = 1.0F - FxMath.easeInCubic(FxMath.window(t, fadeStart, maxLife));
         if (fade <= 0.01F) continue;
         float hw = (line.major() ? 0.135F : 0.017F) * line.weight() * scale * (0.45F + 0.55F * fade);
         this.flowVerts += emitSlashString(this.flowBuilder, frame, line.a(), line.b(), FxMath.easeOutCubic(FxMath.window(t, 0.0F, line.major() ? 1.3F : 1.0F)), hw, line.major(), line.tint01(), phase, 0.65F, bp, fade * 0.92F, line.seed01());
      }
   }

   private void emitBurstArcs(FxFrame frame, TerminusJudgementNode node, float post, float phase, float overload, float bp) {
      int segs = 26;
      for (int i = 0; i < node.burstArcs.size(); i++) {
         TerminusJudgementNode.BurstArc arc = node.burstArcs.get(i);
         float t = post - arc.delay();
         if (t < 0.0F || t >= arc.duration()) continue;
         float p = t / arc.duration();
         float head = FxMath.easeOutCubic(FxMath.window(p, 0.0F, 0.34F));
         float tail = FxMath.easeInCubic(FxMath.window(p, 0.28F, 0.95F));
         float fade = 1.0F - FxMath.window(p, 0.58F, 1.0F);
         if (fade <= 0.01F || head <= tail + 0.02F) continue;
         float cx = (float)(arc.center().x - frame.camera.x), cy = (float)(arc.center().y - frame.camera.y), cz = (float)(arc.center().z - frame.camera.z);
         float nf = FxMath.window((float)Math.sqrt(cx * cx + cy * cy + cz * cz), 1.85F, 3.45F);
         if (nf <= 0.01F) continue;
         int cr = toByte(phase), cg = toByte(overload), cb = toByte(bp), ca = toByte(fade * nf);
         int uv1x = packUv1(2, arc.seed01()), uv1y = packU14(head), uv2x = packU14(arc.tint01()), uv2y = packU14(tail);
         Vector3f uAx = arc.u(), vAx = arc.v();
         float nx = uAx.y * vAx.z - uAx.z * vAx.y, ny = uAx.z * vAx.x - uAx.x * vAx.z, nz = uAx.x * vAx.y - uAx.y * vAx.x;
         float span = arc.endAng() - arc.startAng();
         for (int s = 0; s < segs; s++) {
            float u0 = (float)s / segs, u1 = (float)(s + 1) / segs;
            float a0 = arc.startAng() + span * u0, a1 = arc.startAng() + span * u1;
            float d0x = uAx.x * Mth.cos(a0) + vAx.x * Mth.sin(a0), d0y = uAx.y * Mth.cos(a0) + vAx.y * Mth.sin(a0), d0z = uAx.z * Mth.cos(a0) + vAx.z * Mth.sin(a0);
            float d1x = uAx.x * Mth.cos(a1) + vAx.x * Mth.sin(a1), d1y = uAx.y * Mth.cos(a1) + vAx.y * Mth.sin(a1), d1z = uAx.z * Mth.cos(a1) + vAx.z * Mth.sin(a1);
            emitQuad(this.flowBuilder, cx + d0x * arc.innerR(), cy + d0y * arc.innerR(), cz + d0z * arc.innerR(),
               cx + d0x * arc.outerR(), cy + d0y * arc.outerR(), cz + d0z * arc.outerR(),
               cx + d1x * arc.outerR(), cy + d1y * arc.outerR(), cz + d1z * arc.outerR(),
               cx + d1x * arc.innerR(), cy + d1y * arc.innerR(), cz + d1z * arc.innerR(),
               u0, 0.0F, u0, 1.0F, u1, 1.0F, u1, 0.0F, nx, ny, nz, cr, cg, cb, ca, uv1x, uv1y, uv2x, uv2y);
            this.flowVerts += 6;
         }
      }
   }

   private void emitDetonationRingsAndStars(FxFrame frame, TerminusJudgementNode node, float post, float ageF, float phase, float bp) {
      int limit = Math.min(node.targets.size(), 12);
      if (post < 14.0F) {
         Vector3f n1 = new Vector3f(0.28F, 0.94F, 0.18F).normalize(), n2 = new Vector3f(-0.34F, 0.91F, -0.22F).normalize();
         float p = post / 14.0F, ease = FxMath.easeOutCubic(p), fade = (1.0F - p) * (1.0F - p * 0.4F);
         for (int i = 0; i < limit; i++) {
            TerminusJudgementNode.TargetAnchor t = node.targets.get(i);
            float baseR = (float)PhantomJudgementPattern.cageRadius(t.width, t.height, 1, node.scale);
            for (int k = 0; k < 2; k++) {
               float a0 = ageF * 0.14F + i + k * (float)Math.PI;
               this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, t.center, n1, baseR * (0.48F + 2.25F * ease), (0.11F - 0.05F * p) * node.scale, 0.024F * node.scale, a0, a0 + 2.15F, 12, phase, 0.85F, bp, fade * 0.86F, k * 0.4F, 0.0F);
               this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, t.center, n2, baseR * (0.38F + 1.72F * ease), (0.08F - 0.03F * p) * node.scale, 0.018F * node.scale, -a0 + 0.6F, -a0 + 2.45F, 10, phase, 0.72F, bp, fade * 0.74F, 0.5F + k * 0.3F, 0.0F);
            }
         }
      }
      if (post < 7.2F) {
         float k = 1.0F - post / 7.2F;
         for (int i = 0; i < limit; i++) {
            TerminusJudgementNode.TargetAnchor t = node.targets.get(i);
            float sz = Math.max(1.85F, t.height * 1.45F) * node.scale * (0.72F + 0.68F * (1.0F - k));
            this.flowVerts += emitPinStar(this.flowBuilder, frame, t.center, sz, 0.0F, 0.12F, phase, 0.95F, bp, k * k * 0.96F);
            this.flowVerts += emitPinStar(this.flowBuilder, frame, t.center, sz * 0.72F, 0.52F + i * 0.3F, 0.86F, phase, 0.90F, bp, k * k * 0.82F);
         }
      }
      float snap = post - TerminusJudgementNode.SECOND_WAVE_TICK;
      if (snap >= 0.0F && snap < 5.0F) {
         float k = 1.0F - snap / 5.0F;
         for (int i = 0; i < limit; i++) {
            TerminusJudgementNode.TargetAnchor t = node.targets.get(i);
            float sz = Math.max(1.45F, t.height * 1.15F) * node.scale * (0.62F + 0.58F * (1.0F - k));
            this.flowVerts += emitPinStar(this.flowBuilder, frame, t.center, sz, 0.35F, 0.34F, phase, 0.92F, bp, k * k * 0.92F);
         }
      }
   }

   private void emitDeathCrystals(FxFrame frame, TerminusJudgementNode node, float post, float ageF, float phase, float bp) {
      if (node.deathCrystals.isEmpty() || post < 0.8F || post >= 35.5F) return;
      float dissolve = FxMath.window(post, 19.5F, 34.5F);
      for (int i = 0; i < node.deathCrystals.size(); i++) {
         TerminusJudgementNode.DeathCrystal c = node.deathCrystals.get(i);
         if (post < c.delayTick) continue;
         float lifeR = (float)c.life / c.maxLife;
         float alpha = FxMath.easeOutCubic(FxMath.window(post - c.delayTick, 0.0F, 1.5F)) * (float)Math.pow(lifeR, 0.65F);
         if (alpha <= 0.01F) continue;
         Vec3 p = c.position(frame.partialTick);
         float rx = (float)(p.x - frame.camera.x), ry = (float)(p.y - frame.camera.y), rz = (float)(p.z - frame.camera.z);
         float nf = FxMath.window((float)Math.sqrt(rx * rx + ry * ry + rz * rz), 0.95F, 2.0F);
         if (nf <= 0.01F) continue;
         float spin = c.phase + ageF * c.spinSpeed, pitch = c.phase * 0.7F + ageF * c.spinSpeed * 0.65F;
         Vec3 dir = new Vec3(Math.cos(spin) * Math.cos(pitch), Math.sin(pitch), Math.sin(spin) * Math.cos(pitch)).normalize();
         float sz = c.size * (0.65F + 0.35F * lifeR);
         this.bladeVerts += c.role == 1
            ? emitSubCrystalBlade(this.bladeBuilder, rx, ry, rz, dir, spin, sz, phase, 0.35F, bp, alpha * nf, c.seed01, dissolve, 0.55F, 0.15F)
            : emitTrackerNeedle(this.bladeBuilder, rx, ry, rz, dir, spin, sz, phase, 0.35F, bp, alpha * nf, c.seed01, dissolve, 0.55F, 0.25F);
      }
   }

   private void emitResidualScars(FxFrame frame, TerminusJudgementNode node, float post, float ageF, float phase, float bp) {
      if (post < 3.0F || post >= 35.0F) return;
      int limit = Math.min(node.targets.size(), 14);
      float slitOpen = FxMath.easeOutCubic(FxMath.window(post, 3.0F, 7.0F)) * (1.0F - FxMath.easeInCubic(FxMath.window(post, 19.0F, 35.0F)));
      if (slitOpen > 0.01F) {
         for (int i = 0; i < limit; i++) {
            TerminusJudgementNode.TargetAnchor t = node.targets.get(i);
            float halfH = Math.max(1.25F, t.height * 0.88F) * node.scale;
            float tx = (float)Math.cos(t.yawOffset) * halfH * 0.22F, tz = (float)Math.sin(t.yawOffset) * halfH * 0.22F;
            this.flowVerts += emitVerticalScar(this.flowBuilder, frame, t.center.add(-tx, -halfH, -tz), t.center.add(tx, halfH, tz), (0.22F + 0.12F * slitOpen) * node.scale, slitOpen, phase, bp, slitOpen * 0.92F, (i * 0.23F) % 1.0F);
         }
      }
      float runeFade = FxMath.easeOutCubic(FxMath.window(post, 2.0F, 5.0F)) * (1.0F - FxMath.easeInCubic(FxMath.window(post, 17.0F, 32.0F)));
      if (runeFade > 0.01F) {
         Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
         for (int i = 0; i < limit; i++) {
            TerminusJudgementNode.TargetAnchor t = node.targets.get(i);
            float r = (float)PhantomJudgementPattern.cageRadius(t.width, t.height, 0, node.scale) * (0.98F + 0.14F * (1.0F - runeFade));
            Vec3 foot = t.feet.add(0.0, 0.06, 0.0);
            for (int k = 0; k < 3; k++) {
               float a0 = (float)t.yawOffset + ageF * 0.025F + k * (FxMath.TAU / 3.0F);
               this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, foot, up, r, 0.075F * node.scale, 0.018F * node.scale, a0, a0 + 1.32F, 10, phase, 0.15F, bp, runeFade * 0.72F, k * 0.33F, 0.4F);
            }
         }
      }
   }

   private void emitSplitPulses(FxFrame frame, TerminusJudgementNode node, float phase, float bp) {
      for (int i = 0; i < node.splitPulses.size(); i++) {
         TerminusJudgementNode.SplitPulse p = node.splitPulses.get(i);
         float k = 1.0F - (p.age + frame.partialTick) / p.maxAge;
         if (k <= 0.0F) continue;
         this.flowVerts += emitPinStar(this.flowBuilder, frame, p.pos, p.size * (0.58F + 0.62F * (1.0F - k)), p.fromRift ? 0.45F : 0.0F, p.tint01, phase, 0.85F, bp, k * k * 0.92F);
      }
   }

   private void emitRecallAura(FxFrame frame, TerminusJudgementNode node, Vec3 recallPos, float ageF, float phase, float bp) {
      float t = ageF - (node.detonateAt + (PhantomJudgementPattern.RECALL_START_TICK - PhantomJudgementPattern.DETONATE_TICK) + 9);
      if (t < 0.0F || t > 15.0F) return;
      float env = FxMath.envelope(FxMath.window(t, 0.0F, 14.0F), 0.24F, 0.55F);
      float r = (0.98F - 0.58F * FxMath.easeInCubic(FxMath.window(t, 0.0F, 12.0F))) * node.scale;
      Vector3f toCam = new Vector3f((float)(frame.camera.x - recallPos.x), (float)(frame.camera.y - recallPos.y), (float)(frame.camera.z - recallPos.z));
      if (toCam.lengthSquared() < 1.0E-4F) return;
      toCam.normalize();
      for (int k = 0; k < 2; k++) {
         float a0 = -ageF * 0.28F + k * (float)Math.PI;
         this.sigilVerts += emitCrescentArc(this.sigilBuilder, frame, recallPos, toCam, r, 0.062F * node.scale, 0.016F * node.scale, a0, a0 + 2.05F, 10, phase, 0.72F, bp, env * 0.86F, k * 0.5F, 0.0F);
      }
      this.flowVerts += emitPinStar(this.flowBuilder, frame, recallPos, 0.62F * node.scale * (0.55F + 0.45F * env), 0.0F, 0.05F, phase, 0.90F, bp, env * 0.92F);
   }

   private void ensureUploaded() {
      if (this.uploaded) return;
      this.uploaded = true;
      if (this.building) {
         this.building = false;
         this.bladeVbo = uploadSingle(this.bladeBuilder, this.bladeVbo);
         this.sigilVbo = uploadSingle(this.sigilBuilder, this.sigilVbo);
         this.flowVbo = uploadSingle(this.flowBuilder, this.flowVbo);
         this.bladeBuilder = null;
         this.sigilBuilder = null;
         this.flowBuilder = null;
      }
   }

   boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureUploaded();
      boolean drew = false;
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      try {
         if (ctx.hasGeoDepth()) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
         } else {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
         }
         if (this.bladeVerts > 0 && TerminusShaders.judgementBladeBody != null && this.bladeVbo != null) drew |= drawVbo(this.bladeVbo, TerminusShaders.judgementBladeBody, frame, ctx);
         if (this.sigilVerts > 0 && TerminusShaders.judgementGeoBody != null && this.sigilVbo != null) drew |= drawVbo(this.sigilVbo, TerminusShaders.judgementGeoBody, frame, ctx);
         RenderSystem.depthMask(false);
         if (this.flowVerts > 0 && TerminusShaders.judgementGeoBody != null && this.flowVbo != null) drew |= drawVbo(this.flowVbo, TerminusShaders.judgementGeoBody, frame, ctx);
      } finally {
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.enableCull();
      }
      return drew;
   }

   boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureUploaded();
      boolean drew = false;
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      try {
         if (this.bladeVerts > 0 && TerminusShaders.judgementBladeHdr != null && this.bladeVbo != null) drew |= drawVbo(this.bladeVbo, TerminusShaders.judgementBladeHdr, frame, ctx);
         if (this.sigilVerts > 0 && TerminusShaders.judgementGeoHdr != null && this.sigilVbo != null) drew |= drawVbo(this.sigilVbo, TerminusShaders.judgementGeoHdr, frame, ctx);
         if (this.flowVerts > 0 && TerminusShaders.judgementGeoHdr != null && this.flowVbo != null) drew |= drawVbo(this.flowVbo, TerminusShaders.judgementGeoHdr, frame, ctx);
      } finally {
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.enableCull();
      }
      return drew;
   }

   boolean drawWarp(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureUploaded();
      if (this.flowVerts <= 0 || TerminusShaders.judgementGeoWarp == null || this.flowVbo == null) return false;
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      try {
         ShaderInstance shader = TerminusShaders.judgementGeoWarp;
         shader.setSampler("Sampler0", ctx.depthTex());
         shader.safeGetUniform("ModelViewMat").set(frame.view);
         shader.safeGetUniform("ProjMat").set(frame.projection);
         shader.safeGetUniform("InvProj").set(frame.inverseProjection);
         shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
         this.flowVbo.bind();
         shader.apply();
         try {
            this.flowVbo.draw();
            return true;
         } finally {
            shader.clear();
            VertexBuffer.unbind();
         }
      } finally {
         RenderSystem.enableCull();
      }
   }

   private static boolean drawVbo(VertexBuffer vbo, ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx) {
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
         return true;
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   @Nullable
   static VertexBuffer uploadSingle(@Nullable BufferBuilder bb, @Nullable VertexBuffer vbo) {
      if (bb == null) return vbo;
      MeshData rb = bb.build();
      if (rb == null) return vbo;
      if (vbo == null) vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      try {
         vbo.bind();
         vbo.upload(rb);
      } finally {
         VertexBuffer.unbind();
      }
      return vbo;
   }

   private void discardBuffers() {
      if (this.building) {
         this.building = false;
         discardSingle(this.bladeBuilder);
         discardSingle(this.sigilBuilder);
         discardSingle(this.flowBuilder);
         this.bladeBuilder = null;
         this.sigilBuilder = null;
         this.flowBuilder = null;
      }
   }

   static void discardSingle(@Nullable BufferBuilder bb) {
      if (bb == null) return;
      try {
         MeshData rb = bb.build();
         if (rb != null) rb.close();
      } catch (Throwable ignored) {
      }
   }

   void destroy() {
      this.discardBuffers();
      if (this.bladeVbo != null) { this.bladeVbo.close(); this.bladeVbo = null; }
      if (this.sigilVbo != null) { this.sigilVbo.close(); this.sigilVbo = null; }
      if (this.flowVbo != null) { this.flowVbo.close(); this.flowVbo = null; }
      if (this.bladeMem != null) { this.bladeMem.close(); this.bladeMem = null; }
      if (this.sigilMem != null) { this.sigilMem.close(); this.sigilMem = null; }
      if (this.flowMem != null) { this.flowMem.close(); this.flowMem = null; }
   }

   static int packUv1(int partId, float seed01) { return TerminusJudgementPrimitives.packUv1(partId, seed01); }
   static int packU14(float v) { return TerminusJudgementPrimitives.packU14(v); }
   static int toByte(float v) { return TerminusJudgementPrimitives.toByte(v); }

   private static float dist3(float x0, float y0, float z0, float x1, float y1, float z1) {
      float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
      return (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
   }

   private static float lerpT(float p0, float p1, float t0, float t1, float t) {
      float d = t1 - t0;
      return d < 1.0E-5F ? p0 : ((t1 - t) * p0 + (t - t0) * p1) / d;
   }
}
