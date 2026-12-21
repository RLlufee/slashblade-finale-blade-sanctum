package qwq.qingyi.annihilationblade.infinity_stellaris.pattern;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * SA「真空衰变·坍缩（Vacuum Decay Collapse）」双端共享七星星座与 600t（30.00s）时间轴契约（零客户端依赖）。
 * <p>
 * 服务端波次判定与客户端双栖过场/实景渲染共用同一 {@code seed} 与权威拍点常量，
 * 保持 {@code FxEventPacket} 与协议 v18 100% 零破坏。
 */
public final class SevenStarPattern {
    public static final int STAR_COUNT = 7;
    public static final int VOLLEY_WAVES = 14;

    /** 夺夜星穹刻蚀与 Shot 0 本尊特写窗口 [0, 20]。 */
    public static final int TICK_A1_END = 20;
    /** 6 波长薄膜真空泡与球壳 Beer-Powder 体积云洞开天窗口 [14, 44]。 */
    public static final int TICK_A2_START = 14;
    public static final int TICK_A2_END = 44;
    /** 第 28 tick：天穹巨型黑洞苏醒诞生与首次潮汐引力抬升。 */
    public static final int TICK_GRAVITY_LIFT = 28;
    /** 第 44 tick：Shot 1b 垂直冲破云洞无缝切入外太空 4 幕光追奇观起点。 */
    public static final int TICK_SPACE_ENTRY = 44;
    /** 过场蓄能期（44~460t）服务端三次温和引力脉冲与星座蓄能共鸣拍点。 */
    public static final int TICK_PRELUDE_PULSE_1 = 136;
    public static final int TICK_PRELUDE_PULSE_2 = 252;
    public static final int TICK_PRELUDE_PULSE_3 = 368;
    /** 第 446 tick（过场落回前 14t）：提前激活 6 面 WorldCapture 立方图集预热。 */
    public static final int TICK_CAPTURE_PREWARM = 446;
    /** 第 460 tick（23.00s）：双栖终极电影过场落回玩家自由视角，同毫秒引爆第 0 波巨型星矢。 */
    public static final int TICK_CINEMATIC_END = 460;

    /** 齐射起点（460t 起每 4 tick 一波，共 14 波：460, 464, ..., 512）。 */
    public static final int TICK_VOLLEY_START = 460;
    public static final int TICK_VOLLEY_STEP = 4;
    /** 齐射结束上界（开区间）：516t。 */
    public static final int TICK_VOLLEY_END_EXCLUSIVE = TICK_VOLLEY_START + VOLLEY_WAVES * TICK_VOLLEY_STEP;
    /** 第 512 tick：天穹黑洞脱轨加速坠向地面中心。 */
    public static final int TICK_PLUNGE_START = 512;
    /** 第 516 tick：视界临界捏压，剥离增益并将敌群强力扯向黑洞坠落点中心悬停。 */
    public static final int TICK_CRITICAL_PINCH = 516;
    /** 第 532 tick：黑洞轰然坠地，触发地表马赫气浪与二次强向心压榨。 */
    public static final int TICK_PLUNGE_IMPACT = 532;
    /** 第 540 tick：黑洞由过载 1.72× 极速内爆坍缩为针尖奇点（启动真空倒吸音）。 */
    public static final int TICK_IMPLOSION_START = 540;
    /** 第 545 tick：5 tick 绝对死寂呼吸拍起点。 */
    public static final int TICK_SILENCE_START = 545;
    /** 第 546 tick：服务端广播最多 24 名待清算活体目标 IDs 供客户端静默 3D 活体预抓拍。 */
    public static final int TICK_SHATTER_PRECAPTURE = TICK_SILENCE_START + 1;
    /** 第 550 tick：超新星真空坍缩大爆炸与全场热寂同步清算。 */
    public static final int TICK_FINAL_RECKONING = 550;
    /** 回退模式现实重绘波窗口 [576, 600]。 */
    public static final int TICK_REDRAW_START = 576;
    /** 第 584 tick：无缝交接天穹/云洞/焦痕/陨坑至独立 30s 余韵 VacuumAftermathFx。 */
    public static final int TICK_AFTERMATH_HANDOFF = 584;
    /** 双端 SA 权威总时长：600 tick = 30.00 秒。 */
    public static final int DEFAULT_DURATION = 600;
    /** 终幕统一 3D 活体晶化瓦解单次同步目标上限。 */
    public static final int MAX_SHATTER_VICTIMS = 24;

    private SevenStarPattern() {
    }

    public static int volleyWaveIndex(int age) {
        if (age < TICK_VOLLEY_START || age >= TICK_VOLLEY_END_EXCLUSIVE) {
            return -1;
        }
        int offset = age - TICK_VOLLEY_START;
        return offset % TICK_VOLLEY_STEP == 0 ? offset / TICK_VOLLEY_STEP : -1;
    }

    public static Vec3 starAnchorOffset(long seed, int starIndex, double radius) {
        int idx = Math.floorMod(starIndex, STAR_COUNT);
        double baseAngle = hash01(seed, 101) * Math.PI * 2.0;
        double angleStep = Math.PI * 2.0 / STAR_COUNT;
        double jitterAngle = (hash01(seed, 200 + idx * 17) - 0.5) * 0.34;
        double angle = baseAngle + idx * angleStep + jitterAngle;
        double ringFactor = (idx % 2 == 0 ? 0.56 : 0.38) + hash01(seed, 300 + idx * 29) * 0.22;
        double r = Math.max(4.0, radius * ringFactor);
        return new Vec3(Math.cos(angle) * r, 0.0, Math.sin(angle) * r);
    }

    public static Vec3 waveImpactPos(long seed, int waveIndex, Vec3 center, double radius) {
        int clampedWave = Math.floorMod(waveIndex, VOLLEY_WAVES);
        int starIndex = clampedWave % STAR_COUNT;
        int round = clampedWave / STAR_COUNT;
        Vec3 anchor = starAnchorOffset(seed, starIndex, radius);
        double shrink = round == 0 ? 1.0 : 0.72;
        double fineAngle = hash01(seed, 500 + clampedWave * 31) * Math.PI * 2.0;
        double fineDist = radius * (0.06 + 0.08 * hash01(seed, 700 + clampedWave * 37));
        double ox = anchor.x * shrink + Math.cos(fineAngle) * fineDist;
        double oz = anchor.z * shrink + Math.sin(fineAngle) * fineDist;
        double maxR = Math.max(4.0, radius * 0.88);
        double len = Math.sqrt(ox * ox + oz * oz);
        if (len > maxR) {
            double scale = maxR / len;
            ox *= scale;
            oz *= scale;
        }
        return new Vec3(center.x + ox, center.y, center.z + oz);
    }

    public static Vec3 starSkyDirection(long seed, int starIndex, double radius, double skyHeight) {
        Vec3 offset = starAnchorOffset(seed, starIndex, radius);
        double h = Math.max(24.0, skyHeight);
        return new Vec3(offset.x, h, offset.z).normalize();
    }

    public static float starDistanceLightYears(long seed, int starIndex) {
        int idx = Math.floorMod(starIndex, STAR_COUNT);
        return (float) (12.4 + hash01(seed, 900 + idx * 41) * 82.4);
    }

    public static int packVictimMeta(boolean preserveBossDeath, float heightMeters) {
        int cm = Mth.clamp(Math.round(heightMeters * 100.0F), 40, 2000);
        return (preserveBossDeath ? 1 : 0) | (cm << 1);
    }

    public static boolean unpackVictimIsBoss(int packed) {
        return (packed & 1) != 0;
    }

    public static float unpackVictimHeightMeters(int packed) {
        int cm = (packed >>> 1) & 0x7FFF;
        return cm <= 0 ? 1.8F : Mth.clamp(cm / 100.0F, 0.4F, 20.0F);
    }

    public static int packIntParam(int boltsPerTick, float visualScale, int reckoningTick) {
        int bolts = Mth.clamp(boltsPerTick, 0, 24);
        int scaleTenths = Mth.clamp(Math.round(visualScale * 10.0F), 2, 25);
        int reckoning = Mth.clamp(reckoningTick, 0, 4095);
        return bolts | (scaleTenths << 8) | (reckoning << 16);
    }

    public static int unpackBoltsPerTick(int intParam) {
        return Mth.clamp(intParam & 0xFF, 0, 24);
    }

    public static float unpackVisualScale(int intParam) {
        int tenths = (intParam >>> 8) & 0xFF;
        return tenths <= 0 ? 1.0F : Mth.clamp(tenths / 10.0F, 0.25F, 2.5F);
    }

    public static int unpackReckoningTick(int intParam, int fallbackEndAge) {
        int tick = (intParam >>> 16) & 0xFFF;
        return tick > 0 ? Math.min(tick, Math.max(1, fallbackEndAge)) : Math.max(1, fallbackEndAge);
    }

    private static double hash01(long seed, int salt) {
        long z = seed + 0x9E3779B97F4A7C15L * (salt + 1L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return ((z >>> 11) & 0x1FFFFFFFFFFFFFL) / (double) (1L << 53);
    }
}
