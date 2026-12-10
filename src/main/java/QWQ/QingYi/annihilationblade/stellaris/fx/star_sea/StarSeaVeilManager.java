package QWQ.QingYi.annihilationblade.stellaris.fx.star_sea;

import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisClock;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntityBlisteringSwords;
import mods.flammpfeil.slashblade.entity.EntityDrive;
import mods.flammpfeil.slashblade.entity.EntityHeavyRainSwords;
import mods.flammpfeil.slashblade.entity.EntitySpiralSwords;
import mods.flammpfeil.slashblade.entity.EntityStormSwords;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisSlashTrailManager;
/**
 * 立体体积星海光幕总调度中心与全族原生幻影剑追踪器（Step 3.7 · 含模式 A/B 实装 + 模式 C/D 统一公共 API）。
 * <p>
 * <ul>
 *   <li><b>模式 A（近战连斩织幕）</b>：单刀利落不糊视野；在 {@code 0.85s} 连斩窗口内自第 2 刀起自动对相邻斩弧执行无交叉配对，拉出滞空立体星海绸带；</li>
 *   <li><b>模式 B（原生幻影剑全族空中银河拱桥）</b>：识别归属无尽星空的 5 类 {@link EntityAbstractSummonedSword}（支持发射后跨切槽连贯不闪变），
 *       升级为 3D 星渊蓝宝石棱晶剑体，并在相邻发射轨迹间叠加轻柔星穹弧拱实时拉伸展开巨幅立体银河光幕；</li>
 *   <li><b>模式 C / D 统一公共 API</b>：暴露 {@link #registerCustomVeil} / {@link #updateCustomVeil} / {@link #triggerCollapseWave} / {@link #fadeOutCustomVeil}，
 *       供 Step 4 SE 2「宇宙弦切」星海牢笼与 Step 7 SA A4 七星齐射星幕尾迹零返工直接复用。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StarSeaVeilManager {
   public static final StarSeaVeilManager INSTANCE = new StarSeaVeilManager();

   public enum VeilMode {
      SLASH_COMBO(0),
      SUMMONED_SWORD(1),
      STRING_CUT_CAGE(2),
      SEVEN_STAR_TRAIL(3),
      SHOWCASE(4);

      public final int id;

      VeilMode(int id) {
         this.id = id;
      }
   }


   public static final int MAX_RELIGHT_LIGHTS = 8;

   final List<StarSeaVeilData.VeilPanel> panels = new ArrayList<>(24);
   final Int2ObjectOpenHashMap<StarSeaVeilData.TrackedSword> trackedSwords = new Int2ObjectOpenHashMap<>(32);
   final IntOpenHashSet stellarisSwordIds = new IntOpenHashSet(64);
   final Int2ObjectOpenHashMap<StarSeaVeilData.LastSlashStrand> lastSlashByOwner = new Int2ObjectOpenHashMap<>(8);
   final Int2ObjectOpenHashMap<StarSeaVeilData.TrackedSword> lastLaunchedSwordByOwner = new Int2ObjectOpenHashMap<>(8);
   final Int2ObjectOpenHashMap<StarSeaVeilData.VeilPanel> lastSwordPanelByOwner = new Int2ObjectOpenHashMap<>(8);
   final List<StarSeaVeilData.ShowcaseSword> showcaseSwords = new ArrayList<>(8);
   final List<StarSeaVeilData.StarKnot> starKnots = new ArrayList<>(12);
   final List<StarSeaVeilData.ImpactRing> impactRings = new ArrayList<>(16);

   // 预分配零 GC Stage 4 世界重打光上传数组（最多 8 组 vec4）
   final float[] relightPosRad = new float[MAX_RELIGHT_LIGHTS * 4];
   final float[] relightColInt = new float[MAX_RELIGHT_LIGHTS * 4];
   int lastRelightCount;

   @Nullable StarSeaVeilFx activeEffect;
   int nextPanelId = 1;
   int seedCursor = 1;
   int interceptedSwordRenders;
   int particleTickCursor;

   private StarSeaVeilManager() {
   }

   // ─────────────────────────── 1. 公共模式 C / D 编织 API（供 Step 4 SE2 & Step 7 SA A4 零返工调用） ───────────────────────────

   /** 注册一面受管自定义立体星海光幕（返回句柄 ID），供 SE 2 宇宙弦切牢笼（模式 C）与 SA A4 七星尾迹（模式 D）直接调用。 */
   public int registerCustomVeil(
      VeilMode mode,
      List<Vec3> railA,
      List<Vec3> railB,
      float halfThickness,
      float durationSec,
      float energyScale,
      float archHeight,
      boolean emitStars
   ) {
      if (railA == null || railB == null || railA.size() < 2 || railB.size() < 2) {
         return -1;
      }
      if (!StellarisConfigSnapshot.current().starSeaVeilEnabled()) {
         return -1;
      }
      List<Vec3> copyA = new ArrayList<>(railA);
      List<Vec3> copyB = new ArrayList<>(railB);
      // 注册时一次性锁定第二轨翻转方向，避免动态 updateCustomVeil 在临界角反复调头引发 UV/织梭闪跳
      boolean revB = StarSeaVeilData.shouldReverseSecondRail(copyA, copyB);
      if (revB) {
         Collections.reverse(copyB);
      }
      float now = StellarisClock.renderTimeSeconds();
      int id = this.nextPanelId++;
      StarSeaVeilData.VeilPanel panel = new StarSeaVeilData.VeilPanel(
         id, mode, copyA, copyB, null, null, revB,
         now, durationSec, halfThickness, archHeight, energyScale, this.nextSeed(), emitStars, true
      );
      this.addPanelWithCap(panel, now);
      this.ensureEffectAlive();
      return id;
   }

   /** 动态更新一面自定义星海光幕的双轨控制点（如 SE 2 弦网随目标移动实时拉扯光幕牢笼）。 */
   public void updateCustomVeil(int veilId, List<Vec3> railA, List<Vec3> railB) {
      if (veilId <= 0 || railA == null || railB == null || railA.size() < 2 || railB.size() < 2) {
         return;
      }
      for (int i = 0; i < this.panels.size(); i++) {
         StarSeaVeilData.VeilPanel p = this.panels.get(i);
         if (p.id == veilId) {
            p.railA.clear();
            p.railA.addAll(railA);
            p.railB.clear();
            p.railB.addAll(railB);
            // 严格沿用注册期锁定的 reverseB，保证整段生命周期端点拓扑与 revealFront 连续
            if (p.reverseB) {
               Collections.reverse(p.railB);
            }
            return;
         }
      }
   }

   /** 触发星海光幕高频剪切撕裂坍缩波，并在崩碎瞬间沿幕面爆出大量 TBO 四角星芒与菱晶碎钻（Step 4 SE 2 拨弦崩断专用）。 */
   public void triggerCollapseWave(int veilId, float collapseDurationSec) {
      float now = StellarisClock.renderTimeSeconds();
      for (int i = 0; i < this.panels.size(); i++) {
         StarSeaVeilData.VeilPanel p = this.panels.get(i);
         if (p.id == veilId) {
            p.collapseStartSec = now;
            p.collapseDurationSec = Math.max(0.18F, collapseDurationSec);
            StarSeaVeilRenderSupport.burstCollapseCrystals(this, p, StellarisManager.particles());
            return;
         }
      }
   }

   /** 平滑提前淡出一面自定义星海光幕。 */
   public void fadeOutCustomVeil(int veilId, float fadeSec) {
      float now = StellarisClock.renderTimeSeconds();
      for (int i = 0; i < this.panels.size(); i++) {
         StarSeaVeilData.VeilPanel p = this.panels.get(i);
         if (p.id == veilId) {
            p.quickFadeStartSec = now;
            p.quickFadeDurationSec = Math.max(0.10F, fadeSec);
            return;
         }
      }
   }

   // ─────────────────────────── 2. 模式 A：近战连斩自动织星海绸带（第 2 刀起触发） ───────────────────────────

   /**
    * 由 {@link StellarisSlashTrailManager} 在主斩弧生成时上报。
    * 单刀保持 Step 3.6 利落三阶段刀光；在 {@code 0.85s} 连续挥砍窗口内自第 2 刀起自动织出带 3D 断面的星海绸带。
    */
   public void onSlashArcObserved(int ownerId, List<Vec3> arcPoints, Vec3 center, float radius) {
      if (arcPoints == null || arcPoints.size() < 2 || !StellarisConfigSnapshot.current().starSeaVeilEnabled()) {
         return;
      }
      float now = StellarisClock.renderTimeSeconds();
      List<Vec3> snapshot = new ArrayList<>(arcPoints);
      StarSeaVeilData.LastSlashStrand prev = this.lastSlashByOwner.get(ownerId);
      this.lastSlashByOwner.put(ownerId, new StarSeaVeilData.LastSlashStrand(snapshot, center, now));

      if (prev == null || (now - prev.bornSec) > 0.85F) {
         return;
      }
      double centerDist = center.distanceTo(prev.center);
      double maxRange = Math.max(8.5, radius * 2.8);
      if (centerDist > maxRange) {
         return;
      }

      // 校验两道斩弧并非完全重合（防止原点零间距退化面）
      List<Vec3> railA = new ArrayList<>(prev.points);
      List<Vec3> railB = new ArrayList<>(snapshot);
      if (StarSeaVeilData.shouldReverseSecondRail(railA, railB)) {
         Collections.reverse(railB);
      }
      double avgSep = StarSeaVeilData.avgRailSeparation(railA, railB);
      if (avgSep < 0.22) {
         // 同一角度连续速斩时，给新轨施加极克制法向微展，令两刀间拉出飘逸的薄星海绸带
         Vec3 offset = new Vec3(0.0, 0.36, 0.0);
         for (int i = 0; i < railB.size(); i++) {
            railB.set(i, railB.get(i).add(offset));
         }
      }

      // Step 9.4：近战连斩保持克制立体半厚（0.18~0.30m）与高宽带阈值（不误触发远端分叉），同步享受极夜深空星海重铸！
      float halfThick = Mth.clamp(0.18F + (float)(avgSep * 0.048), 0.18F, 0.30F);
      float archH = Mth.clamp((float)(avgSep * 0.12), 0.10F, 0.48F);
      float duration = 2.65F + (this.seedCursor % 3) * 0.25F;
      StarSeaVeilData.VeilPanel panel = new StarSeaVeilData.VeilPanel(
         this.nextPanelId++, VeilMode.SLASH_COMBO, railA, railB, null, null, false,
         now, duration, halfThick, archH, 0.94F, this.nextSeed(), true, false
      );
      panel.hasStarKnot = true;
      panel.splitSpanStart = 7.5F;
      panel.splitSpanHard = 14.0F;
      this.addPanelWithCap(panel, now);

      Vec3 knotPos = StarSeaVeilData.samplePolyline(railA, 0.50F);
      this.spawnStarKnot(knotPos, now, 0.72F, 0.72F, false);
      StarSeaVeilRenderSupport.burstStarKnotSparks(this, knotPos, StellarisManager.particles());
      this.ensureEffectAlive();
   }

   // ─────────────────────────── 3. 模式 B：全族原生幻影剑定向接管与空中银河拱桥编织 ───────────────────────────

   /** 供 {@link QWQ.QingYi.annihilationblade.mixin.StellarisSummonedSwordRendererMixin} 快速识别归属无尽星空的幻影剑（含发射后跨切槽连贯记忆）。 */
   public boolean isStellarisOwnedSword(@Nullable EntityAbstractSummonedSword sword) {
      // 显式排除继承自 EntityAbstractSummonedSword 的剑气 EntityDrive，防止将其误判为幻影剑纳入织幕追踪
      if (sword == null || sword instanceof EntityDrive) {
         return false;
      }
      int id = sword.getId();
      if (this.stellarisSwordIds.contains(id)) {
         return true;
      }
      Entity owner = sword.getOwner();
      if (owner == null) {
         owner = sword.getShooter();
      }
      if (owner instanceof LivingEntity living && InfinityStellarisItemSupport.isHoldingInfinityStellaris(living)) {
         this.stellarisSwordIds.add(id);
         if (this.stellarisSwordIds.size() > 256) {
            this.stellarisSwordIds.clear();
            this.stellarisSwordIds.add(id);
         }
         return true;
      }
      return false;
   }

   /** 由 Mixin 在渲染每柄无尽星空幻影剑时以 0 帧延迟上报插值位姿与飞行态。 */
   public void onSummonedSwordRender(EntityAbstractSummonedSword sword, float partialTicks) {
      float now = StellarisClock.renderTimeSeconds();
      StarSeaVeilData.TrackedSword tr = this.getOrCreateTrackedSword(sword, now);

      Vec3 interpPos = sword.getPosition(partialTicks);
      tr.renderPos = interpPos;
      tr.yRot = Mth.rotLerp(partialTicks, sword.yRotO, sword.getYRot());
      tr.xRot = Mth.rotLerp(partialTicks, sword.xRotO, sword.getXRot());
      tr.roll = sword.getRoll();
      Entity hit = sword.getHitEntity();
      tr.hasHitEntity = hit != null;
      if (hit != null) {
         tr.hitEntityYRot = Mth.rotLerp(partialTicks, hit.yRotO, hit.getYRot());
         tr.offsetYaw = sword.getOffsetYaw();
      }
      tr.lastSeenSec = now;
      tr.aliveInWorld = true;

      this.updateSwordFlightState(sword, tr, interpPos, now);
      this.ensureEffectAlive();
   }

   StarSeaVeilData.TrackedSword getOrCreateTrackedSword(EntityAbstractSummonedSword sword, float now) {
      int id = sword.getId();
      StarSeaVeilData.TrackedSword tr = this.trackedSwords.get(id);
      if (tr != null) {
         return tr;
      }
      Entity owner = sword.getOwner();
      if (owner == null) {
         owner = sword.getShooter();
      }
      int ownerId = owner != null ? owner.getId() : -1;
      StarSeaVeilData.SwordFamily family = classifyFamily(sword);
      tr = new StarSeaVeilData.TrackedSword(id, ownerId, family, this.nextSeed(), sword.position(), now);
      this.trackedSwords.put(id, tr);
      return tr;
   }

   void updateSwordFlightState(EntityAbstractSummonedSword sword, StarSeaVeilData.TrackedSword tr, Vec3 samplePos, float now) {
      boolean standby = isStandbyState(sword, tr.family);
      boolean hitOrStopped = sword.getHitEntity() != null;
      double speedSq = sword.getDeltaMovement().lengthSqr();

      if (!standby && !tr.launched) {
         tr.launched = true;
         tr.launchedSec = now;
         tr.trail.clear();
         // 记录发射瞬间方向向量（供多剑发散角检测与波次链焊接）
         Vec3 vel = sword.getDeltaMovement();
         Vec3 prev = new Vec3(sword.xo, sword.yo, sword.zo);
         Vec3 stepDelta = samplePos.subtract(prev);
         if (vel.lengthSqr() > 1.0E-4) {
            tr.launchDir = vel.normalize();
         } else if (stepDelta.lengthSqr() > 1.0E-4) {
            tr.launchDir = stepDelta.normalize();
         } else {
            double yr = Math.toRadians(tr.yRot);
            double xr = Math.toRadians(tr.xRot);
            tr.launchDir = new Vec3(Math.sin(yr) * Math.cos(xr), Math.sin(xr), Math.cos(yr) * Math.cos(xr));
            if (tr.launchDir.lengthSqr() > 1.0E-6) {
               tr.launchDir = tr.launchDir.normalize();
            }
         }
         // 锚定发射初点，防止极速首帧跳出 3 格导致起点断空
         if (prev.distanceToSqr(samplePos) > 0.04 && prev.distanceToSqr(samplePos) < 64.0) {
            tr.trail.add(prev);
         }
         tr.appendSample(samplePos);
         this.tryWeaveSwordVeil(tr, now);
      } else if (tr.launched && !tr.sealed) {
         if (hitOrStopped || (speedSq < 1.0E-4 && tr.trail.size() >= 2 && (now - tr.launchedSec) > 0.14F)) {
            Vec3 prevTail = tr.trail.isEmpty() ? samplePos.add(0.0, 0.0, -1.0) : tr.trail.get(Math.max(0, tr.trail.size() - 1));
            tr.appendSample(samplePos);
            tr.sealed = true;
            tr.sealedSec = now;
            // Step 3.8：幻影剑命中实体/方块瞬间爆出 3D 电离冲击环
            Vec3 axis = samplePos.subtract(prevTail);
            if (axis.lengthSqr() < 1.0E-5) {
               double yr = Math.toRadians(tr.yRot);
               double xr = Math.toRadians(tr.xRot);
               axis = new Vec3(Math.sin(yr) * Math.cos(xr), Math.sin(xr), Math.cos(yr) * Math.cos(xr));
            }
            this.spawnImpactRing(samplePos, axis, now, 0.44F, 1.35F, false);
         } else {
            tr.appendSample(samplePos);
         }
      }
   }

   /**
    * Step 9.4 动态混合拓扑：同波连续幻影剑在近中段无缝焊接融为连续立体星海翼幕（彻底消除中间笔直大缝），
    * 随飞行发散自然撕裂分叉为各剑独立修长星河拖尾；发散夹角过大或超距孤剑自动转为单剑星海尾羽。
    */
   void tryWeaveSwordVeil(StarSeaVeilData.TrackedSword curr, float now) {
      if (!StellarisConfigSnapshot.current().starSeaVeilEnabled()) {
         return;
      }
      StarSeaVeilData.TrackedSword prev = this.lastLaunchedSwordByOwner.get(curr.ownerId);
      this.lastLaunchedSwordByOwner.put(curr.ownerId, curr);

      if (prev == null || prev == curr || prev.trail.isEmpty() || curr.trail.isEmpty()) {
         return;
      }
      float timeGap = now - prev.launchedSec;
      float maxGap = (curr.family == StarSeaVeilData.SwordFamily.BASIC) ? 2.10F : 1.05F;
      if (timeGap < 0.0F || timeGap > maxGap) {
         this.lastSwordPanelByOwner.remove(curr.ownerId);
         return;
      }

      Vec3 startA = prev.trail.get(0);
      Vec3 startB = curr.trail.get(0);
      double startSep = startA.distanceTo(startB);
      double maxStartSep = (curr.family == StarSeaVeilData.SwordFamily.HEAVY_RAIN) ? 9.5 : 14.0;
      if (startSep < 0.14 || startSep > maxStartSep) {
         this.lastSwordPanelByOwner.remove(curr.ownerId);
         return;
      }

      // 飞行方向一致性校验：若两剑发散角 > 65°（cos < 0.42），不强拉畸形跨屏大梯形，改为各自拖曳独立星海尾羽
      if (prev.launchDir.lengthSqr() > 0.25 && curr.launchDir.lengthSqr() > 0.25) {
         double dirCos = prev.launchDir.dot(curr.launchDir);
         if (dirCos < 0.42) {
            this.lastSwordPanelByOwner.remove(curr.ownerId);
            return;
         }
      }

      // 暴雨剑雨单波数量极多：交错配对防止相邻全连爆面数
      if (curr.family == StarSeaVeilData.SwordFamily.HEAVY_RAIN && prev.pairedIntoVeil && (curr.entityId & 1) == 0) {
         return;
      }

      List<Vec3> railA = new ArrayList<>(prev.trail);
      List<Vec3> railB = new ArrayList<>(curr.trail);
      boolean revB = false;
      if (railA.size() >= 2 && railB.size() >= 2) {
         // 同向齐射幻影剑禁止反转，仅当真实反向对穿时才反转防蝴蝶结扭结
         double dirCos = (prev.launchDir.lengthSqr() > 0.25 && curr.launchDir.lengthSqr() > 0.25)
            ? prev.launchDir.dot(curr.launchDir)
            : 1.0;
         if (dirCos < 0.0 && StarSeaVeilData.shouldReverseSecondRail(railA, railB)) {
            revB = true;
            Collections.reverse(railB);
         }
      }

      boolean compactFamily = curr.family == StarSeaVeilData.SwordFamily.HEAVY_RAIN
         || curr.family == StarSeaVeilData.SwordFamily.STORM
         || curr.family == StarSeaVeilData.SwordFamily.SPIRAL;
      float halfThick = compactFamily
         ? 0.30F
         : Mth.clamp(0.40F + (float)(startSep * 0.025), 0.40F, 0.68F);
      // 仅用于中腹 sin(πu)sin(πv) 轻柔星穹张力鼓包，双轨边界位移恒为 0，确保共享轨 100% 严丝合缝！
      float archHeight = compactFamily
         ? 0.22F
         : Mth.clamp(0.32F + (float)(startSep * 0.075), 0.32F, 0.92F);
      float duration = (curr.family == StarSeaVeilData.SwordFamily.BASIC) ? 4.4F : 3.5F;

      StarSeaVeilData.VeilPanel panel = new StarSeaVeilData.VeilPanel(
         this.nextPanelId++, VeilMode.SUMMONED_SWORD, railA, railB, prev, curr, revB,
         now, duration, halfThick, archHeight, 1.02F, this.nextSeed(), true, false
      );
      panel.splitSpanStart = compactFamily ? 3.5F : 4.8F;
      panel.splitSpanHard = compactFamily ? 6.8F : 9.2F;

      // 共享中剑自动无缝焊接：若上一面光幕的 B 轨正是当前面板的 A 轨（prev），则取消接缝内切裁边并去重中剑骨架
      StarSeaVeilData.VeilPanel lastPanel = this.lastSwordPanelByOwner.get(curr.ownerId);
      if (lastPanel != null && !lastPanel.expired(now) && lastPanel.liveSwordB == prev && !lastPanel.reverseB && !revB) {
         lastPanel.seamB = true;
         panel.seamA = true;
         panel.drawRailASkeleton = false;
      }
      this.lastSwordPanelByOwner.put(curr.ownerId, panel);

      prev.pairedIntoVeil = true;
      curr.pairedIntoVeil = true;
      this.addPanelWithCap(panel, now);
   }

   static StarSeaVeilData.SwordFamily classifyFamily(EntityAbstractSummonedSword sword) {
      if (sword instanceof EntityBlisteringSwords) {
         return StarSeaVeilData.SwordFamily.BLISTERING;
      }
      if (sword instanceof EntityHeavyRainSwords) {
         return StarSeaVeilData.SwordFamily.HEAVY_RAIN;
      }
      if (sword instanceof EntityStormSwords) {
         return StarSeaVeilData.SwordFamily.STORM;
      }
      if (sword instanceof EntitySpiralSwords) {
         return StarSeaVeilData.SwordFamily.SPIRAL;
      }
      return StarSeaVeilData.SwordFamily.BASIC;
   }

   static boolean isStandbyState(EntityAbstractSummonedSword sword, StarSeaVeilData.SwordFamily family) {
      if (sword.isPassenger()) {
         return true;
      }
      return switch (family) {
         case BLISTERING -> !((EntityBlisteringSwords)sword).itFired();
         case HEAVY_RAIN -> !((EntityHeavyRainSwords)sword).itFired();
         case STORM -> !((EntityStormSwords)sword).itFired();
         case SPIRAL -> !((EntitySpiralSwords)sword).itFired();
         case BASIC -> false;
      };
   }

   // ─────────────────────────── 4. 每 Tick 扫描更新、粒子抛洒与展示场 ───────────────────────────

   public void tick(@Nullable ClientLevel level) {
      float now = StellarisClock.renderTimeSeconds();
      if (level == null) {
         this.clear();
         return;
      }

      // 1. 扫描玩家周围 64 格内全部无尽星空幻影剑（兜底防止视锥边缘/尚未调用 render 时丢失初段轨迹）
      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null) {
         AABB box = mc.player.getBoundingBox().inflate(64.0);
         List<EntityAbstractSummonedSword> swords = level.getEntitiesOfClass(EntityAbstractSummonedSword.class, box);
         for (int i = 0; i < swords.size(); i++) {
            EntityAbstractSummonedSword sword = swords.get(i);
            if (!sword.isAlive() || !this.isStellarisOwnedSword(sword)) {
               continue;
            }
            StarSeaVeilData.TrackedSword tr = this.getOrCreateTrackedSword(sword, now);
            // 若该剑尚处于首次 tick 或视锥外尚未触发 Mixin render，先同步基线位姿防初帧朝向归零
            if ((now - tr.lastSeenSec) > 0.045F || tr.trail.isEmpty()) {
               tr.renderPos = sword.position();
               tr.yRot = sword.getYRot();
               tr.xRot = sword.getXRot();
               tr.roll = sword.getRoll();
               Entity hit = sword.getHitEntity();
               tr.hasHitEntity = hit != null;
               if (hit != null) {
                  tr.hitEntityYRot = hit.getYRot();
                  tr.offsetYaw = sword.getOffsetYaw();
               }
            }
            tr.lastSeenSec = now;
            tr.aliveInWorld = true;
            this.updateSwordFlightState(sword, tr, sword.position(), now);
         }
      }

      // 2. 更新追踪剑存续态并在剑体消散瞬间爆出精致菱晶碎钻
      var swordIt = this.trackedSwords.values().iterator();
      while (swordIt.hasNext()) {
         StarSeaVeilData.TrackedSword tr = swordIt.next();
         Entity ent = level.getEntity(tr.entityId);
         boolean stillAlive = ent != null && ent.isAlive() && (now - tr.lastSeenSec) < 0.35F;
         if (!stillAlive) {
            if (tr.aliveInWorld) {
               tr.aliveInWorld = false;
               tr.sealed = true;
               if (tr.sealedSec < 0.0F) {
                  tr.sealedSec = now;
               }
               StarSeaVeilRenderSupport.burstSwordShatterParticles(this, tr.renderPos, StellarisManager.particles());
            }
            // 已消失且轨迹余晖结束 → 回收
            if ((now - tr.lastSeenSec) > 3.6F) {
               if (this.lastLaunchedSwordByOwner.get(tr.ownerId) == tr) {
                  this.lastLaunchedSwordByOwner.remove(tr.ownerId);
               }
               swordIt.remove();
            }
         }
      }

      // 3. 同步动态双轨并淘汰过期光幕与展示剑
      Iterator<StarSeaVeilData.VeilPanel> pIt = this.panels.iterator();
      while (pIt.hasNext()) {
         StarSeaVeilData.VeilPanel panel = pIt.next();
         panel.syncLiveRails();
         if (panel.expired(now)) {
            pIt.remove();
         }
      }
      this.showcaseSwords.removeIf(s -> s.expired(now));
      this.starKnots.removeIf(k -> k.expired(now));
      this.impactRings.removeIf(r -> r.expired(now));

      var slashIt = this.lastSlashByOwner.values().iterator();
      while (slashIt.hasNext()) {
         if ((now - slashIt.next().bornSec) > 2.0F) {
            slashIt.remove();
         }
      }

      if (this.hasActiveVisuals()) {
         this.ensureEffectAlive();
      }
   }



   public float[] relightPosRadBuffer() {
      return this.relightPosRad;
   }

   public float[] relightColIntBuffer() {
      return this.relightColInt;
   }

   public int lastRelightCount() {
      return this.lastRelightCount;
   }

   /** 返回当前光幕系统对全局变形水平星芒（Anamorphic Streak，高阈值 2.75）的克制激励强度。 */
   public float currentOpticsStreakStrength() {
      float now = StellarisClock.renderTimeSeconds();
      float best = 0.0F;
      for (int i = 0; i < this.panels.size(); i++) {
         StarSeaVeilData.VeilPanel p = this.panels.get(i);
         if (p.expired(now)) {
            continue;
         }
         float fade = p.lifeFade(now);
         if (fade <= 0.05F) {
            continue;
         }
         float shuttleBoost = (p.revealFront(now) < 1.06F) ? 0.32F : ((p.mode == VeilMode.SLASH_COMBO) ? 0.16F : 0.22F);
         best = Math.max(best, shuttleBoost * fade);
      }
      for (int i = 0; i < this.starKnots.size(); i++) {
         best = Math.max(best, 0.30F * this.starKnots.get(i).strength(now));
      }
      for (int i = 0; i < this.impactRings.size(); i++) {
         float pr = this.impactRings.get(i).progress(now);
         if (pr >= 0.0F) {
            best = Math.max(best, 0.28F * (1.0F - pr));
         }
      }
      return best;
   }

   // ─────────────────────────── 6. 内部工具与状态诊断 ───────────────────────────

   void addPanelWithCap(StarSeaVeilData.VeilPanel panel, float now) {
      StellarisQuality.Spec spec = StellarisPipeline.INSTANCE.quality().effectiveSpec();
      int cap = spec.effectiveVeilMaxPanels(StellarisConfigSnapshot.current().starSeaVeilMaxPanels());
      int effectiveCap = Math.max(2, cap);

      int activeNotFading = 0;
      for (int i = 0; i < this.panels.size(); i++) {
         if (this.panels.get(i).quickFadeStartSec < 0.0F) {
            activeNotFading++;
         }
      }
      if (activeNotFading >= effectiveCap) {
         // 超出软上限：将最旧的非受保护光幕平滑快速淡出（0.35s），绝不 1 帧硬砍闪烁
         for (int i = 0; i < this.panels.size(); i++) {
            StarSeaVeilData.VeilPanel cand = this.panels.get(i);
            if (!cand.protectedCustom && cand.quickFadeStartSec < 0.0F) {
               cand.quickFadeStartSec = now;
               cand.quickFadeDurationSec = 0.35F;
               break;
            }
         }
      }
      // 物理硬保护上限防止极端并发内存膨胀
      while (this.panels.size() >= Math.max(effectiveCap + 6, 26)) {
         this.panels.remove(0);
      }
      this.panels.add(panel);
   }


   void ensureEffectAlive() {
      if (this.activeEffect == null || this.activeEffect.finished() || this.activeEffect.isCancelling()) {
         this.activeEffect = new StarSeaVeilFx();
         StellarisManager.add(this.activeEffect);
      } else {
         this.activeEffect.extendLife(24);
      }
   }

   void spawnStarKnot(Vec3 pos, float now, float durationSec, float radius, boolean loopingPulse) {
      if (this.starKnots.size() >= 12) {
         this.starKnots.remove(0);
      }
      this.starKnots.add(new StarSeaVeilData.StarKnot(pos, now, durationSec, radius, this.nextSeed(), loopingPulse));
   }

   void spawnImpactRing(Vec3 pos, Vec3 axisDir, float now, float durationSec, float maxRadius, boolean loopingDemo) {
      if (this.impactRings.size() >= 16) {
         this.impactRings.remove(0);
      }
      this.impactRings.add(new StarSeaVeilData.ImpactRing(pos, axisDir, now, durationSec, maxRadius, this.nextSeed(), loopingDemo));
   }


   public boolean hasActiveVisuals() {
      if (!this.panels.isEmpty() || !this.showcaseSwords.isEmpty() || !this.starKnots.isEmpty() || !this.impactRings.isEmpty()) {
         return true;
      }
      for (StarSeaVeilData.TrackedSword tr : this.trackedSwords.values()) {
         if (tr.aliveInWorld || (tr.launched && !tr.pairedIntoVeil && tr.trail.size() >= 2)) {
            return true;
         }
      }
      return false;
   }

   public int activePanelCount() {
      return this.panels.size();
   }

   public int activeKnotCount() {
      return this.starKnots.size();
   }

   public int activeImpactRingCount() {
      return this.impactRings.size();
   }

   public int activeSwordCount() {
      int n = this.showcaseSwords.size();
      for (StarSeaVeilData.TrackedSword tr : this.trackedSwords.values()) {
         if (tr.aliveInWorld) {
            n++;
         }
      }
      return n;
   }

   public void recordVanillaSwordIntercepted() {
      this.interceptedSwordRenders++;
   }

   public int interceptedSwordRenders() {
      return this.interceptedSwordRenders;
   }

   public void clear() {
      this.panels.clear();
      this.trackedSwords.clear();
      this.stellarisSwordIds.clear();
      this.lastSlashByOwner.clear();
      this.lastLaunchedSwordByOwner.clear();
      this.lastSwordPanelByOwner.clear();
      this.showcaseSwords.clear();
      this.starKnots.clear();
      this.impactRings.clear();
      this.lastRelightCount = 0;
      this.activeEffect = null;
   }



   float nextSeed() {
      this.seedCursor = this.seedCursor * 1664525 + 1013904223;
      return ((this.seedCursor >>> 8) & 0xFFFF) / 65536.0F;
   }


   public void emitVeilParticles(StellarisParticles particles) {
      StarSeaVeilRenderSupport.emitVeilParticles(this, particles);
   }

   public void tickFallback(ClientLevel level) {
      StarSeaVeilRenderSupport.tickFallback(this, level);
   }

   public void spawnShowcaseVeil(Vec3 feetPos, Vec3 lookDir) {
      StarSeaVeilRenderSupport.spawnShowcaseVeil(this, feetPos, lookDir);
   }

   public boolean buildFrameMesh(FxFrame frame, StarSeaVeilMeshBuilder builder, StellarisQuality.Spec spec) {
      return StarSeaVeilRenderSupport.buildFrameMesh(this, frame, builder, spec);
   }

   public int prepareRelightUniforms(FxFrame frame) {
      return StarSeaVeilRenderSupport.prepareRelightUniforms(this, frame);
   }
}
