package QWQ.QingYi.annihilationblade.annihilation_blade.render.dankong;

import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * 湮灭之刃 SE 1「断空·瞬狱终闪」四幕电影级时间轴与物理动势曲线（Step T3）。
 * <p>
 * 精确编排「破界立门 → 瞬狱连闪（实体滞留定格） → 纳刀 0ms 死寂呼吸拍 → 齐斩万界错位与实体同步一分为二 → 磁吸合缝余韵」：
 * <pre>
 *   sheatheT ∈ [0.0, 4.5)  : Act III 纳刀绝对死寂拍 —— 压暗蓄势、切线延伸、所有残影与目标切缝骤然绽亮
 *   sheatheT = 4.5         : 「咔！」合鞘齐斩爆点 —— 实体刚体一分为二、真实世界 3D 区块错位滑移、冲击帧 + Verlet 涟漪
 *   sheatheT ∈ [4.5, 9.0)  : 极速劈开滑移并短暂失重悬停（peak = 7.2t），断缝深渊星海完全裸露
 *   sheatheT ∈ [9.0, 16.5) : 真实世界刚体板块磁吸回弹「咔哒」合缝归位；实体由外缘晶化消散；残影自下而上烧蚀溶解
 *   sheatheT ∈ [16.5, 38]  : 空间断面门斜斩闭合、余韵星尘飘散与声场耳鸣平滑复原
 * </pre>
 */
public final class TerminusDankongPattern {
   /** 纳刀绝对死寂呼吸拍时长（tick，约 0.225 秒，凌厉干脆不拖沓）。 */
   public static final float SHEATHE_FREEZE_END = 4.5F;
   /** 世界切片与实体刚体错位达到峰值的时刻（相对 STOP 的 tick，90ms 轰然爆开！）。 */
   public static final float SLICE_PEAK_TICK = 6.3F;
   /** 世界板块在错位巅峰的失重悬停结束时刻。 */
   public static final float SLICE_HOLD_END = 10.2F;
   /** 世界板块磁吸合缝归位完毕的时刻。 */
   public static final float SLICE_REJOIN_END = 16.4F;
   /** 实体切片开始晶化消散的起点与终点。 */
   public static final float ENTITY_DISSOLVE_START = 12.2F;
   public static final float ENTITY_DISSOLVE_END = 26.5F;
   /** 因果骨骼残影开始自下而上烧蚀的起点与终点。 */
   public static final float GHOST_DISSOLVE_START = 9.0F;
   public static final float GHOST_DISSOLVE_END = 21.0F;
   /** 纳刀尾声总持续 tick。 */
   public static final int SHEATHE_EPILOGUE_TICKS = 38;
   /** 全屏多面切屏最多同时承载的生物锚定切线数（对齐旧版 MAX_SLICES = 8）。 */
   public static final int MAX_SCREEN_SLICES = 8;
   /** 纳刀齐斩单条无限切线全屏错位峰值（0.048F 爆裂多面错位，配厚实极夜黑缝与炽锐双唇极具撕裂感）。 */
   public static final float SLIP_MAX = 0.048F;
   /** 瞬闪期生物身上有限切线局部错位峰值（0.020F 令每刀空气撕裂与深渊切口清晰可感）。 */
   public static final float LOCAL_SLIP = 0.020F;

   private TerminusDankongPattern() {
   }

   /** 纳刀死寂拍保高光压暗与去色权重（0..1）：0→3.5t 快速压深，4.5t 爆裂后干脆解除。 */
   public static float freezeWeight(float sheatheT) {
      if (sheatheT < 0.0F) {
         return 0.0F;
      }
      if (sheatheT < SHEATHE_FREEZE_END) {
         float up = smoothstep(0.0F, 2.2F, sheatheT);
         return up * 0.92F;
      }
      return (1.0F - smoothstep(SHEATHE_FREEZE_END, SHEATHE_FREEZE_END + 3.2F, sheatheT)) * 0.62F;
   }

   /**
    * B2 真实世界 3D 板块错位滑移进度（0..1）：
    * 4.5t 瞬间急剧劈开至 1.0，7.4~10.6t 失重悬停展示立体断层，10.6~16.8t 阻尼磁吸合缝归位！
    */
   public static float worldSliceProgress(float sheatheT) {
      if (sheatheT < SHEATHE_FREEZE_END) {
         return 0.0F;
      }
      if (sheatheT < SLICE_PEAK_TICK) {
         float t = (sheatheT - SHEATHE_FREEZE_END) / (SLICE_PEAK_TICK - SHEATHE_FREEZE_END);
         // 急起缓停（前 35% 瞬间爆开 80%）
         float inv = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
         return 1.0F - inv * inv * inv;
      }
      if (sheatheT < SLICE_HOLD_END) {
         // 失重悬停中带极微阻尼颤动
         float holdT = (sheatheT - SLICE_PEAK_TICK) / (SLICE_HOLD_END - SLICE_PEAK_TICK);
         return 1.0F - 0.04F * holdT;
      }
      if (sheatheT < SLICE_REJOIN_END) {
         float t = (sheatheT - SLICE_HOLD_END) / (SLICE_REJOIN_END - SLICE_HOLD_END);
         // 磁吸加速合拢（先慢后急「咔哒」合缝）
         float snap = t * t * (2.2F - 1.2F * t);
         return Math.max(0.0F, 0.96F * (1.0F - Mth.clamp(snap, 0.0F, 1.0F)));
      }
      return 0.0F;
   }

   /** 世界切口锋芒高光强度（0..2.2）：死寂拍渐燃基准切线，爆点拉满，合缝后留短暂锋芒余晖。 */
   public static float worldEdgeGlow(float sheatheT) {
      if (sheatheT < 0.0F) {
         return 0.0F;
      }
      if (sheatheT < SHEATHE_FREEZE_END) {
         return 0.95F * smoothstep(0.6F, SHEATHE_FREEZE_END, sheatheT);
      }
      if (sheatheT < SLICE_PEAK_TICK) {
         return 2.10F;
      }
      if (sheatheT < SLICE_REJOIN_END) {
         return Mth.lerp((sheatheT - SLICE_PEAK_TICK) / (SLICE_REJOIN_END - SLICE_PEAK_TICK), 1.95F, 0.90F);
      }
      return 0.90F * (1.0F - smoothstep(SLICE_REJOIN_END, SLICE_REJOIN_END + 6.5F, sheatheT));
   }

   /** 齐斩爆点瞬时镜头闪裂脉冲（0..1，峰值在 4.5t）。 */
   public static float detonateFlash(float sheatheT) {
      if (sheatheT < SHEATHE_FREEZE_END || sheatheT > SHEATHE_FREEZE_END + 5.5F) {
         return 0.0F;
      }
      float dt = sheatheT - SHEATHE_FREEZE_END;
      return (float)Math.exp(-dt * 0.68);
   }

   /** A3 实体 3D 刚体一分为二错位进度（0 = 滞留定格微裂，1 = 130ms 暴烈弹裂错开）。 */
   public static float entitySplitProgress(float sheatheT, float staggerTicks) {
      if (sheatheT < 0.0F) {
         return 0.0F;
      }
      float t = sheatheT - (SHEATHE_FREEZE_END + staggerTicks);
      if (t <= 0.0F) {
         return 0.0F;
      }
      return Mth.clamp(t / 2.6F, 0.0F, 1.0F);
   }

   /**
    * 3D 生物斩痕的动态宽度倍率：刚劈中 0~2.0t 瞬态澎湃炸宽（1.72×）→ 2~5.5t 迅速收锋为厚实墨黑空间伤口 →
    * 纳刀死寂拍微张蓄压 → 齐斩爆点再次瞬间张裂至 1.80×，兼顾重斩爆发力与通透视野。
    */
   public static float slashWidthMultiplier(float localAge, float freezeW, float detFlash, float outro, boolean isTargetCut) {
      float freshBurst = isTargetCut ? (1.0F - smoothstep(0.35F, 3.2F, localAge)) : (1.0F - smoothstep(0.2F, 2.2F, localAge));
      float base = isTargetCut ? (0.64F + 1.08F * freshBurst * freshBurst) : (0.58F + 0.65F * freshBurst);
      return (base + freezeW * 0.42F + detFlash * 0.92F) * (0.45F + 0.55F * outro);
   }

   /**
    * 断空全链路爆裂镜头震动计算：
    * - 瞬闪连斩期：每刀命中瞬间注入 0~2.2t 干脆重击点震（0.62 峰值，不再是 0）；
    * - 纳刀齐斩爆点：爆发 0.90 强力冲击脉冲（经平方后约 1.8°~2.1° 护眼重震）。
    */
   public static float computeShake(float st, float ageF, int lastStrikeTick, float distAttn, float cancelFade) {
      if (distAttn <= 0.02F || cancelFade <= 0.01F) {
         return 0.0F;
      }
      float strikeDt = ageF - lastStrikeTick;
      float strikeKick = (st < 0.0F && strikeDt >= 0.0F && strikeDt < 2.2F)
         ? (0.62F * (1.0F - strikeDt / 2.2F) * (1.0F - strikeDt / 2.2F))
         : 0.0F;
      float det = detonateFlash(st);
      float sheatheKick = det * 0.90F;
      return Math.max(strikeKick, sheatheKick) * distAttn * cancelFade;
   }

   /**
    * 根据画质档位决定同屏最大 3D 刚体实体剖分数量。
    * 全面覆盖默认 maxTargets(48) + 沿途顺斩(24) = 72 目标，避免任何锁定或沿途波及敌人被裁掉而凭空隐形消失。
    */
   public static int maxSlicedTargets(QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality.Spec spec) {
      if (spec == null) {
         return 96;
      }
      return switch (spec.preset()) {
         case ULTIMATE -> 128;
         case CINEMATIC -> 96;
         case BALANCED -> 72;
         case FALLBACK -> 48;
      };
   }

   /** 取水平单位前向向量（忽略俯仰 pitch，避免低头/抬头施法时起点空间门偏入地下或嵌进玩家身体）。 */
   public static Vector3f horizontalForward(Vector3f look) {
      Vector3f h = new Vector3f(look.x, 0.0F, look.z);
      if (h.lengthSquared() < 1.0E-4F) {
         return new Vector3f(0.0F, 0.0F, 1.0F);
      }
      return h.normalize();
   }

   /**
    * 判断一座中途穿刺副门是否会挡住玩家返回原点后的正前方视野：
    * 距离原点不足 4.5m，或落入原点正前方 11m 内的视线走廊时返回 true（直接跳过生成）。
    */
   public static boolean isPortalObstructingReturnView(
      net.minecraft.world.phys.Vec3 portalPos,
      net.minecraft.world.phys.Vec3 originChest,
      Vector3f horizLook
   ) {
      double dx = portalPos.x - originChest.x;
      double dy = portalPos.y - originChest.y;
      double dz = portalPos.z - originChest.z;
      double dist2 = dx * dx + dy * dy + dz * dz;
      if (dist2 < 4.5 * 4.5) {
         return true;
      }
      double dist = Math.sqrt(dist2);
      double fwd = dx * horizLook.x + dz * horizLook.z;
      return fwd > 0.0 && dist < 11.0 && (fwd / dist) > 0.52;
   }

   /** 近相机平滑淡出系数：用于 3D 斩线与残影防第一人称贴脸遮眼，旁观者与中远视角 100% 不受影响。 */
   public static float nearCameraFade(
      QWQ.QingYi.annihilationblade.render_engine.FxFrame frame,
      net.minecraft.world.phys.Vec3 worldPos,
      float fadeStart,
      float fadeEnd
   ) {
      float d = (float)worldPos.distanceTo(frame.camera);
      return smoothstep(fadeStart, fadeEnd, d);
   }

   /**
    * 严格将一段真实 3D 生物身体切线段投影至屏幕 UV（绝不伪造屏幕正中央假斩线！）。
    * 若任一端点在相机背后、整段落在视口外或长度过短，返回 {@code null}；
    * 返回数组格式 {@code [ax, ay, bx, by, influence, screenLen]}，用于只在视野/旁光中的生物身上施加局部切口张力。
    */
   @javax.annotation.Nullable
   public static float[] projectEntityScreenCut(
      QWQ.QingYi.annihilationblade.render_engine.FxFrame frame,
      net.minecraft.world.phys.Vec3 worldA,
      net.minecraft.world.phys.Vec3 worldB,
      net.minecraft.world.phys.Vec3 targetCenter
   ) {
      float[] uvA = frame.screenUv(worldA);
      float[] uvB = frame.screenUv(worldB);
      if (uvA == null || uvB == null) {
         return null;
      }
      boolean aOut = uvA[0] < -0.15F || uvA[0] > 1.15F || uvA[1] < -0.15F || uvA[1] > 1.15F;
      boolean bOut = uvB[0] < -0.15F || uvB[0] > 1.15F || uvB[1] < -0.15F || uvB[1] > 1.15F;
      if (aOut && bOut) {
         return null;
      }
      float dx = uvB[0] - uvA[0];
      float dy = uvB[1] - uvA[1];
      float len = (float)Math.sqrt(dx * dx + dy * dy);
      if (len < 0.014F) {
         return null;
      }
      // 仅在极端贴脸（<1.4m）温和收敛，保持 1.4~2.2m 近身一刀的凌厉爆裂感
      float camDist = (float)targetCenter.distanceTo(frame.camera);
      float nearCalm = 0.62F + 0.38F * smoothstep(0.85F, 1.95F, camDist);
      float influence = Math.min(1.0F, len * 4.8F) * nearCalm;
      return new float[]{uvA[0], uvA[1], uvB[0], uvB[1], influence, len};
   }

   /**
    * 为单个被斩目标构造 2 道贴身交叉短斩端点（继承旧版 SUB_SLASHES = 2 瞬狱连斩层次，气势凌厉且不挡屏幕中心）。
    * 返回长度 4 数组：{subA0, subB0, subA1, subB1}。
    */
   public static net.minecraft.world.phys.Vec3[] buildCrossSubCutSegments(
      net.minecraft.world.phys.Vec3 targetCenter,
      Vector3f slashNormal,
      Vector3f slashTangent,
      float bodyW,
      float bodyH,
      float scale,
      int seed
   ) {
      double subHalfLen = (0.58 + Math.min(0.75, Math.max(bodyW * 0.65, bodyH * 0.32))) * scale;
      net.minecraft.world.phys.Vec3[] out = new net.minecraft.world.phys.Vec3[4];
      for (int k = 0; k < 2; k++) {
         // 与主斩成 ±60°~74° 交叉角，略微沿切向错开生物胸腹上下
         float ang = (k == 0 ? 1.0F : -1.0F) * (1.06F + ((seed + k * 3) & 3) * 0.075F);
         float c = (float)Math.cos(ang), s = (float)Math.sin(ang);
         float dx = slashTangent.x * c + slashNormal.x * s;
         float dy = slashTangent.y * c + slashNormal.y * s;
         float dz = slashTangent.z * c + slashNormal.z * s;
         float shift = (k == 0 ? 0.14F : -0.14F) * Math.max(0.6F, bodyH * 0.35F);
         net.minecraft.world.phys.Vec3 sc = targetCenter.add(slashNormal.x * shift, slashNormal.y * shift, slashNormal.z * shift);
         out[k * 2]     = sc.add(-dx * subHalfLen, -dy * subHalfLen, -dz * subHalfLen);
         out[k * 2 + 1] = sc.add(dx * subHalfLen, dy * subHalfLen, dz * subHalfLen);
      }
      return out;
   }

   /**
    * 从视野内候选生物切线中择优选出最多 {@code maxCount} 条方向分散、不重合堆叠的切屏线：
    * 避免多只扎堆怪的切线叠在同一条直线上糊成粗条，确保纳刀齐斩呈现棱角分明的多边形破碎镜面构图！
    */
   public static void selectDiverseScreenCuts(
      java.util.List<float[]> candidates,
      java.util.List<float[]> out,
      int maxCount
   ) {
      if (candidates.isEmpty() || maxCount <= 0) {
         return;
      }
      candidates.sort(java.util.Comparator.comparingDouble((float[] c) -> c[8]).reversed());
      java.util.List<float[]> deferred = new java.util.ArrayList<>();
      for (int i = 0; i < candidates.size() && out.size() < maxCount; i++) {
         float[] cand = candidates.get(i);
         if (isNearlyCollinearWithAny(cand, out)) {
            deferred.add(cand);
         } else {
            out.add(cand);
         }
      }
      for (int i = 0; i < deferred.size() && out.size() < maxCount; i++) {
         out.add(deferred.get(i));
      }
   }

   private static boolean isNearlyCollinearWithAny(float[] cand, java.util.List<float[]> chosen) {
      float dx = cand[2] - cand[0], dy = cand[3] - cand[1];
      float len = (float)Math.sqrt(dx * dx + dy * dy);
      if (len < 1.0E-4F) return true;
      dx /= len; dy /= len;
      float mx = (cand[0] + cand[2]) * 0.5F, my = (cand[1] + cand[3]) * 0.5F;
      for (int i = 0; i < chosen.size(); i++) {
         float[] ex = chosen.get(i);
         float edx = ex[2] - ex[0], edy = ex[3] - ex[1];
         float elen = (float)Math.sqrt(edx * edx + edy * edy);
         if (elen < 1.0E-4F) continue;
         edx /= elen; edy /= elen;
         float cross = Math.abs(dx * edy - dy * edx);
         float perpDist = Math.abs((mx - ex[0]) * (-edy) + (my - ex[1]) * edx);
         if (cross < 0.18F && perpDist < 0.045F) {
            return true;
         }
      }
      return false;
   }

   /** 实体切片末端晶化烧蚀进度（0..1，留足时间展示大错位深渊断面再果断炸散）。 */
   public static float entityDissolveProgress(float sheatheT, float staggerTicks) {
      if (sheatheT < 0.0F) {
         return 0.0F;
      }
      return smoothstep(ENTITY_DISSOLVE_START + staggerTicks, ENTITY_DISSOLVE_END + staggerTicks, sheatheT);
   }

   /** B3 因果骨骼残影自下而上烧蚀溶解进度（0..1）。 */
   public static float ghostDissolveProgress(float sheatheT, float orderRatio01) {
      if (sheatheT < 0.0F) {
         return 0.0F;
      }
      float delay = orderRatio01 * 4.5F;
      return smoothstep(GHOST_DISSOLVE_START + delay, GHOST_DISSOLVE_END + delay, sheatheT);
   }

   /** 起点空间断面门展开度：开场迅速全开 -> 瞬闪期收窄为脉动空间锚缝 -> 纳刀前复张 -> 齐斩后斜斩合缝。 */
   public static float originPortalOpen(float ageTicks, float sheatheT) {
      float intro = smoothstep(0.0F, 3.2F, ageTicks);
      float anchorNarrow = 1.0F - 0.56F * smoothstep(5.5F, 11.0F, ageTicks);
      float open = intro * anchorNarrow;
      if (sheatheT >= 0.0F) {
         float reopen = smoothstep(0.0F, 3.5F, sheatheT) * 0.52F;
         float close = 1.0F - smoothstep(SLICE_HOLD_END + 2.0F, SLICE_REJOIN_END + 4.5F, sheatheT);
         open = Mth.clamp(open + reopen, 0.0F, 1.05F) * close;
      }
      return Mth.clamp(open, 0.0F, 1.05F);
   }

   /** 根据主斩向向量构造稳健倾斜的 3D 居合切割平面法线（保证斜角 26°~42° 具备强烈立体构图张力）。 */
   public static Vector3f buildSlashPlaneNormal(Vector3f slashDir, float tiltRollRad) {
      Vector3f fwd = new Vector3f(slashDir);
      if (fwd.lengthSquared() < 1.0E-4F) {
         fwd.set(0.0F, 0.0F, 1.0F);
      } else {
         fwd.normalize();
      }
      Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f right = new Vector3f(fwd).cross(up);
      if (right.lengthSquared() < 1.0E-4F) {
         right.set(1.0F, 0.0F, 0.0F);
      } else {
         right.normalize();
      }
      Vector3f realUp = new Vector3f(right).cross(fwd).normalize();
      float c = (float)Math.cos(tiltRollRad);
      float s = (float)Math.sin(tiltRollRad);
      return new Vector3f(
         realUp.x * c + right.x * s,
         realUp.y * c + right.y * s,
         realUp.z * c + right.z * s
      ).normalize();
   }

   /** 纳刀齐斩爆点向全切面喷涌空间棱晶与流线粒子，从 TerminusDankongFx 抽离以保持类体精炼。 */
   public static void emitSheatheAnchorBurst(
      QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles particles,
      net.minecraft.util.RandomSource random,
      net.minecraft.world.phys.Vec3 anchor,
      Vector3f slideDir,
      Vector3f planeNormal,
      float scale,
      int colCyan,
      int colSilver,
      int colIndigo,
      int colMag
   ) {
      Vector3f uAxis = new Vector3f(slideDir);
      Vector3f vAxis = new Vector3f(planeNormal).cross(uAxis).normalize();
      for (int i = 0; i < 200; i++) {
         float du = (random.nextFloat() - 0.5F) * 20.0F * scale;
         float dv = (random.nextFloat() - 0.5F) * 12.0F * scale;
         double px = anchor.x + uAxis.x * du + vAxis.x * dv;
         double py = anchor.y + uAxis.y * du + vAxis.y * dv;
         double pz = anchor.z + uAxis.z * du + vAxis.z * dv;
         float speed = 0.52F + random.nextFloat() * 1.18F;
         float sign = (random.nextFloat() < 0.70F) ? 1.0F : -1.0F;
         float vx = uAxis.x * speed * sign + planeNormal.x * (random.nextFloat() - 0.5F) * 0.32F;
         float vy = uAxis.y * speed * sign + 0.08F + planeNormal.y * (random.nextFloat() - 0.5F) * 0.32F;
         float vz = uAxis.z * speed * sign + planeNormal.z * (random.nextFloat() - 0.5F) * 0.32F;
         boolean streak = (i % 2 == 0);
         boolean sparkCore = (i % 9 == 0);
         int rgb = (i % 6 == 0) ? colMag : ((i % 3 == 0) ? colSilver : ((i % 2 == 0) ? colCyan : colIndigo));
         particles.spawn(
            px, py, pz, vx, vy, vz, anchor.x, anchor.y, anchor.z, planeNormal.x, planeNormal.y, planeNormal.z,
            0.018F, streak ? 0.068F : (sparkCore ? 0.075F : 0.056F), streak ? 7.2F : 0.85F, rgb, streak ? 5.6F : 3.6F, 16 + random.nextInt(14),
            QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles.Operator.ZERO_G_DRIFT,
            streak ? QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles.Shape.VELOCITY_STREAK
                   : (sparkCore ? QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles.Shape.STAR_CORE
                                : QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles.Shape.DIAMOND_CRYSTAL)
         );
      }
   }

   /** 沿瞬闪或实体劈裂切口高速单向飙射刀花拉丝与爆裂空间棱晶（75% 沿刀刃切出方向猛冲，强力交代斩击动量！）。 */
   public static void emitCutCrystalBurst(
      QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles particles,
      net.minecraft.util.RandomSource random,
      net.minecraft.world.phys.Vec3 center,
      Vector3f normal,
      Vector3f tangent,
      int count,
      float minSpd,
      float maxSpd,
      int colCyan,
      int colSilver,
      int colMag
   ) {
      Vector3f cross = new Vector3f(normal).cross(tangent);
      if (cross.lengthSquared() < 1.0E-5F) cross.set(0.0F, 0.0F, 1.0F); else cross.normalize();
      for (int i = 0; i < count; i++) {
         // 75% 顺刀刃切出主方向单向飙射，25% 反向回溅，彻底告别慢漂雪花感
         float sgn = (i % 4 != 0) ? 1.0F : -1.0F;
         boolean streak = (i % 3 != 2);
         float sp = (minSpd + random.nextFloat() * (maxSpd - minSpd)) * (streak ? 1.85F : 1.15F);
         float nSpread = (random.nextFloat() - 0.5F) * (streak ? 0.42F : 0.68F);
         float cSpread = (random.nextFloat() - 0.5F) * 0.36F;
         float vx = tangent.x * sp * sgn + normal.x * nSpread + cross.x * cSpread;
         float vy = tangent.y * sp * sgn + normal.y * nSpread + cross.y * cSpread + 0.08F;
         float vz = tangent.z * sp * sgn + normal.z * nSpread + cross.z * cSpread;
         particles.spawn(
            center.x, center.y, center.z, vx, vy, vz, center.x, center.y, center.z, normal.x, normal.y, normal.z,
            0.016F, streak ? 0.068F : 0.058F, streak ? 7.8F : 1.15F,
            (i % 5 == 0) ? colMag : ((i & 1) == 0 ? colCyan : colSilver), streak ? 5.8F : 4.2F, 12 + random.nextInt(10),
            QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles.Operator.ZERO_G_DRIFT,
            streak ? QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles.Shape.VELOCITY_STREAK
                   : QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   /** 构造与切面法线及瞬闪前进方向双正交的单位斩切切向向量。 */
   public static Vector3f buildSlashTangent(Vector3f slashNormal, Vector3f travelDir) {
      Vector3f tangent = new Vector3f(slashNormal).cross(travelDir);
      if (tangent.lengthSquared() < 1.0E-4F) {
         tangent.set(1.0F, 0.0F, 0.0F);
      } else {
         tangent.normalize();
      }
      return tangent;
   }

   /** 为单个目标计算凌厉大跨度 3D 居合斩痕端点（气势贯透生物躯干两侧且不乱划屏幕中心）。 */
   public static net.minecraft.world.phys.Vec3[] buildEntityCutSegment(
      net.minecraft.world.phys.Vec3 targetCenter,
      Vector3f slashTangent,
      float bodyW,
      float bodyH,
      float scale
   ) {
      double halfLen = (0.82 + Math.min(1.08, Math.max(bodyW * 0.88, bodyH * 0.48))) * scale;
      net.minecraft.world.phys.Vec3 cutA = targetCenter.add(-slashTangent.x * halfLen, -slashTangent.y * halfLen, -slashTangent.z * halfLen);
      net.minecraft.world.phys.Vec3 cutB = targetCenter.add(slashTangent.x * halfLen, slashTangent.y * halfLen, slashTangent.z * halfLen);
      return new net.minecraft.world.phys.Vec3[]{cutA, cutB};
   }

   /** 将断空四幕爆裂光学参数（星芒、强瞬闪脉冲、深死寂压暗、高反差冷靛冲击帧与压强爆发 FOV）写入共享 {@code OpticsState}。 */
   public static void applyOptics(
      QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState optics,
      float st,
      float ageF,
      int lastStrikeTick,
      boolean localCaster,
      float distAttn,
      float cancelFade,
      float bp
   ) {
      if (distAttn <= 0.02F || cancelFade <= 0.01F) {
         return;
      }
      float freezeW = freezeWeight(st);
      float detFlash = detonateFlash(st);
      float strikeDt = ageF - lastStrikeTick;
      float strikePulse = (st < 0.0F && strikeDt >= 0.0F && strikeDt < 3.2F) ? (1.0F - strikeDt / 3.2F) : 0.0F;
      float strikeSharp = strikePulse * strikePulse;

      // 水平变形星芒（全冷靛空间冰青 -> 蓝图态纯瓷白）
      float streak = (st < 0.0F ? (0.42F + 0.88F * strikePulse) : (0.78F * freezeW + 1.65F * detFlash)) * distAttn * cancelFade;
      if (streak > optics.streakStrength) {
         optics.streakStrength = streak;
         optics.streakThreshold = 1.48F;
         if (bp > 0.5F) {
            optics.streakTintR = 0.96F; optics.streakTintG = 0.98F; optics.streakTintB = 1.00F;
         } else {
            optics.streakTintR = 0.28F; optics.streakTintG = 0.90F; optics.streakTintB = 1.00F;
         }
      }

      // 第一人称瞬闪重击打击感：短促干脆的径向冲刺模糊 + 冷色撕裂色差 + FOV 冲击 + 瞬时高能刀闪
      if (strikePulse > 0.01F && localCaster) {
         optics.zoomBlur = Math.max(optics.zoomBlur, strikePulse * 0.28F * cancelFade);
         optics.aberration = Math.max(optics.aberration, strikePulse * 0.44F * cancelFade);
         optics.fovKick += 0.038F * strikePulse * cancelFade;
         optics.flash = Math.max(optics.flash, 0.095F * strikeSharp * cancelFade);
         optics.flashR = 0.68F; optics.flashG = 0.95F; optics.flashB = 1.00F;
         optics.bloomMultiplier = Math.max(optics.bloomMultiplier, 1.0F + 0.28F * strikePulse * cancelFade);
      }

      // 纳刀死寂拍保高光极冷黑丝绒深压暗帷幕 + 强抽色 + FOV 深内收蓄压（-5.8%）
      if (freezeW > 0.01F) {
         optics.desaturate = Math.max(optics.desaturate, freezeW * 0.92F * distAttn * cancelFade);
         optics.selectiveDarkVeil = Math.max(optics.selectiveDarkVeil, freezeW * 0.76F * distAttn * cancelFade);
         optics.vignette = Math.max(optics.vignette, freezeW * 0.54F * distAttn * cancelFade);
         optics.vignetteR = 0.006F; optics.vignetteG = 0.014F; optics.vignetteB = 0.048F;
         optics.fovKick -= 0.058F * freezeW * distAttn * cancelFade;
      }

      // 齐斩爆点：冷靛专属 DANKONG_SNAP 高反差冲击帧（仅施法者生效，严格遵循 OFF/SAFE/FULL 光敏分级）
      if (st >= SHEATHE_FREEZE_END && st < SHEATHE_FREEZE_END + 5.2F) {
         float elapsedSec = (st - SHEATHE_FREEZE_END) * 0.05F;
         // 前 110ms 保持饱和打击平台再快速退潮，确保 SAFE/FULL 都能炸出震撼斩杀顿挫感
         float env = elapsedSec < 0.11F ? 1.0F : Mth.clamp(1.0F - (elapsedSec - 0.11F) / 0.15F, 0.0F, 1.0F);
         float strength = env * distAttn * cancelFade;
         if (localCaster && strength > optics.impactStrength) {
            optics.impactPreset = QWQ.QingYi.annihilationblade.render_engine.optics.ImpactFrameSequencer.Preset.DANKONG_SNAP;
            optics.impactElapsedSeconds = elapsedSec;
            optics.impactStrength = strength;
         }
      }

      if (detFlash > 0.01F) {
         optics.zoomBlur = Math.max(optics.zoomBlur, detFlash * 0.48F * distAttn * cancelFade);
         optics.aberration = Math.max(optics.aberration, detFlash * 0.84F * distAttn * cancelFade);
         optics.bloomMultiplier = Math.max(optics.bloomMultiplier, 1.0F + 0.62F * detFlash * distAttn * cancelFade);
         optics.flash = Math.max(optics.flash, 0.18F * detFlash * detFlash * distAttn * cancelFade);
         optics.flashR = 0.82F; optics.flashG = 0.97F; optics.flashB = 1.00F;
         optics.fovKick += 0.072F * detFlash * distAttn * cancelFade;
         optics.rollKickDeg += 3.35F * detFlash * distAttn * cancelFade;
      }
   }

   /** 构造 Stage 4 双输出（outColor + outEmit）B2 真 3D 世界空间切片 × 8 线多面切屏合成 Pass。 */
   public static QWQ.QingYi.annihilationblade.render_engine.EnginePass createWorldSlicePass(
      QWQ.QingYi.annihilationblade.render_engine.FxFrame frame,
      net.minecraft.world.phys.Vec3 sliceWorldAnchor,
      Vector3f mainPlaneNormal,
      @javax.annotation.Nullable Vector3f subPlaneNormal,
      float scale,
      float slideProg,
      float freezeW,
      float glow,
      float detFlash,
      float magPulse,
      float bpMix,
      float distAttn,
      float cancelFade,
      float gapStrength,
      java.util.List<float[]> scrCuts
   ) {
      org.joml.Matrix4f matA = new org.joml.Matrix4f(), matB = new org.joml.Matrix4f();
      org.joml.Matrix4f matC = new org.joml.Matrix4f(), matD = new org.joml.Matrix4f();
      packScreenCuts(scrCuts, matA, matB, matC, matD);
      int cutCount = Math.min(MAX_SCREEN_SLICES, scrCuts.size());
      boolean trackA = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.lastTrack()
         == QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.ActiveTrack.GEOMETRY_MIXIN;
      float relAncX = (float)(sliceWorldAnchor.x - frame.camera.x);
      float relAncY = (float)(sliceWorldAnchor.y - frame.camera.y);
      float relAncZ = (float)(sliceWorldAnchor.z - frame.camera.z);
      boolean wsActive = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.isActive();
      float radius = wsActive ? QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.effectRadius()
         : (36.0F * Math.max(0.85F, Math.min(1.4F, scale)));
      int pCount = wsActive ? QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.planeCount()
         : (subPlaneNormal != null ? 2 : 1);
      float d0x = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispX(0);
      float d0y = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispY(0);
      float d0z = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispZ(0);
      float d1x = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispX(1);
      float d1y = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispY(1);
      float d1z = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispZ(1);
      float d2x = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispX(2);
      float d2y = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispY(2);
      float d2z = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispZ(2);
      float d3x = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispX(3);
      float d3y = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispY(3);
      float d3z = QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController.sectorDispZ(3);
      float n0x = mainPlaneNormal.x, n0y = mainPlaneNormal.y, n0z = mainPlaneNormal.z;
      float n1x = subPlaneNormal != null ? subPlaneNormal.x : 0.0F;
      float n1y = subPlaneNormal != null ? subPlaneNormal.y : 1.0F;
      float n1z = subPlaneNormal != null ? subPlaneNormal.z : 0.0F;

      return new QWQ.QingYi.annihilationblade.render_engine.EnginePass(
         QWQ.QingYi.annihilationblade.render_engine.EnginePass.Kind.SCENE,
         () -> QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders.dankongWorldSlice,
         shader -> {
            shader.safeGetUniform("SliceAnchorRad").set(relAncX, relAncY, relAncZ, radius);
            shader.safeGetUniform("SlicePlane0").set(n0x, n0y, n0z, 0.0F);
            shader.safeGetUniform("SlicePlane1").set(n1x, n1y, n1z, 0.0F);
            shader.safeGetUniform("SliceDisp0").set(d0x, d0y, d0z, (float)pCount);
            shader.safeGetUniform("SliceDisp1").set(d1x, d1y, d1z, slideProg * cancelFade);
            shader.safeGetUniform("SliceDisp2").set(d2x, d2y, d2z, freezeW * distAttn * cancelFade);
            shader.safeGetUniform("SliceDisp3").set(d3x, d3y, d3z, glow * cancelFade);
            shader.safeGetUniform("SliceVisualMeta").set(trackA ? 1.0F : 0.0F, magPulse, bpMix, detFlash * distAttn * cancelFade);
            shader.safeGetUniform("ScreenCutsA").set(matA);
            shader.safeGetUniform("ScreenCutsB").set(matB);
            shader.safeGetUniform("ScreenCutsC").set(matC);
            shader.safeGetUniform("ScreenCutsD").set(matD);
            shader.safeGetUniform("ScreenSliceMeta").set((float)cutCount, gapStrength, cancelFade * (1.0F + 0.30F * detFlash), 0.0F);
         }, null, null
      );
   }

   /** 将最多 8 条视口切线打包写入 4 个 mat4（每条占 2 列：col0=(ax,ay,bx,by), col1=(slip,edgeW,infMode,glow)）。 */
   public static void packScreenCuts(
      java.util.List<float[]> rawCuts,
      org.joml.Matrix4f outA,
      org.joml.Matrix4f outB,
      org.joml.Matrix4f outC,
      org.joml.Matrix4f outD
   ) {
      float[][] buf = new float[4][16];
      int n = Math.min(MAX_SCREEN_SLICES, rawCuts.size());
      for (int i = 0; i < n; i++) {
         float[] c = rawCuts.get(i);
         float[] dst = buf[i / 2];
         int base = (i % 2) * 8;
         System.arraycopy(c, 0, dst, base, 8);
      }
      outA.set(buf[0]);
      outB.set(buf[1]);
      outC.set(buf[2]);
      outD.set(buf[3]);
   }

   public static float smoothstep(float edge0, float edge1, float x) {
      if (edge1 <= edge0) {
         return x >= edge1 ? 1.0F : 0.0F;
      }
      float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
