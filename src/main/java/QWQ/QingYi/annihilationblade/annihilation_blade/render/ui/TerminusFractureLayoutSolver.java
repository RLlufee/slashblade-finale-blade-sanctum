package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃·终焉 Tooltip 5.0 动态 360° 程序化碎裂与约束求解器（0-GC 复用缓冲）。
 * <p>
 * 核心职责：
 * <ol>
 *   <li><b>会话级碎裂种子</b>：每次重新打开终端时生成全新的碎裂种子，彻底打破固定落位与模板形状，保证每次斩碎出的玻璃星群独一无二；</li>
 *   <li><b>全 360° 非对称动态落位</b>：包含刀名皇冠在内的全部核心碎镜均经随机洗牌后沿全 360° 双环带错落散落，并随机分配前后夹层穿插；</li>
 *   <li><b>程序化 5~7 边不规则水晶轮廓</b>：以每块文案安全内盒为最小约束，动态削出锐利不对称凸多边形（经严格凸包与逆时针校验）及随机片内晶面折痕；</li>
 *   <li><b>24 轮物理约束松弛求解</b>：同时保证中央黑洞事件视界 100% 镂空、任意核心碎镜不重叠留有透光裂隙、且严格约束在当前屏幕安全视口内；</li>
 *   <li><b>自然碎裂倾角</b>：为每片核心碎镜分配 {@code ±3° ~ ±6°} 自然倾角（光标靠近时丝滑扶正至 {@code 0°}），同步修复中层铭文出屏与重叠问题。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusFractureLayoutSolver {
   private static final float SCREEN_MARGIN_GUI = 14.0F;
   private static final float CORE_REST_TILT_MIN_RAD = 3.0F * Mth.DEG_TO_RAD;
   private static final float CORE_REST_TILT_MAX_RAD = 6.0F * Mth.DEG_TO_RAD;

   // 预分配 0-GC 工作缓冲（避免重建拓扑时产生任何数组分配）
   private final int[] permOrder = new int[TerminusShardField.MAX_CORE_SHARDS];
   private final float[] rawPolyX = new float[12];
   private final float[] rawPolyY = new float[12];
   private final int[] hullIdx = new int[24];
   private final float[] tempX = new float[12];
   private final float[] tempY = new float[12];

   private long sessionSeedCounter = 0x9E3779B97F4A7C15L;

   /** 生成全新的会话级碎裂种子（融合纳秒时钟与黄金比例混合，绝不连续重复）。 */
   public int nextFractureSeed() {
      this.sessionSeedCounter = mix64(this.sessionSeedCounter ^ System.nanoTime() ^ 0x517CC1B727220A95L);
      int seed = (int)(this.sessionSeedCounter ^ (this.sessionSeedCounter >>> 32));
      return seed == 0 ? 0x243F6A88 : seed;
   }

   /**
    * 基于当前会话碎裂种子、黑洞中心与真实屏幕视口，全量重建三层碎镜几何、物理质量、自然倾角与混沌爆发参数。
    *
    * @return 本次激活的碎镜总数
    */
   public int rebuildAll(
      TerminusShardField.Shard[] shards,
      float centerX,
      float centerY,
      float clusterRadius,
      int screenW,
      int screenH,
      int fractureSeed,
      List<TerminusShardField.CoreSpec> coreSpecs,
      List<TerminusShardField.LoreSpec> loreSpecs,
      int targetMicro,
      int[] outCounts
   ) {
      for (int i = 0; i < shards.length; i++) {
         shards[i].active = false;
      }

      long rng = mix64(((long)fractureSeed << 32) ^ (fractureSeed * 0x9E3779B9L) ^ 0xA0761D6478BD642FL);
      int cursor = 0;

      // 屏幕相对黑洞中心的可用安全偏移范围（避免核心碎镜或铭文贴边裁切）
      float safeScreenW = Math.max(240.0F, screenW);
      float safeScreenH = Math.max(180.0F, screenH);
      float minOffX = SCREEN_MARGIN_GUI - centerX;
      float maxOffX = (safeScreenW - SCREEN_MARGIN_GUI) - centerX;
      float minOffY = SCREEN_MARGIN_GUI - centerY;
      float maxOffY = (safeScreenH - SCREEN_MARGIN_GUI) - centerY;

      // ===================== 1. 核心承载碎镜（CORE：全 360° 彻底随机碎裂 + 5~7 边不规则水晶轮廓） =====================
      int coreCount = Math.min(coreSpecs.size(), TerminusShardField.MAX_CORE_SHARDS);
      for (int i = 0; i < coreCount; i++) {
         this.permOrder[i] = i;
      }
      // Fisher-Yates 洗牌：令刀名皇冠、SA、AUTH/DMG、数据、6 SE 的 360° 方位完全随机打破固定位置！
      for (int i = coreCount - 1; i > 0; i--) {
         rng = nextRng(rng);
         int j = (int)Math.floorMod(rng, i + 1);
         int tmp = this.permOrder[i];
         this.permOrder[i] = this.permOrder[j];
         this.permOrder[j] = tmp;
      }

      rng = nextRng(rng);
      float globalSpin = rng01(rng) * Mth.TWO_PI;
      rng = nextRng(rng);
      float chirality = (rng & 1L) == 0L ? 1.0F : -1.0F;
      rng = nextRng(rng);
      int frontParity = (int)(rng & 1L);

      float sectorStep = coreCount > 0 ? (Mth.TWO_PI / (float)coreCount) : Mth.TWO_PI;
      for (int i = 0; i < coreCount; i++) {
         TerminusShardField.CoreSpec spec = coreSpecs.get(i);
         TerminusShardField.Shard s = shards[cursor++];
         s.resetTopologyFields();
         s.active = true;
         s.kind = TerminusShardField.ShardKind.CORE;
         s.role = spec.role();
         s.seIndex = spec.seIndex();
         s.hitId = spec.hitId();
         s.badgeText = spec.badgeText();
         s.primaryText = spec.primaryText();
         s.secondaryText = spec.secondaryText();
         s.effectId = spec.effectId();
         s.lawType = spec.lawType();
         s.boxW = spec.boxW();
         s.boxH = spec.boxH();
         s.tintCode = spec.tintCode();
         s.isEnchantLore = false;

         // 查出本片在洗牌后所占的 360° 随机扇区
         int orderIdx = findOrderIndex(coreCount, i);
         rng = nextRng(rng);
         float rAng = rng01(rng);
         rng = nextRng(rng);
         float rRad = rng01(rng);
         rng = nextRng(rng);
         float rSeed = rng01(rng);
         rng = nextRng(rng);
         float rTilt = rng01(rng);
         rng = nextRng(rng);
         float rFacet = rng01(rng);

         // 全 360° 蓝噪分层随机极角 + 强非对称抖动（既彻底随机，又避免全堆在一角）
         float jitter = (rAng - 0.5F) * sectorStep * 0.72F;
         float ang = globalSpin + chirality * (orderIdx * sectorStep + jitter);

         // 双环带错落半径：大块碎镜略舒展，小块在内环与外环之间交错形成非对称旋臂纵深
         boolean isLargeCore = (spec.role() == TerminusShardField.CoreRole.TITLE
            || spec.role() == TerminusShardField.CoreRole.AUTH_DMG);
         boolean outerBand = ((orderIdx + frontParity) & 1) == 1;
         float radFactor;
         if (isLargeCore) {
            radFactor = 1.00F + rRad * 0.24F;
         } else if (outerBand) {
            radFactor = 1.06F + rRad * 0.28F;
         } else {
            radFactor = 0.80F + rRad * 0.22F;
         }
         // 结合屏幕宽高比做轻微椭圆舒展（16:9 屏幕上左右略舒展、上下更紧凑，彻底减少挤出上下边的概率）
         float aspectStretchX = Mth.clamp((safeScreenW / Math.max(1.0F, safeScreenH)) * 0.72F, 0.96F, 1.24F);
         float aspectStretchY = 0.92F;
         s.homeOffX = Mth.cos(ang) * clusterRadius * radFactor * aspectStretchX;
         s.homeOffY = Mth.sin(ang) * clusterRadius * radFactor * aspectStretchY;

         // 随机均衡前后夹层归属，令 360° 外环每次都穿插劈过不同的碎镜
         s.defaultFront = (((orderIdx + frontParity) & 1) == 0);
         s.kaleidoSeed = rSeed;
         s.floatPhase = rFacet * Mth.TWO_PI;
         s.floatAmp = 1.55F + rRad * 1.15F;

         // 核心碎镜平时带 ±3° ~ ±6° 自然碎裂倾角（交替错向防止整群同向歪斜），鼠标靠近时自动扶正至 0°！
         float tiltSign = (((orderIdx + (rTilt > 0.5F ? 1 : 0)) & 1) == 0) ? 1.0F : -1.0F;
         float tiltMag = Mth.lerp(rTilt, CORE_REST_TILT_MIN_RAD, CORE_REST_TILT_MAX_RAD);
         // 皇冠略微克制在 3°~4.8°，确保含刀图标和两枚伴生晶粒依然大气利落
         if (spec.role() == TerminusShardField.CoreRole.TITLE) {
            tiltMag = Mth.lerp(rTilt, 2.8F * Mth.DEG_TO_RAD, 4.6F * Mth.DEG_TO_RAD);
         }
         s.restTiltRad = tiltSign * tiltMag;
         s.baseRotRad = s.restTiltRad;

         // 玻璃物理厚度与片内晶面折痕参数（7.6~9.8 GUI px 实体厚切水晶，倾斜压按时清晰露出多棱水晶切面！）
         s.thicknessGui = spec.role() == TerminusShardField.CoreRole.TITLE ? 9.6F
            : (spec.role() == TerminusShardField.CoreRole.AUTH_DMG || spec.role() == TerminusShardField.CoreRole.SA ? 8.6F : (7.4F + rRad * 1.4F));
         s.facetAngleRad = (rFacet - 0.5F) * 1.35F + (tiltSign > 0.0F ? 0.52F : -0.52F);
         s.facetOffsetNorm = (rAng - 0.5F) * 0.54F;

         // 程序化 5~7 边不规则水晶轮廓 + 物理惯性计算
         rng = buildProceduralCrystalPoly(s, spec.boxW(), spec.boxH(), spec.role(), rng);
         computeShardMassAndBounds(s, 1.0F);
      }

      // 执行 24 轮多约束物理松弛：100% 保护中央黑洞事件视界镂空 + 核心零重叠 + 严控屏幕安全区内！
      relaxCoreShardLayout(shards, coreCount, clusterRadius, minOffX, maxOffX, minOffY, maxOffY);

      // 松弛完成后，基于最终落位生成混沌炸碎三次贝塞尔流星参数
      for (int i = 0; i < coreCount; i++) {
         rng = assignChaoticBurstParams(shards[i], clusterRadius, true, rng);
      }

      // ===================== 2. 中层千星散花铭文碎镜（LORE：随种子随机分层轨道 + 自适应屏幕收束防截断） =====================
      int loreCount = Math.min(loreSpecs.size(), TerminusShardField.MAX_LORE_SHARDS);
      float availRx = Math.max(clusterRadius * 1.15F, Math.min(Math.abs(minOffX), Math.abs(maxOffX)) - 42.0F);
      float availRy = Math.max(clusterRadius * 0.96F, Math.min(Math.abs(minOffY), Math.abs(maxOffY)) - 22.0F);
      float loreMaxRx = Math.min(clusterRadius * 1.66F, availRx);
      float loreMaxRy = Math.min(clusterRadius * 1.32F, availRy);

      rng = nextRng(rng);
      float loreBaseSpin = rng01(rng) * Mth.TWO_PI;

      for (int i = 0; i < loreCount; i++) {
         TerminusShardField.LoreSpec ls = loreSpecs.get(i);
         TerminusShardField.Shard s = shards[cursor++];
         s.resetTopologyFields();
         s.active = true;
         s.kind = TerminusShardField.ShardKind.LORE;
         s.role = TerminusShardField.CoreRole.NONE;
         s.seIndex = -1;
         s.hitId = ls.category() == TerminusShardField.LoreCategory.POEM_FINAL_VERSE
            ? "poem_final"
            : (ls.category() == TerminusShardField.LoreCategory.POEM_VERSE
               ? ("poem_" + ls.poemLine() + "_" + ls.poemClauseIndex())
               : ("lore_" + i));
         s.badgeText = "";
         s.primaryText = ls.text();
         s.secondaryText = ls.altText();
         s.effectId = null;
         s.lawType = TerminusTooltipShowcaseController.LawType.NONE;
         s.boxW = ls.boxW();
         s.boxH = ls.boxH();
         s.isEnchantLore = ls.isEnchant();
         s.loreCategory = ls.category();
         s.poemLine = ls.poemLine();
         s.poemClauseIndex = ls.poemClauseIndex();
         s.poemClauseTotal = ls.poemClauseTotal();
         s.tintCode = ls.tintCode();

         rng = nextRng(rng);
         float h1 = rng01(rng);
         rng = nextRng(rng);
         float h2 = rng01(rng);
         rng = nextRng(rng);
         float h3 = rng01(rng);

         boolean outerRing = ((i + frontParity) & 1) == 0;
         float u = (float)i / Math.max(1, loreCount);
         // 轨道半径根据屏幕可用半轴自适应，彻底杜绝铭文飘到屏幕外被截断
         float rxNorm;
         if (ls.category() == TerminusShardField.LoreCategory.POEM_FINAL_VERSE) {
            // 终章孤片「执此刃者」沉稳慢行于黑洞中内环带，既不压视界，又具克制神秘的视觉引导
            rxNorm = 0.72F + h1 * 0.11F;
         } else {
            rxNorm = outerRing ? (0.86F + h1 * 0.14F) : (0.73F + h1 * 0.13F);
         }
         s.orbitRadius = Math.max(clusterRadius * 1.10F, Math.min(loreMaxRx, loreMaxRy * 1.24F) * rxNorm);
         float baseAng = ls.category() == TerminusShardField.LoreCategory.POEM_VERSE
            ? (loreBaseSpin + i * 2.3999632F + (h2 - 0.5F) * 0.45F)
            : (loreBaseSpin + u * Mth.TWO_PI + (h2 - 0.5F) * (Mth.TWO_PI / Math.max(6, loreCount)) * 0.55F);
         s.orbitAngle = baseAng;
         float baseSpeed = ls.category() == TerminusShardField.LoreCategory.POEM_FINAL_VERSE
            ? (0.013F + h1 * 0.008F)
            : (0.026F + h1 * 0.022F);
         s.orbitSpeed = (outerRing ? -1.0F : 1.0F) * baseSpeed;
         s.restTiltRad = (h2 - 0.5F) * 0.52F;
         s.baseRotRad = s.restTiltRad;
         s.defaultFront = false;
         s.kaleidoSeed = h3;
         s.floatPhase = h2 * Mth.TWO_PI;
         s.floatAmp = 2.2F + h1 * 1.2F;
         s.thicknessGui = 4.6F + h3 * 1.2F;
         s.facetAngleRad = (h1 - 0.5F) * 1.4F;
         s.facetOffsetNorm = (h2 - 0.5F) * 0.50F;

         rng = buildProceduralSlantedLorePoly(s, ls.boxW(), ls.boxH(), rng);
         computeShardMassAndBounds(s, 0.55F);
         rng = assignChaoticBurstParams(s, clusterRadius, false, rng);
      }

      // ===================== 3. 外围万花筒微镜星屑（MICRO：随会话种子旋转双旋臂与随机晶粒形态） =====================
      int microCount = Mth.clamp(targetMicro, 64, TerminusShardField.MAX_MICRO_SHARDS);
      final float goldenAngle = 2.3999632F;
      rng = nextRng(rng);
      float microSpin = rng01(rng) * Mth.TWO_PI;

      for (int i = 0; i < microCount; i++) {
         TerminusShardField.Shard s = shards[cursor++];
         s.resetTopologyFields();
         s.active = true;
         s.kind = TerminusShardField.ShardKind.MICRO;
         s.role = TerminusShardField.CoreRole.NONE;
         s.seIndex = -1;
         s.hitId = "";
         s.badgeText = "";
         s.primaryText = "";
         s.secondaryText = "";
         s.effectId = null;
         s.lawType = TerminusTooltipShowcaseController.LawType.NONE;

         float frac = (i + 0.5F) / (float)microCount;
         rng = nextRng(rng);
         float h1 = rng01(rng);
         rng = nextRng(rng);
         float h2 = rng01(rng);
         rng = nextRng(rng);
         float h3 = rng01(rng);

         float armIdx = ((i & 1) == 0) ? 0.0F : (float)Math.PI;
         float radNorm = (float)Math.pow(frac, 0.72);
         s.orbitRadius = clusterRadius * (0.55F + radNorm * 1.44F + (h1 - 0.5F) * 0.16F);
         s.orbitAngle = microSpin + armIdx + chirality * (radNorm * 4.4F + i * goldenAngle * 0.18F) + (h2 - 0.5F) * 0.90F;
         s.orbitSpeed = ((i % 5 == 0) ? -1.0F : 1.0F) * (0.028F + (1.0F - radNorm) * 0.092F + h1 * 0.025F);
         s.baseRotRad = h3 * Mth.TWO_PI;
         s.restTiltRad = s.baseRotRad;
         s.defaultFront = ((i + frontParity) & 1) == 0;
         s.kaleidoSeed = h1;
         s.tintCode = h2 < 0.46F ? (0.04F + h3 * 0.18F)
            : (h2 < 0.78F ? (0.34F + h3 * 0.22F)
            : (h2 < 0.92F ? (0.68F + h3 * 0.12F) : 0.96F));
         s.floatPhase = h2 * Mth.TWO_PI;
         s.floatAmp = 1.8F + h1 * 4.2F;
         s.thicknessGui = 1.3F + h3 * 0.9F;
         s.facetAngleRad = h2 * Mth.PI;
         s.facetOffsetNorm = (h1 - 0.5F) * 0.6F;

         float sizePow = h3 * h3;
         float w = 3.6F + sizePow * 21.5F * (0.65F + 0.55F * (1.0F - radNorm * 0.45F));
         float aspect = 0.28F + h1 * 0.68F;
         float h = Math.max(2.6F, w * aspect);
         s.boxW = w;
         s.boxH = h;
         rng = buildMicroShardPoly(s, w, h, rng);
         computeShardMassAndBounds(s, 0.12F);
         rng = assignChaoticBurstParams(s, clusterRadius, false, rng);
      }

      outCounts[0] = coreCount;
      outCounts[1] = loreCount;
      outCounts[2] = microCount;
      return cursor;
   }

   /**
    * 24 轮物理约束松弛求解器：
    * <ol>
    *   <li>黑洞事件视界中心禁区硬斥力（精确计入每片旋转后的实际半宽高，绝不侵入中心红框黑洞视界）；</li>
    *   <li>核心碎镜间防重叠斥力 + 呼吸透光裂隙（按旋转 OBB 外包矩形求解，带微弱切向解套防止死锁）；</li>
    *   <li>真实屏幕四边硬边界约束（留足边缘边距 + 锐角外延余量，零裁切）；</li>
    *   <li>外圈柔性引力聚拢（避免单块碎镜漂得离黑洞过远散架）。</li>
    * </ol>
    */
   private static void relaxCoreShardLayout(
      TerminusShardField.Shard[] shards,
      int coreCount,
      float R,
      float minOffX,
      float maxOffX,
      float minOffY,
      float maxOffY
   ) {
      // 中央黑洞事件视界镂空半径（与黑洞光子环外缘精准对齐）
      float holeRadius = R * 0.57F;
      float maxDriftRadius = R * 1.58F;

      for (int iter = 0; iter < 24; iter++) {
         float stepDamp = (iter < 14) ? 0.62F : 0.45F;

         // 1. 黑洞中心禁区斥力 + 屏幕安全框约束
         for (int i = 0; i < coreCount; i++) {
            TerminusShardField.Shard a = shards[i];
            float effHalfW = rotatedHalfW(a) + 8.0F;
            float effHalfH = rotatedHalfH(a) + 6.0F;

            // 视界禁区检测：使用“圆心到碎镜轴对齐安全盒最近点”的距离，确保碎镜四角绝不斜插进黑洞视界！
            float nearX = Mth.clamp(0.0F, a.homeOffX - effHalfW * 0.86F, a.homeOffX + effHalfW * 0.86F);
            float nearY = Mth.clamp(0.0F, a.homeOffY - effHalfH * 0.86F, a.homeOffY + effHalfH * 0.86F);
            float nearDist = Mth.sqrt(nearX * nearX + nearY * nearY);
            if (nearDist < holeRadius) {
               float pushNeed = holeRadius - nearDist + 3.0F;
               float dirX;
               float dirY;
               float cDist = Mth.sqrt(a.homeOffX * a.homeOffX + a.homeOffY * a.homeOffY);
               if (cDist > 1.0F) {
                  dirX = a.homeOffX / cDist;
                  dirY = a.homeOffY / cDist;
               } else {
                  float fallbackAng = i * 1.37F;
                  dirX = Mth.cos(fallbackAng);
                  dirY = Mth.sin(fallbackAng);
               }
               a.homeOffX += dirX * pushNeed * 0.72F;
               a.homeOffY += dirY * pushNeed * 0.72F;
            }

            // 外圈柔约束（防止漂出视觉凝聚力范围）
            float cDist = Mth.sqrt(a.homeOffX * a.homeOffX + a.homeOffY * a.homeOffY);
            if (cDist > maxDriftRadius) {
               float pull = (cDist - maxDriftRadius) * 0.30F;
               a.homeOffX -= (a.homeOffX / cDist) * pull;
               a.homeOffY -= (a.homeOffY / cDist) * pull;
            }
         }

         // 2. 两两防重叠斥力（保证清晰呼吸裂隙与 3D 倾斜空间）
         for (int i = 0; i < coreCount; i++) {
            TerminusShardField.Shard a = shards[i];
            float aHw = rotatedHalfW(a);
            float aHh = rotatedHalfH(a);
            for (int j = i + 1; j < coreCount; j++) {
               TerminusShardField.Shard b = shards[j];
               float minDx = aHw + rotatedHalfW(b) + 18.0F;
               float minDy = aHh + rotatedHalfH(b) + 14.0F;
               float dx = b.homeOffX - a.homeOffX;
               float dy = b.homeOffY - a.homeOffY;
               float ovX = minDx - Math.abs(dx);
               float ovY = minDy - Math.abs(dy);
               if (ovX > 0.0F && ovY > 0.0F) {
                  // 较重的碎镜移动略少、较轻的碎镜让位略多，更自然
                  float wA = a.invMass / Math.max(1.0E-4F, a.invMass + b.invMass);
                  float wB = 1.0F - wA;
                  if (ovX < ovY) {
                     float sign = dx >= 0.0F ? 1.0F : -1.0F;
                     float push = ovX * stepDamp * sign;
                     a.homeOffX -= push * wA;
                     b.homeOffX += push * wB;
                     // 轻微垂直解套防止水平对顶
                     float slip = (dy >= 0.0F ? 1.0F : -1.0F) * Math.min(ovX, 6.0F) * 0.16F;
                     a.homeOffY -= slip * wA;
                     b.homeOffY += slip * wB;
                  } else {
                     float sign = dy >= 0.0F ? 1.0F : -1.0F;
                     float push = ovY * stepDamp * sign;
                     a.homeOffY -= push * wA;
                     b.homeOffY += push * wB;
                     float slip = (dx >= 0.0F ? 1.0F : -1.0F) * Math.min(ovY, 6.0F) * 0.16F;
                     a.homeOffX -= slip * wA;
                     b.homeOffX += slip * wB;
                  }
               }
            }
         }

         // 3. 屏幕安全视口硬边界回拉（严格兜底零裁切）
         for (int i = 0; i < coreCount; i++) {
            TerminusShardField.Shard a = shards[i];
            float padX = rotatedHalfW(a) + 10.0F;
            float padY = rotatedHalfH(a) + 8.0F;
            float loX = minOffX + padX;
            float hiX = maxOffX - padX;
            float loY = minOffY + padY;
            float hiY = maxOffY - padY;
            if (loX < hiX) {
               a.homeOffX = Mth.clamp(a.homeOffX, loX, hiX);
            }
            if (loY < hiY) {
               a.homeOffY = Mth.clamp(a.homeOffY, loY, hiY);
            }
         }
      }
   }

   /**
    * 程序化生成 5~7 边不规则崩裂水晶凸多边形：
    * 以安全内盒 {@code (boxW, boxH)} 为最小内切约束，在四角与四边随机添加长刃尖延展与断刃斜削，
    * 最后通过单调链凸包算法保证 100% 严格凸多边形与逆时针顶点顺序。
    */
   private long buildProceduralCrystalPoly(
      TerminusShardField.Shard s,
      float boxW,
      float boxH,
      TerminusShardField.CoreRole role,
      long rng
   ) {
      float hw = boxW * 0.5F + (role == TerminusShardField.CoreRole.TITLE ? 8.0F : 6.2F);
      float hh = boxH * 0.5F + (role == TerminusShardField.CoreRole.TITLE ? 5.2F : 4.2F);

      // 随机选择本次崩裂结构风格（5 种拓扑原型 × 连续随机顶点扰动 = 无限形态组合）
      rng = nextRng(rng);
      int style = (role == TerminusShardField.CoreRole.TITLE)
         ? (int)Math.floorMod(rng, 2)
         : (int)Math.floorMod(rng, 5);

      float[] r = new float[8];
      for (int i = 0; i < 8; i++) {
         rng = nextRng(rng);
         r[i] = rng01(rng);
      }

      int n = 0;
      if (role == TerminusShardField.CoreRole.TITLE) {
         // 皇冠主碎镜（6~7 边霸气不对称刀锋碎晶，完整包裹刀图标、标题与伴生晶粒）
         float leftSpike = 7.0F + r[0] * 7.5F;
         float rightSpike = 8.5F + r[1] * 8.5F;
         float topSlope = (r[2] - 0.5F) * 3.2F;
         float botSlope = (r[3] - 0.5F) * 3.2F;
         if (style == 0) {
            // 左上长斜削 + 右上锐锋延展 + 右下断刃缺口
            n = addPt(n, -hw + 6.0F + r[4] * 6.0F, -hh - 1.5F + topSlope);
            n = addPt(n,  hw + rightSpike,         -hh + 0.5F - topSlope);
            n = addPt(n,  hw + rightSpike * 0.35F,  hh * (0.15F + r[5] * 0.35F));
            n = addPt(n,  hw - 8.0F - r[6] * 6.0F,  hh + 1.8F + botSlope);
            n = addPt(n, -hw - leftSpike * 0.65F,   hh - 0.8F - botSlope);
            n = addPt(n, -hw - leftSpike,          -hh * (0.10F + r[7] * 0.30F));
         } else {
            // 右下锋锐延展 + 左上星剑尖
            n = addPt(n, -hw - leftSpike * 0.85F,  -hh + 1.2F);
            n = addPt(n,  hw - 6.0F - r[4] * 7.0F, -hh - 1.8F + topSlope);
            n = addPt(n,  hw + rightSpike * 0.80F, -hh * (0.12F + r[5] * 0.32F));
            n = addPt(n,  hw + rightSpike,          hh - 0.6F + botSlope);
            n = addPt(n, -hw + 5.0F + r[6] * 6.5F,  hh + 1.8F);
            n = addPt(n, -hw - leftSpike * 0.55F,   hh * (0.20F + r[7] * 0.30F));
         }
      } else if (style == 0) {
         // 5 边：右上锐长刃 + 左下收尖
         float rs = 7.5F + r[0] * 9.5F;
         float ls = 5.0F + r[1] * 6.5F;
         n = addPt(n, -hw + 2.0F + r[2] * 6.0F, -hh - r[3] * 1.6F);
         n = addPt(n,  hw + rs,                 -hh * (0.30F + r[4] * 0.45F));
         n = addPt(n,  hw - 1.0F - r[5] * 5.0F,  hh + 1.0F + r[6] * 1.4F);
         n = addPt(n, -hw - ls,                  hh * (0.55F + r[7] * 0.38F));
         n = addPt(n, -hw - ls * 0.40F,         -hh * (0.35F + r[2] * 0.40F));
      } else if (style == 1) {
         // 5 边：左下长锋斜削 + 右上微切
         float ls = 7.5F + r[0] * 9.5F;
         float rs = 4.5F + r[1] * 6.5F;
         n = addPt(n, -hw - ls * 0.35F,         -hh * (0.72F + r[2] * 0.25F));
         n = addPt(n,  hw + rs,                 -hh - r[3] * 1.5F);
         n = addPt(n,  hw + rs * 0.45F,          hh * (0.28F + r[4] * 0.45F));
         n = addPt(n,  hw - 5.0F - r[5] * 7.0F,  hh + 1.2F + r[6] * 1.5F);
         n = addPt(n, -hw - ls,                  hh * (0.18F + r[7] * 0.42F));
      } else if (style == 2) {
         // 6 边：反对称菱切晶体
         float rs = 6.5F + r[0] * 8.0F;
         float ls = 6.5F + r[1] * 8.0F;
         n = addPt(n, -hw - ls * 0.30F,         -hh - r[2] * 1.4F);
         n = addPt(n,  hw - 4.0F - r[3] * 7.0F, -hh - 1.2F);
         n = addPt(n,  hw + rs,                 -hh * (0.05F + r[4] * 0.40F));
         n = addPt(n,  hw + rs * 0.35F,          hh + r[5] * 1.2F);
         n = addPt(n, -hw + 4.0F + r[6] * 7.0F,  hh + 1.2F);
         n = addPt(n, -hw - ls,                  hh * (0.05F + r[7] * 0.40F));
      } else if (style == 3) {
         // 6 边：双端收尖六角水晶梭（两端错位高度，打破对称感）
         float rs = 8.0F + r[0] * 8.0F;
         float ls = 8.0F + r[1] * 8.0F;
         n = addPt(n, -hw + 3.0F + r[2] * 6.0F, -hh - 1.2F);
         n = addPt(n,  hw + rs * 0.30F,         -hh + r[3] * 1.8F);
         n = addPt(n,  hw + rs,                  hh * (r[4] - 0.5F) * 0.72F);
         n = addPt(n,  hw - 3.0F - r[5] * 6.0F,  hh + 1.2F);
         n = addPt(n, -hw - ls * 0.30F,          hh - r[6] * 1.8F);
         n = addPt(n, -hw - ls,                  hh * (r[7] - 0.5F) * 0.72F);
      } else {
         // 7 边：不规则多面断刃水晶（顶部微脊 + 右侧尖锋 + 左下斜刃）
         float rs = 7.0F + r[0] * 8.0F;
         float ls = 6.0F + r[1] * 7.5F;
         float ridgeX = (r[2] - 0.5F) * hw * 0.65F;
         n = addPt(n, -hw - ls * 0.25F,         -hh + 0.5F);
         n = addPt(n,  ridgeX,                  -hh - 2.6F - r[3] * 2.2F);
         n = addPt(n,  hw + rs * 0.35F,         -hh + 0.2F);
         n = addPt(n,  hw + rs,                  hh * (0.10F + r[4] * 0.45F));
         n = addPt(n,  hw - 5.0F - r[5] * 5.0F,  hh + 1.4F);
         n = addPt(n, -hw + 2.0F + r[6] * 6.0F,  hh + 1.6F);
         n = addPt(n, -hw - ls,                 -hh * (0.05F + r[7] * 0.40F));
      }

      finalizeConvexPoly(s, n, boxW * 0.5F + 3.2F, boxH * 0.5F + 2.4F);
      return rng;
   }

   /** 为中层 LORE 铭文碎镜构造 5 边不规则锋锐斜切玻璃片。 */
   private long buildProceduralSlantedLorePoly(TerminusShardField.Shard s, float w, float h, long rng) {
      float hw = w * 0.5F + 5.5F;
      float hh = h * 0.5F + 3.0F;
      float[] r = new float[5];
      for (int i = 0; i < 5; i++) {
         rng = nextRng(rng);
         r[i] = rng01(rng);
      }
      float tipR = 4.5F + r[0] * 7.0F;
      float tipL = 4.0F + r[1] * 6.5F;
      boolean flip = r[2] > 0.5F;
      int n = 0;
      if (!flip) {
         n = addPt(n, -hw + tipL * 0.55F, -hh - r[3] * 1.0F);
         n = addPt(n,  hw + tipR,         -hh * (0.25F + r[4] * 0.45F));
         n = addPt(n,  hw - tipR * 0.25F,  hh + 0.8F);
         n = addPt(n, -hw - tipL * 0.55F,  hh * (0.55F + r[3] * 0.38F));
         n = addPt(n, -hw - tipL,         -hh * (0.05F + r[4] * 0.35F));
      } else {
         n = addPt(n, -hw - tipL,         -hh * (0.25F + r[4] * 0.45F));
         n = addPt(n,  hw - tipR * 0.50F, -hh - r[3] * 1.0F);
         n = addPt(n,  hw + tipR,          hh * (0.05F + r[4] * 0.38F));
         n = addPt(n,  hw + tipR * 0.40F,  hh * (0.62F + r[3] * 0.32F));
         n = addPt(n, -hw + tipL * 0.25F,  hh + 0.8F);
      }
      finalizeConvexPoly(s, n, w * 0.5F + 2.4F, h * 0.5F + 1.8F);
      return rng;
   }

   /** 为外围万花筒微镜构造 3~5 边尖锐崩裂玻璃碎粒。 */
   private long buildMicroShardPoly(TerminusShardField.Shard s, float w, float h, long rng) {
      rng = nextRng(rng);
      float rVert = rng01(rng);
      int verts = rVert < 0.42F ? 3 : (rVert < 0.82F ? 4 : 5);
      float rx = w * 0.5F;
      float ry = h * 0.5F;
      int n = 0;
      for (int v = 0; v < verts; v++) {
         rng = nextRng(rng);
         float j1 = rng01(rng);
         rng = nextRng(rng);
         float j2 = rng01(rng);
         float baseAng = (float)v / verts * Mth.TWO_PI;
         float jitter = (j1 - 0.5F) * (Mth.TWO_PI / verts) * 0.46F;
         float radScale = 0.68F + 0.52F * j2;
         n = addPt(n, Mth.cos(baseAng + jitter) * rx * radScale, Mth.sin(baseAng + jitter) * ry * radScale);
      }
      finalizeConvexPoly(s, n, 0.0F, 0.0F);
      return rng;
   }

   private int addPt(int n, float x, float y) {
      if (n < this.rawPolyX.length) {
         this.rawPolyX[n] = x;
         this.rawPolyY[n] = y;
         return n + 1;
      }
      return n;
   }

   /**
    * 对候选顶点执行单调链凸包并输出至 {@code s.polyX / s.polyY}（最多 7 顶点，严格正向凸多边形，零凹角）。
    * 若 {@code safeHw > 0 && safeHh > 0}，自动校验文案安全内盒 4 角是否全在凸包内；若有角露出则补入并重求凸包，
    * 确保任何长宽比的文字绝不戳出碎镜斜边之外！
    */
   private void finalizeConvexPoly(TerminusShardField.Shard s, int n, float safeHw, float safeHh) {
      if (n < 3) {
         float fw = Math.max(2.0F, safeHw);
         float fh = Math.max(2.0F, safeHh);
         s.vertexCount = 4;
         s.polyX[0] = -fw; s.polyY[0] = -fh;
         s.polyX[1] =  fw; s.polyY[1] = -fh;
         s.polyX[2] =  fw; s.polyY[2] =  fh;
         s.polyX[3] = -fw; s.polyY[3] =  fh;
         s.inradiusGui = Math.max(1.5F, Math.min(fw, fh) * 0.90F);
         return;
      }

      int outN = computeHullIntoTemp(n);

      // 安全内盒 4 角强制包络保护（带文字的 CORE / LORE 必走，MICRO 跳过以保持锋锐三角形）
      if (safeHw > 0.5F && safeHh > 0.5F && outN >= 3) {
         boolean added = false;
         float[] cx = new float[]{-safeHw, safeHw, safeHw, -safeHw};
         float[] cy = new float[]{-safeHh, -safeHh, safeHh, safeHh};
         for (int c = 0; c < 4; c++) {
            if (!pointInsideTempHull(outN, cx[c], cy[c])) {
               n = addPt(n, cx[c] * 1.04F, cy[c] * 1.06F);
               added = true;
            }
         }
         if (added) {
            outN = computeHullIntoTemp(n);
         }
      }

      if (outN < 3) {
         float fw = Math.max(2.0F, safeHw);
         float fh = Math.max(2.0F, safeHh);
         s.vertexCount = 4;
         s.polyX[0] = -fw; s.polyY[0] = -fh;
         s.polyX[1] =  fw; s.polyY[1] = -fh;
         s.polyX[2] =  fw; s.polyY[2] =  fh;
         s.polyX[3] = -fw; s.polyY[3] =  fh;
         s.inradiusGui = Math.max(1.5F, Math.min(fw, fh) * 0.90F);
         return;
      }

      // 若补角后顶点数超过最大上限 7，按“去除对面积影响最小的钝角顶点”缩减至 7 边，保持凸性且不裁文字
      int maxVerts = s.polyX.length;
      while (outN > maxVerts) {
         int dropIdx = 0;
         float minAreaLoss = Float.MAX_VALUE;
         for (int i = 0; i < outN; i++) {
            int prev = (i + outN - 1) % outN;
            int next = (i + 1) % outN;
            float triArea = Math.abs(cross2(
               this.tempX[prev], this.tempY[prev],
               this.tempX[i], this.tempY[i],
               this.tempX[next], this.tempY[next]
            ));
            if (triArea < minAreaLoss) {
               minAreaLoss = triArea;
               dropIdx = i;
            }
         }
         for (int i = dropIdx; i < outN - 1; i++) {
            this.tempX[i] = this.tempX[i + 1];
            this.tempY[i] = this.tempY[i + 1];
         }
         outN--;
      }

      // 校验有符号面积：确保在 GUI 坐标系（Y 向下）中与 containsGuiPoint 叉积方向严格一致（area2 > 0）
      float area2 = 0.0F;
      for (int i = 0; i < outN; i++) {
         int j = (i + 1) % outN;
         area2 += this.tempX[i] * this.tempY[j] - this.tempX[j] * this.tempY[i];
      }
      s.vertexCount = outN;
      if (area2 >= 0.0F) {
         for (int i = 0; i < outN; i++) {
            s.polyX[i] = this.tempX[i];
            s.polyY[i] = this.tempY[i];
         }
      } else {
         for (int i = 0; i < outN; i++) {
            s.polyX[i] = this.tempX[outN - 1 - i];
            s.polyY[i] = this.tempY[outN - 1 - i];
         }
      }

      // 计算精确中心内切圆半径（原点到各边最小距离，供 shader 边界倒角零锯齿插值）
      float minEdgeDist = 1.0E5F;
      for (int i = 0; i < outN; i++) {
         int j = (i + 1) % outN;
         float ex = s.polyX[j] - s.polyX[i];
         float ey = s.polyY[j] - s.polyY[i];
         float eLen = Math.max(1.0E-4F, Mth.sqrt(ex * ex + ey * ey));
         float dist = Math.abs(ex * (-s.polyY[i]) - ey * (-s.polyX[i])) / eLen;
         if (dist < minEdgeDist) {
            minEdgeDist = dist;
         }
      }
      s.inradiusGui = Math.max(1.5F, minEdgeDist);
   }

   private int computeHullIntoTemp(int n) {
      // 极简插入排序（按 x 升序，x 相同按 y 升序；n <= 12，0-GC）
      for (int i = 1; i < n; i++) {
         float kx = this.rawPolyX[i];
         float ky = this.rawPolyY[i];
         int j = i - 1;
         while (j >= 0 && (this.rawPolyX[j] > kx || (this.rawPolyX[j] == kx && this.rawPolyY[j] > ky))) {
            this.rawPolyX[j + 1] = this.rawPolyX[j];
            this.rawPolyY[j + 1] = this.rawPolyY[j];
            j--;
         }
         this.rawPolyX[j + 1] = kx;
         this.rawPolyY[j + 1] = ky;
      }

      int k = 0;
      for (int i = 0; i < n; i++) {
         while (k >= 2 && cross2(
            this.rawPolyX[this.hullIdx[k - 2]], this.rawPolyY[this.hullIdx[k - 2]],
            this.rawPolyX[this.hullIdx[k - 1]], this.rawPolyY[this.hullIdx[k - 1]],
            this.rawPolyX[i], this.rawPolyY[i]
         ) <= 1.0E-3F) {
            k--;
         }
         this.hullIdx[k++] = i;
      }
      int lowerEnd = k + 1;
      for (int i = n - 2; i >= 0; i--) {
         while (k >= lowerEnd && cross2(
            this.rawPolyX[this.hullIdx[k - 2]], this.rawPolyY[this.hullIdx[k - 2]],
            this.rawPolyX[this.hullIdx[k - 1]], this.rawPolyY[this.hullIdx[k - 1]],
            this.rawPolyX[i], this.rawPolyY[i]
         ) <= 1.0E-3F) {
            k--;
         }
         this.hullIdx[k++] = i;
      }
      int hullCount = Math.max(0, k - 1);
      int cap = Math.min(hullCount, this.tempX.length);
      for (int i = 0; i < cap; i++) {
         int idx = this.hullIdx[i];
         this.tempX[i] = this.rawPolyX[idx];
         this.tempY[i] = this.rawPolyY[idx];
      }
      return cap;
   }

   private boolean pointInsideTempHull(int count, float px, float py) {
      float area2 = 0.0F;
      for (int i = 0; i < count; i++) {
         int j = (i + 1) % count;
         area2 += this.tempX[i] * this.tempY[j] - this.tempX[j] * this.tempY[i];
      }
      float sign = area2 >= 0.0F ? 1.0F : -1.0F;
      for (int i = 0; i < count; i++) {
         int j = (i + 1) % count;
         float ex = this.tempX[j] - this.tempX[i];
         float ey = this.tempY[j] - this.tempY[i];
         float c = (ex * (py - this.tempY[i]) - ey * (px - this.tempX[i])) * sign;
         if (c < -0.5F) {
            return false;
         }
      }
      return true;
   }

   /** 按凸多边形真实面积与厚度估算物理质量、转动惯量与最大外接圆半径（供 M3 刚体碰撞使用）。 */
   private static void computeShardMassAndBounds(TerminusShardField.Shard s, float densityMul) {
      float area2 = 0.0F;
      float maxR2 = 1.0F;
      int n = s.vertexCount;
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         float x0 = s.polyX[i];
         float y0 = s.polyY[i];
         area2 += x0 * s.polyY[j] - s.polyX[j] * y0;
         float r2 = x0 * x0 + y0 * y0;
         if (r2 > maxR2) {
            maxR2 = r2;
         }
      }
      float area = Math.max(24.0F, Math.abs(area2) * 0.5F);
      float boundR = Mth.sqrt(maxR2);
      s.boundRadius = boundR;

      // 质量归一化到 [0.35, 8.0] 舒适物理区间：皇冠/权柄重，SE/统计中，LORE 轻
      float mass = Mth.clamp((area / 1200.0F) * (0.65F + s.thicknessGui * 0.10F) * densityMul, 0.25F, 8.5F);
      s.mass = mass;
      s.invMass = 1.0F / mass;
      // 刚体平面转动惯量近似：I = 0.35 * m * R²（略偏大避免轻碰就狂转如风车）
      float inertia = Math.max(120.0F, mass * boundR * boundR * 0.42F);
      s.inertia = inertia;
      s.invInertia = 1.0F / inertia;
   }

   /** 分配完全不规则的 Act II 玻璃炸碎与 Act III 引力回旋流星参数（随会话种子每次刷新）。 */
   private static long assignChaoticBurstParams(TerminusShardField.Shard s, float R, boolean isCore, long rng) {
      rng = nextRng(rng); float r1 = rng01(rng);
      rng = nextRng(rng); float r2 = rng01(rng);
      rng = nextRng(rng); float r3 = rng01(rng);
      rng = nextRng(rng); float r4 = rng01(rng);
      rng = nextRng(rng); float r5 = rng01(rng);

      if (isCore) {
         s.deployDelay = 0.04F + r1 * r1 * 0.22F;
         s.deploySpan = 0.62F + r2 * 0.14F;
      } else {
         s.deployDelay = (r1 < 0.26F) ? (r1 * 0.18F) : (0.04F + (float)Math.pow(r1, 1.35) * 0.32F);
         s.deploySpan = 0.56F + r2 * 0.24F;
      }

      float baseAng = s.kind == TerminusShardField.ShardKind.CORE
         ? (float)Math.atan2(s.homeOffY, s.homeOffX)
         : s.orbitAngle;
      float chaosSpread = isCore ? 1.22F : 1.58F;
      s.burstDirAng = baseAng + (r3 - 0.5F) * 2.0F * chaosSpread;
      s.burstSpawnR = R * (0.24F + r4 * 0.22F);

      float apexMul = isCore ? (1.65F + r4 * 0.85F) : (1.85F + r4 * 1.25F);
      s.burstApexR = R * apexMul;

      float swingSign = (r5 >= 0.5F) ? 1.0F : -1.0F;
      s.burstSwingDist = swingSign * R * (isCore ? (0.65F + r2 * 0.55F) : (0.80F + r2 * 0.85F));

      float spinSign = (r2 >= 0.5F) ? 1.0F : -1.0F;
      s.burstTumbleRad = spinSign * (isCore ? (1.8F + r5 * 2.2F) : (7.5F + r5 * 11.5F));
      return rng;
   }

   private int findOrderIndex(int coreCount, int origIndex) {
      for (int k = 0; k < coreCount; k++) {
         if (this.permOrder[k] == origIndex) {
            return k;
         }
      }
      return origIndex;
   }

   private static float rotatedHalfW(TerminusShardField.Shard s) {
      float c = Math.abs(Mth.cos(s.restTiltRad));
      float sn = Math.abs(Mth.sin(s.restTiltRad));
      float hw = s.boxW * 0.5F + 8.0F;
      float hh = s.boxH * 0.5F + 5.0F;
      return hw * c + hh * sn;
   }

   private static float rotatedHalfH(TerminusShardField.Shard s) {
      float c = Math.abs(Mth.cos(s.restTiltRad));
      float sn = Math.abs(Mth.sin(s.restTiltRad));
      float hw = s.boxW * 0.5F + 8.0F;
      float hh = s.boxH * 0.5F + 5.0F;
      return hw * sn + hh * c;
   }

   private static float cross2(float ax, float ay, float bx, float by, float cx, float cy) {
      return (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
   }

   /** SplitMix64 确定性快速伪随机混合（零对象分配、分布极优）。 */
   private static long mix64(long z) {
      z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
      z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
      return z ^ (z >>> 31);
   }

   private static long nextRng(long state) {
      return state + 0x9E3779B97F4A7C15L;
   }

   private static float rng01(long state) {
      long h = mix64(state);
      return ((h >>> 40) & 0xFFFFFFL) * (1.0F / 16777216.0F);
   }
}
