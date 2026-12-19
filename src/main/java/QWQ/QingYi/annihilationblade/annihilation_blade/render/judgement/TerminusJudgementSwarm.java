package QWQ.QingYi.annihilationblade.annihilation_blade.render.judgement;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.PhantomJudgementPattern;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.causality.TerminusCausalityRiftRegistry;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」三阶碎刃群舞模拟与引爆几何生成器（Step T4.2）。
 * <p>
 * 完整保留 {@link PhantomJudgementPattern} 五幕时间轴与有机游鱼曲线，新增：
 * <ul>
 *   <li><b>SE 5 × SE 3 跨 SE 联动</b>：检索周边活跃 3D 因果坍缩时空裂痕，将部分子刃/追踪碎刃重定向为
 *       直接从悬浮裂痕内部破门射出，实现“八方裂隙齐射千刃”；</li>
 *   <li><b>EFN 升维版 3D 折射碎镜穹片</b>：在目标群周身与施法者外围构建双层倾斜不规则多边形碎镜，
 *       于 {@code post = 7.5t} 咔嚓释放为带重力翻滚下坠的碎玻璃雨；</li>
 *   <li><b>冷靛原画色阶映射</b>：0% 暖金，斩绝线严格区分少数主裂口（暗腔双唇）与 EFN 级极细针尖斩丝。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusJudgementSwarm {
   private static final int UNSHEATHE_END = PhantomJudgementPattern.UNSHEATHE_END_TICK;
   private static final int SUB_SPLIT = PhantomJudgementPattern.SUB_SPLIT_TICK;
   private static final int TRACKER_SPLIT = PhantomJudgementPattern.TRACKER_SPLIT_TICK;
   private static final int COMPRESS_START = PhantomJudgementPattern.COMPRESS_START_TICK;
   private static final int RECALL_OFFSET = PhantomJudgementPattern.RECALL_START_TICK - PhantomJudgementPattern.DETONATE_TICK;

   private TerminusJudgementSwarm() {
   }

   /** 构建三阶谱系（母刃反曲太刀 -> 子刃折面晶刃 -> 追踪崩裂针刃）。 */
   static void buildSwarm(TerminusJudgementNode node, RandomSource rng) {
      int tCount = Math.max(1, node.targets.size());
      int[] assigned = new int[tCount];

      // 并发节流：4 组并发时略微收敛单组上限，保证 60+ FPS 与画面可读性
      int concurrent = Math.max(1, TerminusJudgementNode.Coordinator.activeCount());
      int effectiveCap = concurrent <= 1 ? node.maxTotalShards
         : Math.max(36, Math.round(node.maxTotalShards * (concurrent == 2 ? 0.78F : (concurrent == 3 ? 0.62F : 0.50F))));

      // 1. 母刃（Role 0 · 修长 3D 反曲太刀）
      for (int m = 0; m < node.masterCount && node.shards.size() < effectiveCap; m++) {
         int targetIdx = pickTarget(assigned, m % tCount);
         assigned[targetIdx]++;
         Vec3 unsheathe = PhantomJudgementPattern.unsheatheAnchor(node.casterAnchor, node.initialLook, m, node.masterCount, node.scale);
         int launchTick = UNSHEATHE_END + (m % 3);
         int arriveTick = 22 + (m % 5);
         TerminusJudgementNode.ShardUnit master = new TerminusJudgementNode.ShardUnit(
            node.shards.size(), 0, -1, m, targetIdx,
            node.casterAnchor, unsheathe,
            launchTick, launchTick, arriveTick,
            m % 4, 0,
            rng.nextDouble() * FxMath.TAU,
            (m % 2 == 0 ? 1.0 : -1.0) * (0.28 + rng.nextDouble() * 0.08),
            node.scale * (0.98F + rng.nextFloat() * 0.16F),
            12, rng
         );
         master.active = true;
         node.shards.add(master);
      }

      int actualMasters = node.shards.size();
      List<Integer> subIndices = new ArrayList<>();

      // 2. 子刃（Role 1 · 不对称双棱折面长晶刃）
      for (int m = 0; m < actualMasters; m++) {
         TerminusJudgementNode.ShardUnit parent = node.shards.get(m);
         for (int s = 0; s < node.subPerMaster && node.shards.size() < effectiveCap; s++) {
            int targetIdx = pickUnderCoveredOrParent(assigned, parent.targetIdx);
            assigned[targetIdx]++;
            int detachTick = SUB_SPLIT + 4 + (s % 4);
            int arriveTick = 26 + ((m + s) % 6);
            TerminusJudgementNode.ShardUnit sub = new TerminusJudgementNode.ShardUnit(
               node.shards.size(), 1, m, s, targetIdx,
               parent.unsheathePos, parent.unsheathePos,
               SUB_SPLIT, detachTick, arriveTick,
               (m + s + 1) % 4, 1 + (s & 1),
               rng.nextDouble() * FxMath.TAU,
               ((m + s) % 2 == 0 ? -1.0 : 1.0) * (0.32 + rng.nextDouble() * 0.10),
               node.scale * (0.90F + rng.nextFloat() * 0.20F),
               9, rng
            );
            subIndices.add(sub.id);
            node.shards.add(sub);
         }
      }

      // 3. 追踪碎刃（Role 2 · 极锐微缩黑曜崩裂针刃）
      for (int i = 0; i < subIndices.size(); i++) {
         int subIdx = subIndices.get(i);
         TerminusJudgementNode.ShardUnit parent = node.shards.get(subIdx);
         for (int k = 0; k < node.trackerPerSub && node.shards.size() < effectiveCap; k++) {
            int targetIdx = pickUnderCoveredOrParent(assigned, parent.targetIdx);
            assigned[targetIdx]++;
            int detachTick = TRACKER_SPLIT + 3 + ((subIdx + k) % 4);
            int arriveTick = 29 + ((subIdx + k) % 6);
            TerminusJudgementNode.ShardUnit tracker = new TerminusJudgementNode.ShardUnit(
               node.shards.size(), 2, subIdx, (k * 2 + (subIdx & 1)) % 4, targetIdx,
               parent.unsheathePos, parent.unsheathePos,
               TRACKER_SPLIT, detachTick, arriveTick,
               (subIdx + k) % 4, (subIdx + k) % 3,
               rng.nextDouble() * FxMath.TAU,
               ((subIdx + k) % 2 == 0 ? 1.0 : -1.0) * (0.38 + rng.nextDouble() * 0.12),
               node.scale * (0.86F + rng.nextFloat() * 0.24F),
               7, rng
            );
            node.shards.add(tracker);
         }
      }
   }

   /** 推进 1 tick 碎刃群、裂变闪星、下坠碎镜与晶化碎刃物理模拟。 */
   static void stepSimulation(TerminusJudgementNode node, int simTick, Vec3 recallGoal, RandomSource rng) {
      for (int i = 0; i < node.shards.size(); i++) {
         tickShard(node, node.shards.get(i), simTick, recallGoal, rng);
      }

      Iterator<TerminusJudgementNode.SplitPulse> pit = node.splitPulses.iterator();
      while (pit.hasNext()) {
         TerminusJudgementNode.SplitPulse p = pit.next();
         p.age++;
         if (p.age >= p.maxAge) {
            pit.remove();
         }
      }

      if (node.detonated) {
         int post = simTick - node.detonateAt;
         boolean doSnap = !node.snapTriggered && post >= (int)Math.ceil(TerminusJudgementNode.SECOND_WAVE_TICK);
         if (doSnap) {
            node.snapTriggered = true;
         }
         for (int i = 0; i < node.glassPanes.size(); i++) {
            TerminusJudgementNode.GlassPane gp = node.glassPanes.get(i);
            gp.prevPos = gp.pos;
            gp.prevAngle = gp.angle;
            if (post < gp.appearDelay) {
               continue;
            }
            if (doSnap && !gp.snapped) {
               gp.snapped = true;
               gp.vel = new Vec3(gp.burstVel.x, gp.burstVel.y, gp.burstVel.z);
            }
            if (gp.snapped) {
               gp.pos = gp.pos.add(gp.vel);
               gp.vel = new Vec3(gp.vel.x * 0.92, gp.vel.y * 0.94 - gp.gravity, gp.vel.z * 0.92);
               gp.angle += gp.fallSpin;
            } else {
               // 悬停期极轻微呼吸漂移与慢速自旋，确保碎镜清晰可读
               gp.angle += gp.idleSpin;
            }
         }

         Iterator<TerminusJudgementNode.DeathCrystal> cit = node.deathCrystals.iterator();
         while (cit.hasNext()) {
            TerminusJudgementNode.DeathCrystal c = cit.next();
            if (post >= c.delayTick) {
               c.tick();
               if (c.life <= 0) {
                  cit.remove();
               }
            }
         }
      }
   }

   private static void tickShard(
      TerminusJudgementNode node, TerminusJudgementNode.ShardUnit s, int simTick, Vec3 recallGoal, RandomSource rng
   ) {
      if (!s.active) {
         if (simTick < s.spawnTick || node.cancelledAt >= 0) {
            return;
         }
         s.active = true;
         TerminusJudgementNode.TargetAnchor target = node.targets.get(s.targetIdx % node.targets.size());

         // 跨 SE 联动（SE 5 × SE 3）：若目标周边存在活跃因果坍缩裂痕，约 45% 子刃/追踪刃直接从裂痕内部破门射出！
         boolean spawnedFromRift = false;
         if (!node.linkedRifts.isEmpty() && s.role > 0 && ((s.id * 7 + s.slot) % 9) < 4) {
            int rIdx = Math.floorMod(s.id, node.linkedRifts.size());
            TerminusCausalityRiftRegistry.ActiveRiftSnapshot rift = node.linkedRifts.get(rIdx);
            double spineOff = (rng.nextDouble() - 0.5) * 1.45 * rift.halfHeight();
            double acrossOff = (rng.nextDouble() - 0.5) * 0.28;
            Vec3 riftPos = rift.center().add(
               rift.spine().x * spineOff + rift.across().x * acrossOff,
               rift.spine().y * spineOff + rift.across().y * acrossOff,
               rift.spine().z * spineOff + rift.across().z * acrossOff
            );
            Vec3 toTarget = target.center.subtract(riftPos);
            Vec3 dir = toTarget.lengthSqr() > 1.0E-4 ? toTarget.normalize()
               : new Vec3(rift.faceNormal().x, rift.faceNormal().y, rift.faceNormal().z).normalize();
            s.pos = riftPos;
            s.prevPos = riftPos;
            s.dir = dir;
            s.prevDir = dir;
            s.fromRift = true;
            s.riftIndex = rIdx;
            s.pursueStarted = true;
            s.pursueStartPos = riftPos;
            s.pursueStartTick = simTick;
            s.resetTrail(riftPos);
            node.splitPulses.add(new TerminusJudgementNode.SplitPulse(riftPos, 0.92F, 0.78F * node.scale, 6, true));
            spawnedFromRift = true;
         }

         if (!spawnedFromRift) {
            Vec3 spawnPos = (s.parentIdx >= 0 && s.parentIdx < node.shards.size())
               ? node.shards.get(s.parentIdx).pos : node.casterAnchor;
            Vec3 parentDir = (s.parentIdx >= 0 && s.parentIdx < node.shards.size())
               ? node.shards.get(s.parentIdx).dir : node.casterLook;
            s.pos = spawnPos;
            s.prevPos = spawnPos;
            s.dir = parentDir;
            s.prevDir = parentDir;
            s.resetTrail(spawnPos);
            if (s.role == 1 || (s.id & 1) == 0) {
               float tint = s.role == 1 ? 0.34F : 0.88F;
               node.splitPulses.add(new TerminusJudgementNode.SplitPulse(spawnPos, tint, (s.role == 1 ? 0.62F : 0.40F) * node.scale, 5, false));
            }
         }
      }

      s.prevPos = s.pos;
      s.prevDir = s.dir;
      TerminusJudgementNode.TargetAnchor target = node.targets.get(s.targetIdx % node.targets.size());

      if (node.cancelledAt >= 0 && !node.detonated) {
         s.vel = s.vel.scale(0.86);
         s.pos = s.pos.add(s.vel);
         s.pushTrail(s.pos);
         return;
      }

      // 第五幕：百刃倒流归鞘
      if (node.detonated && simTick >= s.recallAt) {
         if (!s.recallStarted) {
            s.recallStarted = true;
            s.recallStartPos = s.pos;
            s.resetTrail(s.pos); // 归鞘掉头清空旧尾迹，彻底消除尖锐折角“V字荧光棒”
            Vec3 span = recallGoal.subtract(s.recallStartPos);
            double spanLen = span.length();
            Vec3 spanDir = spanLen > 1.0E-3 ? span.scale(1.0 / spanLen) : new Vec3(0.0, 0.0, 1.0);
            Vector3f axis = new Vector3f((float)spanDir.x, (float)spanDir.y, (float)spanDir.z);
            Vector3f perp = FxMath.perpendicular(axis);
            float ang = (float)(s.orbitPhase + s.id * 0.7);
            Vector3f side = new Vector3f(perp).rotateAxis(ang, axis.x, axis.y, axis.z);
            double bend = Math.min(8.2 * node.scale, 1.8 + spanLen * 0.24);
            s.recallControlOffset = new Vec3(side.x * bend, Math.abs(side.y) * bend * 0.62 + 1.15 * node.scale, side.z * bend);
         }
         int elapsed = simTick - s.recallAt;
         if (elapsed >= s.recallDur) {
            s.pos = recallGoal;
            s.recalled = true;
            s.pushTrail(s.pos);
            return;
         }
         double u = FxMath.easeInCubic((float)elapsed / s.recallDur);
         Vec3 ctrl = s.recallStartPos.lerp(recallGoal, 0.45).add(s.recallControlOffset.scale(1.0 - u * 0.65));
         double inv = 1.0 - u;
         Vec3 next = s.recallStartPos.scale(inv * inv).add(ctrl.scale(2.0 * inv * u)).add(recallGoal.scale(u * u));
         Vec3 delta = next.subtract(s.pos);
         if (delta.lengthSqr() > 1.0E-6) {
            s.dir = delta.normalize();
         }
         s.pos = next;
         s.pushTrail(s.pos);
         return;
      }

      // 第四幕：齐爆弹射 -> 强阻尼慢动作悬停（与碎镜悬停同步！）
      if (node.detonated) {
         int post = simTick - node.detonateAt;
         double drag = post < 8 ? 0.78 : 0.86;
         s.pos = s.pos.add(s.vel);
         s.vel = new Vec3(s.vel.x * drag, s.vel.y * drag + 0.007, s.vel.z * drag);
         if (s.vel.lengthSqr() > 0.001) {
            s.dir = s.dir.lerp(s.vel.normalize(), 0.28).normalize();
         }
         s.pushTrail(s.pos);
         return;
      }

      // 第一幕：母刃双翼弧扇解离悬停
      if (s.role == 0 && simTick < s.detachTick) {
         Vec3 anchor = PhantomJudgementPattern.unsheatheAnchor(node.casterAnchor, node.casterLook, s.slot, node.masterCount, node.scale);
         double open = FxMath.easeOutCubic(FxMath.window(simTick + 1.0F, 0.0F, 5.5F));
         double hover = Math.sin(simTick * 0.55 + s.slot) * 0.08 * node.scale;
         s.pos = node.casterAnchor.lerp(anchor, open).add(0.0, hover, 0.0);
         Vec3 aim = target.center.subtract(s.pos);
         s.dir = aim.lengthSqr() > 1.0E-5 ? aim.normalize() : node.casterLook;
         s.pushTrail(s.pos);
         return;
      }

      // 第二幕前段：非裂痕起源的子刃/追踪刃十字编队紧跟父刃
      if (s.role > 0 && !s.fromRift && simTick < s.detachTick && s.parentIdx >= 0 && s.parentIdx < node.shards.size()) {
         TerminusJudgementNode.ShardUnit parent = node.shards.get(s.parentIdx);
         double sideSpan = (s.role == 1 ? 1.50 : 0.88) * node.scale;
         double backSpan = (s.role == 1 ? 1.80 : 1.12) * node.scale;
         Vec3 desired = parent.pos.add(PhantomJudgementPattern.formationOffset(parent.dir, s.slot, sideSpan, backSpan));
         Vec3 step = desired.subtract(s.pos).scale(0.46);
         s.pos = s.pos.add(step);
         Vec3 moveDir = step.lengthSqr() > 0.002 ? step.normalize() : parent.dir;
         s.dir = s.dir.lerp(moveDir, 0.55).normalize();
         s.pushTrail(s.pos);
         return;
      }

      // 第二幕主段：有机曲线游鱼包抄追猎
      if (simTick < s.arriveTick) {
         if (!s.pursueStarted) {
            s.pursueStarted = true;
            s.pursueStartPos = s.pos;
            s.pursueStartTick = simTick;
         }
         int spanTicks = Math.max(2, s.arriveTick - s.pursueStartTick);
         double u = Math.max(0.0, Math.min(1.0, (double)(simTick - s.pursueStartTick + 1) / spanTicks));
         // 重击式蓄势->爆发急停曲线（短促蓄力后高速突刺入轨，告别轻飘飘匀速漂浮感）
         double smooth = u < 0.22
            ? 0.08 * Math.pow(u / 0.22, 2.2)
            : 0.08 + 0.92 * (1.0 - Math.pow(1.0 - (u - 0.22) / 0.78, 2.8));

         double cageR = PhantomJudgementPattern.cageRadius(target.width, target.height, s.orbitLayer, node.scale);
         Vec3 entryPos = PhantomJudgementPattern.cagePosition(target.center, cageR, s.orbitPhase, s.orbitLayer, target.yawOffset);
         Vec3 chord = entryPos.subtract(s.pursueStartPos);
         Vec3 baseDir = chord.lengthSqr() > 1.0E-5 ? chord.normalize() : node.casterLook;

         double envelope = Math.sin(Math.PI * u);
         double arcAmp = Math.min(2.5 * node.scale, (s.fromRift ? 0.50 : 0.78) + chord.length() * (s.fromRift ? 0.08 : 0.11)) * s.arcScale;
         Vec3 organic = PhantomJudgementPattern.motionOffset(s.motionMode, baseDir, simTick * s.motionFreq, s.motionPhase, arcAmp * envelope);
         Vec3 lift = new Vec3(0.0, envelope * s.liftAmp * node.scale, 0.0);
         Vec3 next = s.pursueStartPos.lerp(entryPos, smooth).add(organic).add(lift);
         Vec3 move = next.subtract(s.pos);
         if (move.lengthSqr() > 1.0E-5) {
            s.dir = move.normalize();
         }
         s.pos = next;
         s.pushTrail(s.pos);
         return;
      }

      // 第三幕：万刃星牢三倾角高速旋绕 + 临界收弦骤缩指心
      float compress = FxMath.easeInCubic(FxMath.window(simTick, COMPRESS_START, node.detonateAt));
      s.orbitAngle += s.orbitOmega * (1.0 + 2.35 * compress);
      double baseCageR = PhantomJudgementPattern.cageRadius(target.width, target.height, s.orbitLayer, node.scale);
      double curRadius = baseCageR * (1.0 - 0.46 * compress);
      Vec3 orbitPos = PhantomJudgementPattern.cagePosition(target.center, curRadius, s.orbitAngle, s.orbitLayer, target.yawOffset);
      s.pos = orbitPos;

      Vec3 tangent = PhantomJudgementPattern.cageTangent(s.orbitAngle, Math.signum(s.orbitOmega), s.orbitLayer, target.yawOffset);
      Vec3 inward = target.center.subtract(orbitPos);
      Vec3 toCore = inward.lengthSqr() > 1.0E-5 ? inward.normalize() : tangent;
      Vec3 targetDir = tangent.lerp(toCore, FxMath.easeOutCubic(compress));
      s.dir = targetDir.lengthSqr() > 1.0E-5 ? targetDir.normalize() : toCore;
      s.pushTrail(s.pos);
   }

   /** 生成第四幕斩绝线网、3D 刀弧、共鸣斩弦、晶化碎刃与双层 3D 折射碎镜穹片。 */
   static void buildDetonationGeometry(TerminusJudgementNode node, Vec3 cameraPos, RandomSource rng) {
      node.slashStrings.clear();
      node.echoStrings.clear();
      node.burstArcs.clear();
      node.resonanceChords.clear();
      node.glassPanes.clear();
      node.deathCrystals.clear();
      node.snapTriggered = false;

      int tCount = Math.max(1, node.targets.size());
      int perTargetStrings = tCount == 1 ? 12 : (tCount <= 3 ? 7 : (tCount <= 8 ? 4 : 3));
      int perTargetEcho = tCount == 1 ? 7 : (tCount <= 3 ? 4 : 2);
      int perTargetArcs = tCount <= 3 ? 3 : (tCount <= 10 ? 2 : 1);
      int crystalsPerTarget = tCount == 1 ? 16 : (tCount <= 3 ? 11 : (tCount <= 10 ? 7 : 4));
      int panesPerTarget = tCount == 1 ? 26 : (tCount <= 3 ? 16 : (tCount <= 8 ? 10 : 6));
      float bossBoost = tCount == 1 ? 1.40F : (tCount <= 3 ? 1.16F : 1.0F);

      int totalStrings = 0;
      int totalEcho = 0;
      for (int ti = 0; ti < tCount; ti++) {
         TerminusJudgementNode.TargetAnchor t = node.targets.get(ti);
         float baseR = Math.max(2.6F, Math.max(t.width * 2.2F, t.height * 1.38F)) * node.scale * bossBoost;

         // 1. 第一波斩绝线：仅前 2 条为宽暗腔主裂口，其余为 EFN 级极细针尖斩丝（0% 暖金）
         for (int k = 0; k < perTargetStrings && totalStrings < TerminusJudgementNode.MAX_TOTAL_SLASH_STRINGS; k++) {
            boolean major = k < 2;
            Vector3f dir = FxMath.randomUnit(rng);
            if (major && Math.abs(dir.y) > 0.85F) {
               dir.y *= 0.35F;
               dir.normalize();
            }
            Vector3f off = FxMath.randomUnit(rng).mul(baseR * (major ? 0.14F : 0.42F * rng.nextFloat()));
            Vec3 mid = t.center.add(off.x, off.y * 0.65, off.z);
            float halfSpan = baseR * (major ? (1.38F + rng.nextFloat() * 0.48F) : (0.95F + rng.nextFloat() * 0.68F));
            Vec3 span = new Vec3(dir.x, dir.y, dir.z).scale(halfSpan);
            float delay = major ? k * 0.38F : (0.35F + rng.nextFloat() * 2.6F);
            float tint = switch (k % 5) {
               case 0 -> 0.05F; // 冰青
               case 1 -> 0.34F; // 铂银冷白
               case 2 -> 0.62F; // 电光靛紫
               case 3 -> 0.12F; // 冰青偏白
               default -> 0.88F; // 极克制裂界洋红
            };
            node.slashStrings.add(new TerminusJudgementNode.SlashString(
               mid.subtract(span), mid.add(span), delay, major, ((ti + k) & 1) == 0 ? 1.0F : -1.0F,
               major ? 1.25F : 0.82F, tint, rng.nextFloat()
            ));
            totalStrings++;
         }

         // 2. 第二波 7.5t 合拢回响斩丝
         for (int k = 0; k < perTargetEcho && totalEcho < 76; k++) {
            Vector3f dir = FxMath.randomUnit(rng);
            Vector3f off = FxMath.randomUnit(rng).mul(baseR * (0.20F + 0.36F * rng.nextFloat()));
            Vec3 mid = t.center.add(off.x, off.y * 0.60, off.z);
            float halfSpan = baseR * (1.02F + rng.nextFloat() * 0.62F);
            Vec3 span = new Vec3(dir.x, dir.y, dir.z).scale(halfSpan);
            float delay = TerminusJudgementNode.SECOND_WAVE_TICK + (ti % 4) * 0.22F + k * 0.35F;
            float tint = k == 0 ? 0.34F : (k % 3 == 0 ? 0.90F : (k % 2 == 0 ? 0.05F : 0.64F));
            node.echoStrings.add(new TerminusJudgementNode.SlashString(
               mid.subtract(span), mid.add(span), delay, k == 0, k % 2 == 0 ? 1.0F : -1.0F,
               k == 0 ? 1.05F : 0.72F, tint, rng.nextFloat()
            ));
            totalEcho++;
         }

         // 3. 3D 弯曲玻璃锯齿月牙刀弧（75% 墨黑伤口）
         for (int aIdx = 0; aIdx < perTargetArcs; aIdx++) {
            Vector3f normal = FxMath.randomUnit(rng);
            Vector3f u = FxMath.perpendicular(normal).normalize();
            Vector3f v = new Vector3f(normal).cross(u).normalize();
            float outerR = baseR * (0.78F + rng.nextFloat() * 0.38F);
            float innerR = outerR * (0.60F + rng.nextFloat() * 0.14F);
            float startAng = rng.nextFloat() * FxMath.TAU;
            float span = (float)(Math.PI * (1.04 + rng.nextDouble() * 0.54));
            float tint = aIdx == 0 ? 0.34F : (aIdx == 1 ? 0.05F : 0.64F);
            node.burstArcs.add(new TerminusJudgementNode.BurstArc(
               t.center, u, v, innerR, outerR, startAng, startAng + span, aIdx * 0.75F, 15.0F, tint, rng.nextFloat()
            ));
         }

         // 4. EFN 升维版双层真 3D 折射碎镜穹片（环绕目标周身，7.5t 后带重力翻滚下坠）
         for (int p = 0; p < panesPerTarget && node.glassPanes.size() < TerminusJudgementNode.MAX_GLASS_PANES - 20; p++) {
            int layer = (p & 2) == 0 ? 0 : 1;
            double theta = rng.nextDouble() * FxMath.TAU;
            double elev = (rng.nextDouble() - 0.18) * 1.15;
            double dist = baseR * (layer == 0 ? (0.48 + rng.nextDouble() * 0.62) : (0.72 + rng.nextDouble() * 0.78));
            Vec3 pos = t.center.add(
               Math.cos(theta) * Math.cos(elev) * dist,
               Math.sin(elev) * dist + 0.35 * node.scale,
               Math.sin(theta) * Math.cos(elev) * dist
            );
            Vec3 radial = pos.subtract(t.center).normalize();
            Vec3[] basis = TerminusJudgementNode.orthoBasis(radial.add(
               (rng.nextDouble() - 0.5) * 0.9, (rng.nextDouble() - 0.5) * 0.9, (rng.nextDouble() - 0.5) * 0.9
            ));
            Vector3f bu = new Vector3f((float)basis[0].x, (float)basis[0].y, (float)basis[0].z);
            Vector3f bv = new Vector3f((float)basis[1].x, (float)basis[1].y, (float)basis[1].z);
            float tierRoll = rng.nextFloat();
            float rawRad = tierRoll < 0.25F ? (0.62F + rng.nextFloat() * 0.42F)
               : (tierRoll < 0.70F ? (0.34F + rng.nextFloat() * 0.28F) : (0.14F + rng.nextFloat() * 0.18F));
            float radius = rawRad * (layer == 1 ? 1.15F : 1.0F) * node.scale * Math.min(1.22F, bossBoost);
            int sides = 3 + rng.nextInt(3);
            Vector3f burst = new Vector3f(
               (float)radial.x * (0.14F + rng.nextFloat() * 0.22F),
               (float)radial.y * 0.12F - 0.04F - rng.nextFloat() * 0.08F,
               (float)radial.z * (0.14F + rng.nextFloat() * 0.22F)
            );
            node.glassPanes.add(new TerminusJudgementNode.GlassPane(
               layer, sides, pos, bu, bv, radius,
               rng.nextFloat() * 1.1F,
               TerminusJudgementNode.SECOND_WAVE_TICK + 6.5F + rng.nextFloat() * 5.0F,
               7.5F + rng.nextFloat() * 5.5F,
               FxMath.randomUnit(rng),
               (rng.nextFloat() - 0.5F) * 0.014F,
               (rng.nextFloat() - 0.5F) * 0.24F,
               0.028F + rng.nextFloat() * 0.032F,
               burst, rng
            ));
         }

         // 5. 慢动作浮空晶化碎刃
         for (int c = 0; c < crystalsPerTarget && node.deathCrystals.size() < TerminusJudgementNode.MAX_DEATH_CRYSTALS; c++) {
            boolean secondWave = c >= (crystalsPerTarget + 1) / 2;
            Vector3f dir = FxMath.randomUnit(rng);
            dir.y = Math.abs(dir.y) * 0.72F + 0.12F;
            dir.normalize();
            float speed = (secondWave ? 0.34F : 0.46F) + rng.nextFloat() * (secondWave ? 0.38F : 0.52F);
            speed *= node.scale * Math.min(1.30F, bossBoost);
            float sz = (0.48F + rng.nextFloat() * 0.38F) * node.scale;
            Vec3 origin = t.center.add(dir.x * 0.32, dir.y * 0.32, dir.z * 0.32);
            node.deathCrystals.add(new TerminusJudgementNode.DeathCrystal(
               origin, dir.x * speed, dir.y * speed, dir.z * speed,
               secondWave ? 8 + (c % 3) : 1 + (c % 2),
               22 + rng.nextInt(10), sz, (c & 1) == 0 ? 1 : 2,
               rng.nextFloat() * FxMath.TAU, (rng.nextFloat() - 0.5F) * 0.26F, rng.nextFloat()
            ));
         }
      }

      // 6. 施法者/相机外围大尺度 JCE 环幕碎镜（对应 EFN SpaceBrokenParticle 环绕玩家双层，刻意让开正中心准星）
      Vec3 fwd = node.focalAnchor.subtract(cameraPos);
      if (fwd.lengthSqr() < 1.0) {
         fwd = node.casterLook;
      } else {
         fwd = fwd.normalize();
      }
      Vec3[] camBasis = TerminusJudgementNode.orthoBasis(fwd);
      int rimCount = node.screenAttenuation > 0.72F ? 26 : 16;
      for (int i = 0; i < rimCount && node.glassPanes.size() < TerminusJudgementNode.MAX_GLASS_PANES; i++) {
         float ang = (float)(FxMath.TAU * i / rimCount) + (rng.nextFloat() - 0.5F) * 0.28F;
         double forwardDist = 4.6 + rng.nextDouble() * 4.8;
         double radialDist = 2.4 + rng.nextDouble() * 3.0;
         Vec3 pos = cameraPos
            .add(camBasis[2].scale(forwardDist))
            .add(camBasis[0].scale(Math.cos(ang) * radialDist * 1.28))
            .add(camBasis[1].scale(Math.sin(ang) * radialDist * 0.84));
         Vec3 normal = cameraPos.subtract(pos).normalize().add(
            (rng.nextDouble() - 0.5) * 0.65, (rng.nextDouble() - 0.5) * 0.65, (rng.nextDouble() - 0.5) * 0.65
         );
         Vec3[] basis = TerminusJudgementNode.orthoBasis(normal);
         Vector3f bu = new Vector3f((float)basis[0].x, (float)basis[0].y, (float)basis[0].z);
         Vector3f bv = new Vector3f((float)basis[1].x, (float)basis[1].y, (float)basis[1].z);
         float tierR = rng.nextFloat();
         float radius = (tierR < 0.28F ? (0.68F + rng.nextFloat() * 0.44F)
            : (tierR < 0.72F ? (0.38F + rng.nextFloat() * 0.30F) : (0.18F + rng.nextFloat() * 0.20F))) * node.scale;
         Vector3f outVel = new Vector3f(
            (float)(Math.cos(ang) * (0.12 + rng.nextDouble() * 0.14)),
            (float)(Math.sin(ang) * 0.08 - 0.06 - rng.nextDouble() * 0.08),
            (float)(rng.nextDouble() * 0.06)
         );
         node.glassPanes.add(new TerminusJudgementNode.GlassPane(
            i & 1, 3 + rng.nextInt(2), pos, bu, bv, radius,
            rng.nextFloat() * 0.9F,
            TerminusJudgementNode.SECOND_WAVE_TICK + 5.5F + rng.nextFloat() * 4.5F,
            7.0F + rng.nextFloat() * 4.5F,
            FxMath.randomUnit(rng),
            (rng.nextFloat() - 0.5F) * 0.012F,
            (rng.nextFloat() - 0.5F) * 0.22F,
            0.032F + rng.nextFloat() * 0.030F,
            outVel, rng
         ));
      }

      // 7. 多目标共鸣斩弦
      if (tCount > 1) {
         int links = Math.min(16, tCount);
         for (int i = 0; i < links; i++) {
            TerminusJudgementNode.TargetAnchor a = node.targets.get(i);
            TerminusJudgementNode.TargetAnchor b = node.targets.get((i + 1) % tCount);
            double d2 = a.center.distanceToSqr(b.center);
            if (d2 > 0.5 && d2 < 3600.0) {
               node.resonanceChords.add(new TerminusJudgementNode.ResonanceChord(
                  a.center, b.center, (i % 4) * 0.45F, (i & 1) == 0 ? 0.05F : 0.62F, rng.nextFloat()
               ));
            }
         }
      }
   }

   /** 齐爆瞬间将全部碎刃由星牢高速弹射，准备进入悬停与第五幕倒卷归鞘。 */
   static void launchShardBurst(TerminusJudgementNode node, int tickNow, RandomSource rng) {
      int tCount = Math.max(1, node.targets.size());
      for (int i = 0; i < node.shards.size(); i++) {
         TerminusJudgementNode.ShardUnit s = node.shards.get(i);
         TerminusJudgementNode.TargetAnchor t = node.targets.get(s.targetIdx % tCount);
         if (!s.active) {
            s.active = true;
            s.pos = t.center;
            s.prevPos = t.center;
         }
         Vec3 radial = s.pos.subtract(t.center);
         if (radial.lengthSqr() < 1.0E-4) {
            Vector3f rnd = FxMath.randomUnit(rng);
            radial = new Vec3(rnd.x, Math.abs(rnd.y) + 0.25, rnd.z);
         }
         radial = radial.normalize();
         Vector3f jitter = FxMath.randomUnit(rng).mul(0.32F);
         Vec3 burstDir = radial.add(jitter.x, Math.abs(jitter.y) * 0.55 + 0.16, jitter.z).normalize();
         double speed = (0.76 + rng.nextDouble() * 1.08) * node.scale * (s.role == 0 ? 1.15 : (s.role == 1 ? 1.0 : 0.88));
         s.vel = burstDir.scale(speed);
         s.dir = burstDir;
         s.prevDir = burstDir;
         s.recallAt = tickNow + RECALL_OFFSET + (i % 6);
         s.recallDur = 11 + (i % 5);
         s.recallStarted = false;
         s.recalled = false;
         s.resetTrail(s.pos); // 爆散瞬间截断旧环绕长尾
      }
   }

   private static int pickTarget(int[] assigned, int preferred) {
      for (int i = 0; i < assigned.length; i++) {
         if (assigned[i] == 0) {
            return i;
         }
      }
      return preferred;
   }

   private static int pickUnderCoveredOrParent(int[] assigned, int parentTarget) {
      int best = -1;
      int minCount = Integer.MAX_VALUE;
      for (int i = 0; i < assigned.length; i++) {
         if (assigned[i] < minCount) {
            minCount = assigned[i];
            best = i;
         }
      }
      return (best >= 0 && minCount < 2) ? best : parentTarget;
   }
}
